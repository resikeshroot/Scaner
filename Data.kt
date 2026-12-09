package com.assetinventory.app

import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "assets", indices = [Index(value = ["barcode"], unique = true)])
data class Asset(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val barcode: String,
    val category: String,
    val brand: String,
    val desk: String,
    val section: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets ORDER BY updatedAt DESC")
    fun all(): Flow<List<Asset>>

    @Query("SELECT * FROM assets ORDER BY desk, section, category")
    suspend fun allForExport(): List<Asset>

    @Query("SELECT * FROM assets WHERE barcode = :barcode LIMIT 1")
    suspend fun byBarcode(barcode: String): Asset?

    @Upsert
    suspend fun upsert(asset: Asset): Long

    @Delete
    suspend fun delete(asset: Asset)
}

@Database(entities = [Asset::class], version = 1, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AssetDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "assets.db"
                ).build().also { instance = it }
            }
    }
}
