package app.biocodex.android.ui.vault

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.biocodex.android.core.database.MedicalDocumentEntity
import app.biocodex.android.feature.ocr.ExtractedLabCandidate
import app.biocodex.android.feature.ocr.ExtractionConfidence
import app.biocodex.android.feature.ocr.PdfExtractionOutcome
import app.biocodex.android.ui.BioCodexViewModel
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val docTypeOptions = listOf(
    "ALL" to "All",
    "LAB_REPORT" to "Lab Report",
    "IMAGING" to "Imaging / X-Ray",
    "PRESCRIPTION" to "Prescription",
    "DISCHARGE_SUMMARY" to "Discharge",
    "VACCINATION_CARD" to "Vaccine Card",
    "SPECIALIST_LETTER" to "Specialist",
    "OTHER" to "Other"
)

@Composable
fun DocumentVaultScreen(
    documents: List<MedicalDocumentEntity>,
    viewModel: BioCodexViewModel,
    onOpenDocument: (String) -> Unit,
    onOpenSecureCamera: () -> Unit,
    onOpenExtractionReview: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedType by remember { mutableStateOf("ALL") }
    var searchQuery by remember { mutableStateOf("") }
    var pendingSafUri by remember { mutableStateOf<Uri?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) pendingSafUri = uri
    }

    val filtered = remember(documents, selectedType, searchQuery) {
        documents.filter { doc ->
            val typeOk = selectedType == "ALL" || doc.docType == selectedType
            val q = searchQuery.trim()
            val qOk = q.isBlank() ||
                doc.title.contains(q, ignoreCase = true) ||
                doc.facilityOrDoctor.contains(q, ignoreCase = true) ||
                doc.extractedText.contains(q, ignoreCase = true) ||
                doc.tagsJson.contains(q, ignoreCase = true) ||
                doc.notes.contains(q, ignoreCase = true)
            typeOk && qOk
        }
    }
    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    Column(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search encrypted titles, notes, PDF text…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vault_search_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { safLauncher.launch(arrayOf("application/pdf", "image/*")) },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("vault_import_saf_button")
                ) {
                    Icon(Icons.Outlined.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Import PDF / Img")
                }
                OutlinedButton(
                    onClick = onOpenSecureCamera,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("vault_secure_camera_button")
                ) {
                    Icon(Icons.Outlined.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Secure Camera")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                docTypeOptions.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedType == key,
                        onClick = { selectedType = key },
                        label = { Text(label) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (filtered.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Outlined.FolderShared, contentDescription = null, modifier = Modifier.size(38.dp), tint = MaterialTheme.colorScheme.primary)
                            Text("Encrypted Document Vault", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Import lab PDFs or capture prescriptions via the in-app Secure Camera. All files are EXIF-stripped and encrypted with chunked AES-256-GCM; PDFs stream strictly in RAM without temp files.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(filtered, key = { it.id }) { doc ->
                    val isPdf = doc.mimeType.contains("pdf", ignoreCase = true)
                    val kb = (doc.fileSizeBytes / 1024L).coerceAtLeast(1)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpenDocument(doc.id) }
                            .testTag("vault_doc_${doc.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        if (isPdf) Icons.Filled.PictureAsPdf else Icons.Filled.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(doc.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${doc.docType.replace("_", " ")} • ${dateFmt.format(Date(doc.documentDate))} • ${kb} KB${if (isPdf) " • ${doc.pageCount}p" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (doc.facilityOrDoctor.isNotBlank()) {
                                    Text(doc.facilityOrDoctor, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { viewModel.deleteDocument(doc) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Shred document")
                            }
                        }
                    }
                }
            }
        }
    }

    pendingSafUri?.let { uri ->
        ImportDocumentMetadataDialog(
            onDismiss = { pendingSafUri = null },
            onConfirm = { title, docType, facility, tags, notes, compress, runLabExtract ->
                viewModel.importDocumentFromSaf(
                    uri = uri,
                    title = title,
                    docType = docType,
                    facilityOrDoctor = facility,
                    documentDate = System.currentTimeMillis(),
                    tags = tags.split(",").map { it.trim() }.filter { it.isNotBlank() },
                    notes = notes,
                    compressImages = compress,
                    runLabTextExtraction = runLabExtract,
                    onExtractionReady = { hasCandidates ->
                        if (hasCandidates) onOpenExtractionReview()
                    }
                )
                pendingSafUri = null
            }
        )
    }
}

