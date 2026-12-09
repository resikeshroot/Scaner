package com.assetinventory.app

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AssetViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = AppDatabase.get(app).dao()

    val assets: StateFlow<List<Asset>> =
        dao.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Remembered from the last save so scanning a whole desk is fast
    var lastCategory by mutableStateOf("Monitor")
    var lastBrand by mutableStateOf("Samsung")
    var lastDesk by mutableStateOf("")
    var lastSection by mutableStateOf("")

    suspend fun find(barcode: String): Asset? = dao.byBarcode(barcode)

    /** Saves a new asset or updates the existing one with the same barcode. onDone(true) = updated. */
    fun save(
        barcode: String, category: String, brand: String, desk: String, section: String,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val existing = dao.byBarcode(barcode)
            if (existing != null) {
                dao.upsert(
                    existing.copy(
                        category = category, brand = brand, desk = desk,
                        section = section, updatedAt = now
                    )
                )
            } else {
                dao.upsert(
                    Asset(
                        barcode = barcode, category = category, brand = brand,
                        desk = desk, section = section, createdAt = now, updatedAt = now
                    )
                )
            }
            lastCategory = category
            lastBrand = brand
            lastDesk = desk
            lastSection = section
            onDone(existing != null)
        }
    }

    fun delete(asset: Asset) {
        viewModelScope.launch { dao.delete(asset) }
    }

    /** Writes an Excel-readable CSV file and returns it. */
    suspend fun exportCsv(): File = withContext(Dispatchers.IO) {
        val list = dao.allForExport()
        val dir = File(getApplication<Application>().cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, "AssetInventory.csv")
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        fun esc(s: String) = "\"" + s.replace("\"", "\"\"") + "\""
        file.bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("\uFEFF") // BOM so Excel reads UTF-8 correctly
            w.write("Barcode,Category,Brand,Desk,Section,Saved At\r\n")
            for (a in list) {
                // ="..." keeps Excel from dropping leading zeros / using scientific notation
                val barcodeCell = esc("=" + esc(a.barcode))
                w.write(
                    listOf(
                        barcodeCell, esc(a.category), esc(a.brand), esc(a.desk),
                        esc(a.section), esc(fmt.format(Date(a.updatedAt)))
                    ).joinToString(",") + "\r\n"
                )
            }
        }
        file
    }
}
