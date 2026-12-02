package com.example.ui.components

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.ShoppingCartCheckout
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.ai.FirebaseResiScannerService
import com.example.data.ai.ResiScanUiState
import com.example.data.ai.ScannedResiItem
import com.example.data.ai.ScannedResiResult
import com.example.data.model.PaymentMethod
import com.example.data.model.SaleMode
import com.example.ui.theme.MonoPriceStyle
import com.example.util.formatRupiah
import java.io.File

@Composable
fun ScanResiDialog(
    scanState: ResiScanUiState,
    isSaving: Boolean,
    onScanImageUri: (Context, Uri) -> Unit,
    onApplyBarcode: (String) -> Unit = {},
    onRecordTransaction: (ScannedResiResult) -> Unit,
    onLoadToCart: (ScannedResiResult) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var selectedImageUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pendingCameraUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var showInAppCamera by rememberSaveable { mutableStateOf(false) }
    var cameraDeniedMessage by remember { mutableStateOf(false) }
    var pickerErrorMessage by remember { mutableStateOf<String?>(null) }

    // Editable review state seeded once scan succeeds
    var draftResult by remember { mutableStateOf<ScannedResiResult?>(null) }

    LaunchedEffect(scanState) {
        when (scanState) {
            is ResiScanUiState.Success -> draftResult = scanState.result
            is ResiScanUiState.Idle, is ResiScanUiState.Scanning -> draftResult = null
            is ResiScanUiState.Error -> Unit
        }
    }

    LaunchedEffect(selectedImageUri) {
        val uri = selectedImageUri
        previewBitmap = if (uri == null) {
            null
        } else {
            FirebaseResiScannerService.decodePreviewBitmap(context, uri)?.asImageBitmap()
        }
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val capturedUri = pendingCameraUri
        if (success && capturedUri != null) {
            selectedImageUri = capturedUri
            cameraDeniedMessage = false
            pickerErrorMessage = null
            onScanImageUri(context, capturedUri)
        }
    }

    fun launchSystemCameraFallback() {
        runCatching {
            val uri = createTempScanUri(context)
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        }.onFailure {
            pickerErrorMessage = "Aplikasi kamera HP tidak tersedia. Gunakan Galeri atau File PDF."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            cameraDeniedMessage = false
            pickerErrorMessage = null
            showInAppCamera = true
        } else {
            cameraDeniedMessage = true
            showInAppCamera = false
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            showInAppCamera = false
            selectedImageUri = uri
            cameraDeniedMessage = false
            pickerErrorMessage = null
            onScanImageUri(context, uri)
        }
    }

    val pdfOrFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            showInAppCamera = false
            selectedImageUri = uri
            cameraDeniedMessage = false
            pickerErrorMessage = null
            onScanImageUri(context, uri)
        }
    }

    fun launchCameraCapture() {
        pickerErrorMessage = null
        val hasCameraPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCameraPerm) {
            cameraDeniedMessage = false
            showInAppCamera = true
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Dialog(
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 4.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 20.dp)
                .widthIn(max = 580.dp)
                .heightIn(max = 760.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 10.dp, top = 16.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(38.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.DocumentScanner,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        Column {
                            Text(
                                text = stringResource(R.string.scan_resi_title),
                                style = MaterialTheme.typography.titleLarge,
                            )
                            Text(
                                text = "Resi ekspedisi, nota, atau struk",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !isSaving,
                        modifier = Modifier.testTag("scan_resi_close_button"),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = "Tutup")
                    }
                }

                HorizontalDivider()

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = stringResource(R.string.scan_resi_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    // Capture / Pick Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { launchCameraCapture() },
                            enabled = scanState !is ResiScanUiState.Scanning && !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("scan_resi_camera_button"),
                        ) {
                            Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.scan_resi_camera), maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }.onFailure {
                                    runCatching {
                                        pdfOrFilePickerLauncher.launch(arrayOf("image/*", "application/pdf"))
                                    }.onFailure {
                                        pickerErrorMessage = "Pemilih galeri tidak tersedia di perangkat ini."
                                    }
                                }
                            },
                            enabled = scanState !is ResiScanUiState.Scanning && !isSaving,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("scan_resi_gallery_button"),
                        ) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.scan_resi_gallery), maxLines = 1)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            runCatching {
                                pdfOrFilePickerLauncher.launch(arrayOf("application/pdf", "image/*"))
                            }.onFailure {
                                pickerErrorMessage = "Pemilih file tidak tersedia di perangkat ini."
                            }
                        },
                        enabled = scanState !is ResiScanUiState.Scanning && !isSaving,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("scan_resi_pdf_button"),
                    ) {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Pilih File PDF Resi Shopee / Gambar", maxLines = 1)
                    }

                    if (showInAppCamera) {
                        InAppResiCameraCard(
                            onPhotoCaptured = { uri ->
                                showInAppCamera = false
                                selectedImageUri = uri
                                onScanImageUri(context, uri)
                            },
                            onUseBarcodeOnly = { code ->
                                showInAppCamera = false
                                onApplyBarcode(code)
                            },
                            onFallbackSystemCamera = {
                                showInAppCamera = false
                                launchSystemCameraFallback()
                            },
                            onCloseCamera = { showInAppCamera = false },
                        )
                    }

                    if (cameraDeniedMessage) {
                        Surface(
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(R.string.scan_resi_camera_denied),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    if (!pickerErrorMessage.isNullOrBlank()) {
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = pickerErrorMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(12.dp),
                            )
                        }
                    }

                    // Image Preview
                    val thumb = previewBitmap
                    if (thumb != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(150.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .border(
                                    width = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    shape = MaterialTheme.shapes.medium,
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = thumb,
                                contentDescription = "Pratinjau foto resi",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }

                    // AI State Feedback
                    when (scanState) {
                        is ResiScanUiState.Idle -> {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                shape = MaterialTheme.shapes.medium,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = "Tips: Pastikan tulisan nomor resi, nama barang, dan harga total terlihat jelas dan tidak buram.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        is ResiScanUiState.Scanning -> {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_resi_loading"),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                                    Column {
                                        Text(
                                            text = stringResource(R.string.scan_resi_scanning),
                                            style = MaterialTheme.typography.titleSmall,
                                        )
                                        Text(
                                            text = "Mohon tunggu sebentar…",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        is ResiScanUiState.Error -> {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("scan_resi_error"),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.ErrorOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Text(
                                            text = "Gagal Membaca Resi",
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                    Text(
                                        text = scanState.message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                    )
                                    val retryUri = selectedImageUri
                                    if (retryUri != null) {
                                        OutlinedButton(
                                            onClick = { onScanImageUri(context, retryUri) },
                                            modifier = Modifier.testTag("scan_resi_retry_button"),
                                        ) {
                                            Text(stringResource(R.string.common_retry))
                                        }
                                    }
                                }
                            }
                        }

                        is ResiScanUiState.Success -> {
                            val currentDraft = draftResult
                            if (currentDraft != null) {
                                ScannedResiReviewEditor(
                                    draft = currentDraft,
                                    onDraftChange = { draftResult = it },
                                )
                            }
                        }
                    }
                }

                // Bottom Action Bar when Scan Succeeded
                val readyDraft = draftResult
                if (scanState is ResiScanUiState.Success && readyDraft != null) {
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = { onLoadToCart(readyDraft) },
                            enabled = !isSaving && readyDraft.items.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("scan_resi_to_cart_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ShoppingCartCheckout,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.scan_resi_to_cart))
                        }

                        Button(
                            onClick = { onRecordTransaction(readyDraft) },
                            enabled = !isSaving && readyDraft.items.isNotEmpty(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1.2f)
                                .heightIn(min = 48.dp)
                                .testTag("scan_resi_record_button"),
                        ) {
                            if (isSaving) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Filled.CheckCircle,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.scan_resi_record_now))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannedResiReviewEditor(
    draft: ScannedResiResult,
    onDraftChange: (ScannedResiResult) -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.testTag("scan_resi_review_form"),
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = MaterialTheme.shapes.small,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = "Hasil scan berhasil diekstrak. Periksa atau ubah sebelum dicatat.",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }

        OutlinedTextField(
            value = draft.receiptNumber,
            onValueChange = { onDraftChange(draft.copy(receiptNumber = it.take(40))) },
            label = { Text("No. Resi / Invoice") },
            placeholder = { Text("Contoh: SPXID04... (otomatis jika kosong)") },
            supportingText = if (draft.receiptNumber.isBlank()) {
                {
                    Text("No. Resi belum terbaca otomatis. Bisa diisi manual atau foto ulang lebih dekat.")
                }
            } else {
                null
            },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scan_resi_receipt_input"),
        )

        OutlinedTextField(
            value = draft.customerName,
            onValueChange = { onDraftChange(draft.copy(customerName = it.take(60))) },
            label = { Text("Nama Pelanggan / Penerima") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scan_resi_customer_input"),
        )

        OutlinedTextField(
            value = draft.note,
            onValueChange = { onDraftChange(draft.copy(note = it.take(150))) },
            label = { Text("Catatan / Ekspedisi") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("scan_resi_note_input"),
        )

        // Sale mode & Payment method
        Text(
            text = "Mode & Pembayaran",
            style = MaterialTheme.typography.labelLarge,
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(SaleMode.entries) { mode ->
                FilterChip(
                    selected = draft.saleMode == mode,
                    onClick = { onDraftChange(draft.copy(saleMode = mode)) },
                    label = { Text(mode.label) },
                )
            }
            items(PaymentMethod.entries) { method ->
                val isUnpaid = method == PaymentMethod.UNPAID
                FilterChip(
                    selected = draft.paymentMethod == method,
                    onClick = { onDraftChange(draft.copy(paymentMethod = method)) },
                    label = { Text(method.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = if (isUnpaid) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        selectedLabelColor = if (isUnpaid) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary,
                    ),
                )
            }
        }

        // Line items header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Daftar Item (${draft.items.size})",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            TextButton(
                onClick = {
                    val updated = draft.items + ScannedResiItem(
                        name = "",
                        unitPrice = 0L,
                        quantity = 1L,
                    )
                    onDraftChange(draft.copy(items = updated))
                },
                modifier = Modifier.testTag("scan_resi_add_item_button"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(stringResource(R.string.scan_resi_add_row))
            }
        }

        draft.items.forEachIndexed { index, item ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium),
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = item.name,
                            onValueChange = { newName ->
                                val list = draft.items.toMutableList()
                                list[index] = item.copy(name = newName.take(80))
                                onDraftChange(draft.copy(items = list))
                            },
                            label = { Text("Item ${index + 1}") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                        if (draft.items.size > 1) {
                            IconButton(
                                onClick = {
                                    val list = draft.items.toMutableList()
                                    list.removeAt(index)
                                    onDraftChange(draft.copy(items = list))
                                },
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.DeleteOutline,
                                    contentDescription = "Hapus baris item",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedTextField(
                            value = if (item.quantity > 0L) item.quantity.toString() else "",
                            onValueChange = { rawQty ->
                                val parsed = rawQty.filter(Char::isDigit).take(4).toLongOrNull() ?: 1L
                                val list = draft.items.toMutableList()
                                list[index] = item.copy(quantity = parsed.coerceAtLeast(1L))
                                onDraftChange(draft.copy(items = list))
                            },
                            label = { Text("Qty") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.32f),
                        )
                        OutlinedTextField(
                            value = if (item.unitPrice > 0L) item.unitPrice.toString() else "",
                            onValueChange = { rawPrice ->
                                val parsed = rawPrice.filter(Char::isDigit).take(10).toLongOrNull() ?: 0L
                                val list = draft.items.toMutableList()
                                list[index] = item.copy(unitPrice = parsed)
                                onDraftChange(draft.copy(items = list))
                            },
                            label = { Text("Harga (Rp)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.68f),
                        )
                    }
                }
            }
        }

        // Discount & Tax / Ongkir
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = if (draft.discountAmount > 0L) draft.discountAmount.toString() else "",
                onValueChange = { raw ->
                    onDraftChange(draft.copy(discountAmount = raw.filter(Char::isDigit).take(10).toLongOrNull() ?: 0L))
                },
                label = { Text("Diskon (Rp)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = if (draft.taxAmount > 0L) draft.taxAmount.toString() else "",
                onValueChange = { raw ->
                    onDraftChange(draft.copy(taxAmount = raw.filter(Char::isDigit).take(10).toLongOrNull() ?: 0L))
                },
                label = { Text("Pajak/Biaya (Rp)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f),
            )
        }

        // Total Tagihan Summary Box
        Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Total Tercatat",
                    style = MaterialTheme.typography.titleSmall,
                )
                Text(
                    text = formatRupiah(draft.totalAmount),
                    style = MonoPriceStyle.copy(
                        fontSize = MaterialTheme.typography.titleLarge.fontSize,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (draft.totalAmount == 0L) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.small,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = "Resi Non-COD / Cashless tidak mencantumkan nominal harga di label. Isi harga item di atas jika perlu, atau langsung Catat Otomatis.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
            }
        }
    }
}

private fun createTempScanUri(context: Context): Uri {
    val scanDir = File(context.cacheDir, "resi_scans").apply { mkdirs() }
    val photoFile = File.createTempFile("resi_${System.currentTimeMillis()}_", ".jpg", scanDir)
    return FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        photoFile,
    )
}
