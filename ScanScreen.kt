package com.assetinventory.app

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.launch
import java.util.concurrent.Executors

@Composable
fun ScanScreen(vm: AssetViewModel, snackbar: SnackbarHostState, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasPermission = it
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    var scanned by remember { mutableStateOf<String?>(null) }
    var showManual by remember { mutableStateOf(false) }
    var torch by remember { mutableStateOf(false) }

    val code = scanned
    if (code != null) {
        AssetForm(
            barcode = code,
            vm = vm,
            modifier = modifier,
            onCancel = { scanned = null },
            onSaved = { updated, desk, section ->
                scanned = null
                scope.launch {
                    snackbar.showSnackbar(
                        (if (updated) "Updated" else "Saved") + " → $desk" +
                            if (section.isNotBlank()) " / $section" else ""
                    )
                }
            }
        )
        return
    }

    Box(modifier.fillMaxSize()) {
        if (hasPermission) {
            CameraPreview(
                torch = torch,
                onBarcode = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    scanned = it
                }
            )
            Box(
                Modifier
                    .align(Alignment.Center)
                    .fillMaxWidth(0.8f)
                    .height(160.dp)
                    .border(BorderStroke(3.dp, Color.White), RoundedCornerShape(16.dp))
            )
        } else {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Camera permission is needed to scan barcodes.")
                Spacer(Modifier.height(12.dp))
                Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                    Text("Allow camera")
                }
            }
        }

        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Color(0x99000000))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                "Point the camera at the barcode",
                color = Color.White,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { torch = !torch },
                    modifier = Modifier.height(52.dp)
                ) { Text(if (torch) "Light off" else "Light on", color = Color.White) }
                Button(
                    onClick = { showManual = true },
                    modifier = Modifier.height(52.dp)
                ) { Text("Type barcode") }
            }
        }
    }

    if (showManual) {
        var text by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManual = false },
            title = { Text("Enter barcode") },
            text = {
                OutlinedTextField(
                    value = text, onValueChange = { text = it.trim() },
                    singleLine = true, label = { Text("Barcode / serial") }
                )
            },
            confirmButton = {
                TextButton(
                    enabled = text.isNotBlank(),
                    onClick = { scanned = text; showManual = false }
                ) { Text("Next") }
            },
            dismissButton = { TextButton(onClick = { showManual = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun CameraPreview(torch: Boolean, onBarcode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnBarcode by rememberUpdatedState(onBarcode)
    val previewView = remember { PreviewView(context) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS).build()
        )
    }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build().also {
                it.setSurfaceProvider(previewView.surfaceProvider)
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null) {
                    proxy.close()
                } else {
                    val image = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(image)
                        .addOnSuccessListener { codes ->
                            codes.firstNotNullOfOrNull { it.rawValue }?.let { currentOnBarcode(it) }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            provider.unbindAll()
            camera = provider.bindToLifecycle(
                lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
            )
        }, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { future.get().unbindAll() }
            executor.shutdown()
            scanner.close()
        }
    }

    LaunchedEffect(torch, camera) {
        camera?.cameraControl?.enableTorch(torch)
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}

@Composable
fun AssetForm(
    barcode: String,
    vm: AssetViewModel,
    modifier: Modifier = Modifier,
    onCancel: () -> Unit,
    onSaved: (updated: Boolean, desk: String, section: String) -> Unit
) {
    var existing by remember(barcode) { mutableStateOf<Asset?>(null) }
    var category by remember(barcode) { mutableStateOf(vm.lastCategory) }
    var brand by remember(barcode) { mutableStateOf(vm.lastBrand) }
    var desk by remember(barcode) { mutableStateOf(vm.lastDesk) }
    var section by remember(barcode) { mutableStateOf(vm.lastSection) }

    LaunchedEffect(barcode) {
        vm.find(barcode)?.let {
            existing = it
            category = it.category
            brand = it.brand
            desk = it.desk
            section = it.section
        }
    }

    Column(
        modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Scanned", style = MaterialTheme.typography.labelLarge)
        Text(barcode, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (existing != null) {
            Text(
                "Already saved before. Saving will update it.",
                color = MaterialTheme.colorScheme.error
            )
        }

        Text("Type", style = MaterialTheme.typography.labelLarge)
        ChipRow(listOf("Monitor", "Keyboard", "Mouse", "Laptop", "Other"), category) { category = it }

        Text("Brand", style = MaterialTheme.typography.labelLarge)
        ChipRow(listOf("Samsung", "Dell", "HP", "Lenovo"), brand) { brand = it }
        OutlinedTextField(
            value = brand, onValueChange = { brand = it },
            label = { Text("Brand") }, singleLine = true, modifier = Modifier.fillMaxWidth()
        )

        Text("Where is it?", style = MaterialTheme.typography.labelLarge)
        OutlinedTextField(
            value = desk, onValueChange = { desk = it.uppercase().trim() },
            label = { Text("Desk (e.g. D001)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = section, onValueChange = { section = it.uppercase().trim() },
            label = { Text("Section (e.g. A1)") }, singleLine = true,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
            modifier = Modifier.fillMaxWidth()
        )

        Button(
            onClick = {
                vm.save(barcode, category, brand.trim(), desk, section) { updated ->
                    onSaved(updated, desk, section)
                }
            },
            enabled = desk.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(56.dp)
        ) { Text("Save and scan next") }

        OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().height(48.dp)) {
            Text("Cancel")
        }
    }
}

@Composable
private fun ChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach {
            FilterChip(
                selected = it.equals(selected, ignoreCase = true),
                onClick = { onSelect(it) },
                label = { Text(it) }
            )
        }
    }
}