@Composable
private fun ImportDocumentMetadataDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, String, String, String, String, Boolean, Boolean) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var docType by remember { mutableStateOf("LAB_REPORT") }
    var facility by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var compressImages by remember { mutableStateOf(true) }
    var extractLabs by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Encrypt & Import Document") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Document Title") }, singleLine = true)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    docTypeOptions.drop(1).forEach { (k, lbl) ->
                        FilterChip(selected = docType == k, onClick = { docType = k }, label = { Text(lbl) })
                    }
                }
                OutlinedTextField(value = facility, onValueChange = { facility = it }, label = { Text("Lab / Clinic / Physician") }, singleLine = true)
                OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("Tags (comma separated)") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") }, maxLines = 2)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = extractLabs, onCheckedChange = { extractLabs = it })
                    Text("Scan digital PDF text for lab values (100% offline)", style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = compressImages, onCheckedChange = { compressImages = it })
                    Text("Strip EXIF & optimize image size (max 2000px)", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(onClick = { onConfirm(title, docType, facility, tags, notes, compressImages, extractLabs) }) {
                Text("Encrypt to Vault")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EncryptedDocumentViewerScreen(
    document: MedicalDocumentEntity?,
    viewModel: BioCodexViewModel,
    onBack: () -> Unit,
    onOpenExtractionReview: () -> Unit
) {
    BackHandler(onBack = onBack)

    if (document == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Document not found") }
        return
    }

    val isPdf = document.mimeType.contains("pdf", ignoreCase = true)
    var nightInvert by remember { mutableStateOf(false) }
    var currentPageIndex by remember { mutableIntStateOf(0) }
    var totalPages by remember { mutableIntStateOf(document.pageCount.coerceAtLeast(1)) }
    var renderedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    val invertMatrix = remember {
        ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }

    // Stream encrypted PDF via ProxyFileDescriptor (zero plaintext disk writes!) or decrypt image in RAM
    LaunchedEffect(document.id, currentPageIndex) {
        loadError = null
        if (isPdf) {
            withContext(Dispatchers.IO) {
                var pfd: ParcelFileDescriptor? = null
                var renderer: PdfRenderer? = null
                try {
                    pfd = viewModel.openEncryptedPdfDescriptor(document)
                        ?: throw IllegalStateException("Encrypted streaming PDF requires Android 8.0+")
                    renderer = PdfRenderer(pfd)
                    totalPages = renderer.pageCount.coerceAtLeast(1)
                    val safeIdx = currentPageIndex.coerceIn(0, totalPages - 1)
                    renderer.openPage(safeIdx).use { page ->
                        val targetW = (page.width * 2).coerceIn(600, 1800)
                        val targetH = (targetW.toFloat() * page.height / page.width.coerceAtLeast(1)).toInt()
                        val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        renderedBitmap = bmp
                    }
                } catch (e: Exception) {
                    loadError = "Unable to render encrypted PDF: ${e.message}"
                } finally {
                    try { renderer?.close() } catch (_: Exception) {}
                    try { pfd?.close() } catch (_: Exception) {}
                }
            }
        } else {
            val bytes = viewModel.readDecryptedBlobInMemory(document)
            if (bytes != null) {
                renderedBitmap = withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                }
            } else {
                loadError = "Failed to decrypt image from Vault."
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(document.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "In-RAM Encrypted Stream • Zero Disk Temp Files",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { nightInvert = !nightInvert }) {
                        Icon(
                            Icons.Outlined.InvertColors,
                            contentDescription = "Toggle dark-mode paper inversion",
                            tint = if (nightInvert) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isPdf) {
                        IconButton(onClick = {
                            viewModel.parseExistingDocumentForLabs(document) { ok ->
                                if (ok) onOpenExtractionReview()
                            }
                        }) {
                            Icon(Icons.Outlined.Biotech, contentDescription = "Extract lab values offline")
                        }
                    }
                }
            )
        },
        bottomBar = {
            if (isPdf && totalPages > 1) {
                Surface(tonalElevation = 3.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { currentPageIndex = (currentPageIndex - 1).coerceAtLeast(0); scale = 1f; offset = Offset.Zero },
                            enabled = currentPageIndex > 0
                        ) { Text("Prev") }
                        Text("Page ${currentPageIndex + 1} / $totalPages", fontFamily = MonoFontFamily)
                        OutlinedButton(
                            onClick = { currentPageIndex = (currentPageIndex + 1).coerceAtMost(totalPages - 1); scale = 1f; offset = Offset.Zero },
                            enabled = currentPageIndex < totalPages - 1
                        ) { Text("Next") }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFF0E1416))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (scale * zoom).coerceIn(1f, 4.5f)
                        scale = newScale
                        offset = if (newScale == 1f) Offset.Zero else offset + pan
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            val errText = loadError
            val bmp = renderedBitmap
            when {
                errText != null -> Text(errText, color = Color.White, modifier = Modifier.padding(24.dp))
                bmp == null -> CircularProgressIndicator()
                else -> Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = document.title,
                    contentScale = ContentScale.Fit,
                    colorFilter = if (nightInvert) ColorFilter.colorMatrix(invertMatrix) else null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        }
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabImportReviewScreen(
    outcome: PdfExtractionOutcome?,
    viewModel: BioCodexViewModel,
    onBack: () -> Unit
) {
    BackHandler {
        viewModel.clearPendingExtraction()
        onBack()
    }

    if (outcome == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No pending PDF extraction") }
        return
    }

    var facility by remember(outcome) { mutableStateOf(outcome.detectedFacility) }
    var fasting by remember { mutableStateOf("FASTING") }
    var editableCandidates by remember(outcome) { mutableStateOf(outcome.candidates) }
    val clinicalColors = LocalClinicalColors.current

    val selectedCount = editableCandidates.count { it.isSelected }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Verify Extracted Labs") },
                navigationIcon = {
                    IconButton(onClick = { viewModel.clearPendingExtraction(); onBack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel")
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            viewModel.commitVerifiedLabExtraction(
                                candidates = editableCandidates,
                                collectedAt = System.currentTimeMillis(),
                                labFacility = facility,
                                fastingStatus = fasting,
                                onDone = onBack
                            )
                        },
                        enabled = selectedCount > 0,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("commit_verified_labs_button")
                    ) {
                        Text("Commit ($selectedCount)")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Surface(
                    color = clinicalColors.warningContainer.copy(alpha = 0.7f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(Icons.Filled.VerifiedUser, contentDescription = null, tint = clinicalColors.warning)
                        Text(
                            "Human Verification Required: Offline PDF parsing is assisted only. Confirm every numeric value, decimal point, and unit against your original lab report before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = clinicalColors.warning
                        )
                    }
                }
            }

            item {
                OutlinedTextField(
                    value = facility,
                    onValueChange = { facility = it },
                    label = { Text("Lab Provider") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            items(editableCandidates, key = { it.id }) { cand ->
                val confColor = when (cand.confidence) {
                    ExtractionConfidence.HIGH -> clinicalColors.optimal
                    ExtractionConfidence.CHECK_UNIT -> clinicalColors.warning
                    ExtractionConfidence.VERIFY -> clinicalColors.critical
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Checkbox(
                                    checked = cand.isSelected,
                                    onCheckedChange = { checked ->
                                        editableCandidates = editableCandidates.map {
                                            if (it.id == cand.id) it.copy(isSelected = checked) else it
                                        }
                                    }
                                )
                                Text(cand.matchedBiomarker.name, style = MaterialTheme.typography.titleSmall)
                            }
                            Surface(color = confColor.copy(alpha = 0.15f), shape = RoundedCornerShape(6.dp)) {
                                Text(
                                    cand.confidence.label,
                                    color = confColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = cand.rawValueText,
                                onValueChange = { txt ->
                                    editableCandidates = editableCandidates.map {
                                        if (it.id == cand.id) it.copy(
                                            rawValueText = txt,
                                            parsedValue = app.biocodex.android.core.domain.UnitConversionEngine.parseLocaleDouble(txt)
                                        ) else it
                                    }
                                },
                                label = { Text("Value") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = cand.detectedUnit,
                                onValueChange = { u ->
                                    editableCandidates = editableCandidates.map {
                                        if (it.id == cand.id) it.copy(detectedUnit = u) else it
                                    }
                                },
                                label = { Text("Unit") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        cand.plausibilityWarning?.let { warn ->
                            Text(warn, style = MaterialTheme.typography.bodySmall, color = clinicalColors.critical)
                        }

                        Text(
                            "Source: ${cand.sourceLine}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2
                        )
                    }
                }
            }
        }
    }
}
