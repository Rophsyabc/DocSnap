package com.apreesoarlDoc.docsnap.ui.tools

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.apreesoarlDoc.docsnap.data.model.DocumentSourceType
import com.apreesoarlDoc.docsnap.data.pdf.FillElement
import com.apreesoarlDoc.docsnap.data.pdf.FillInkColor
import com.apreesoarlDoc.docsnap.data.pdf.PdfOperationResult
import com.apreesoarlDoc.docsnap.data.pdf.PdfSignatureEngine
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.data.repository.SignatureRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import com.apreesoarlDoc.docsnap.ui.util.renderPdfPageBitmap
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private data class InkStroke(
    val points: List<Offset>,
    val color: Color,
    val strokeWidthPx: Float
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignatureScreen(
    initialDocId: String?,
    documentRepository: DocumentRepository,
    signatureRepository: SignatureRepository,
    signatureEngine: PdfSignatureEngine,
    checkCanExport: suspend () -> Boolean,
    consumeExportCredit: suspend () -> Unit,
    onRequestUnlockGate: (String) -> Unit,
    onSigned: (documentId: String) -> Unit,
    onBack: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val docs by documentRepository.documents.collectAsState()
    var activeDocId by remember(initialDocId) { mutableStateOf(initialDocId) }
    val doc = remember(activeDocId, docs) { docs.firstOrNull { it.id == activeDocId } }

    var showDrawPad by remember { mutableStateOf(false) }
    var showTextDialog by remember { mutableStateOf(false) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pagePreview by remember { mutableStateOf<Bitmap?>(null) }

    val placedElements = remember { mutableStateListOf<FillElement>() }
    var selectedElementId by remember { mutableStateOf<String?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val imported = documentRepository.importFromUri(uri, sourceType = DocumentSourceType.IMPORTED)
                if (imported != null) {
                    activeDocId = imported.id
                    pageIndex = 0
                    placedElements.clear()
                }
            }
        }
    }

    LaunchedEffect(doc, pageIndex, showDrawPad) {
        if (!showDrawPad && doc != null) {
            pagePreview = renderPdfPageBitmap(File(doc.filePath), pageIndex, maxWidthPx = 1100)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (showDrawPad) "Draw Signature" else "Fill & Sign PDF") },
                navigationIcon = {
                    IconButton(onClick = {
                        if (showDrawPad) showDrawPad = false else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!showDrawPad && doc == null) {
                        OutlinedButton(
                            onClick = { importPicker.launch(arrayOf("application/pdf")) },
                            modifier = Modifier.padding(end = 8.dp)
                        ) {
                            Icon(Icons.Rounded.FolderOpen, contentDescription = null)
                            Text(" Import")
                        }
                    }
                }
            )
        }
    ) { padding ->
        if (doc == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Choose a PDF to Fill & Sign, or import one from your device.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(docs, key = { it.id }) { item ->
                        Card(
                            onClick = { activeDocId = item.id },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text(item.title, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${item.pageCount} pages • ${formatFileSize(item.sizeBytes)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
            return@Scaffold
        }

        if (showDrawPad) {
            SignatureDrawStep(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                hasSavedSignature = signatureRepository.hasSavedSignature(),
                onUseSaved = {
                    scope.launch {
                        val saved = signatureRepository.loadSavedSignature()
                        if (saved != null) {
                            val elem = FillElement.SignatureStamp(
                                pageIndex = pageIndex,
                                normX = 0.50f,
                                normY = 0.72f,
                                normWidth = 0.34f,
                                bitmap = saved
                            )
                            placedElements.add(elem)
                            selectedElementId = elem.id
                            showDrawPad = false
                        }
                    }
                },
                onDoneDrawing = { bmp ->
                    scope.launch {
                        signatureRepository.saveSignature(bmp)
                        val elem = FillElement.SignatureStamp(
                            pageIndex = pageIndex,
                            normX = 0.50f,
                            normY = 0.72f,
                            normWidth = 0.34f,
                            bitmap = bmp
                        )
                        placedElements.add(elem)
                        selectedElementId = elem.id
                        showDrawPad = false
                    }
                }
            )
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Page navigation
            if (doc.pageCount > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = pageIndex > 0,
                        onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) }
                    ) { Text("Prev") }
                    Text("Page ${pageIndex + 1} / ${doc.pageCount}")
                    OutlinedButton(
                        enabled = pageIndex < doc.pageCount - 1,
                        onClick = { pageIndex = (pageIndex + 1).coerceAtMost(doc.pageCount - 1) }
                    ) { Text("Next") }
                }
            }

            // Tool strip: Sign, Text, Date, Check, Whiteout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ToolMiniButton(
                    icon = Icons.Rounded.Draw,
                    label = "Sign",
                    modifier = Modifier.weight(1f),
                    onClick = { showDrawPad = true }
                )
                ToolMiniButton(
                    icon = Icons.Rounded.TextFields,
                    label = "Text",
                    modifier = Modifier.weight(1f),
                    onClick = { showTextDialog = true }
                )
                ToolMiniButton(
                    icon = Icons.Rounded.CalendarToday,
                    label = "Date",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val today = SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date())
                        val elem = FillElement.TextStamp(
                            pageIndex = pageIndex,
                            normX = 0.14f,
                            normY = 0.76f,
                            normWidth = 0.30f,
                            text = today,
                            fontSizePt = 13f
                        )
                        placedElements.add(elem)
                        selectedElementId = elem.id
                    }
                )
                ToolMiniButton(
                    icon = Icons.Rounded.CheckBox,
                    label = "Check",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val elem = FillElement.CheckmarkStamp(
                            pageIndex = pageIndex,
                            normX = 0.18f,
                            normY = 0.45f,
                            normWidth = 0.06f
                        )
                        placedElements.add(elem)
                        selectedElementId = elem.id
                    }
                )
                ToolMiniButton(
                    icon = Icons.Rounded.CropSquare,
                    label = "Whiteout",
                    modifier = Modifier.weight(1f),
                    onClick = {
                        val elem = FillElement.WhiteoutBox(
                            pageIndex = pageIndex,
                            normX = 0.25f,
                            normY = 0.50f,
                            normWidth = 0.30f,
                            normHeight = 0.045f
                        )
                        placedElements.add(elem)
                        selectedElementId = elem.id
                    }
                )
            }

            // Interactive Page Canvas with draggable overlays
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .background(Color(0xFFE2E8F0), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                val pageBmp = pagePreview
                if (pageBmp != null) {
                    val aspect = pageBmp.width.toFloat() / pageBmp.height.toFloat().coerceAtLeast(1f)
                    var containerSize by remember { mutableStateOf(IntSize.Zero) }
                    val density = LocalDensity.current

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(aspect)
                            .onSizeChanged { containerSize = it }
                    ) {
                        Image(
                            bitmap = pageBmp.asImageBitmap(),
                            contentDescription = "PDF Page",
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )

                        placedElements
                            .filter { it.pageIndex == pageIndex }
                            .forEach { elem ->
                                val isSelected = elem.id == selectedElementId
                                val widthPx = (containerSize.width * elem.normWidth).coerceAtLeast(36f)
                                val heightPx = when (elem) {
                                    is FillElement.SignatureStamp -> {
                                        val sigAspect = elem.bitmap.height.toFloat() / elem.bitmap.width.toFloat().coerceAtLeast(1f)
                                        widthPx * sigAspect
                                    }
                                    is FillElement.WhiteoutBox -> (containerSize.height * elem.normHeight).coerceAtLeast(24f)
                                    is FillElement.CheckmarkStamp -> widthPx
                                    is FillElement.TextStamp -> with(density) { (elem.fontSizePt * 1.9f).sp.toPx() }
                                }
                                val offsetX = (containerSize.width * elem.normX).coerceIn(0f, (containerSize.width - widthPx).coerceAtLeast(0f))
                                val offsetY = (containerSize.height * elem.normY).coerceIn(0f, (containerSize.height - heightPx).coerceAtLeast(0f))

                                Box(
                                    modifier = Modifier
                                        .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
                                        .width(with(density) { widthPx.toDp() })
                                        .height(with(density) { heightPx.toDp() })
                                        .then(
                                            if (elem is FillElement.WhiteoutBox) {
                                                Modifier.background(Color.White)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .border(
                                            width = if (isSelected) 2.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary else Color(0x880F4C81),
                                            shape = RoundedCornerShape(4.dp)
                                        )
                                        .clickable { selectedElementId = elem.id }
                                        .pointerInput(elem.id, containerSize) {
                                            detectDragGestures(
                                                onDragStart = { selectedElementId = elem.id },
                                                onDrag = { change, dragAmount ->
                                                    change.consume()
                                                    if (containerSize.width > 0 && containerSize.height > 0) {
                                                        val idx = placedElements.indexOfFirst { it.id == elem.id }
                                                        if (idx >= 0) {
                                                            val cur = placedElements[idx]
                                                            val newX = (cur.normX + dragAmount.x / containerSize.width)
                                                                .coerceIn(0f, (1f - cur.normWidth).coerceAtLeast(0f))
                                                            val normH = heightPx / containerSize.height
                                                            val newY = (cur.normY + dragAmount.y / containerSize.height)
                                                                .coerceIn(0f, (1f - normH).coerceAtLeast(0f))
                                                            placedElements[idx] = when (cur) {
                                                                is FillElement.SignatureStamp -> cur.copy(normX = newX, normY = newY)
                                                                is FillElement.TextStamp -> cur.copy(normX = newX, normY = newY)
                                                                is FillElement.CheckmarkStamp -> cur.copy(normX = newX, normY = newY)
                                                                is FillElement.WhiteoutBox -> cur.copy(normX = newX, normY = newY)
                                                            }
                                                        }
                                                    }
                                                }
                                            )
                                        },
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    when (elem) {
                                        is FillElement.SignatureStamp -> {
                                            Image(
                                                bitmap = elem.bitmap.asImageBitmap(),
                                                contentDescription = "Signature",
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        is FillElement.TextStamp -> {
                                            Text(
                                                text = elem.text,
                                                color = Color(elem.color.r, elem.color.g, elem.color.b),
                                                fontSize = elem.fontSizePt.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 4.dp)
                                            )
                                        }
                                        is FillElement.CheckmarkStamp -> {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Checkmark",
                                                tint = Color(elem.color.r, elem.color.g, elem.color.b),
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                        is FillElement.WhiteoutBox -> Unit
                                    }
                                }
                            }
                    }
                } else {
                    CircularProgressIndicator()
                }
            }

            // Selected item size + delete controls
            val selectedElem = placedElements.firstOrNull { it.id == selectedElementId }
            if (selectedElem != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Size", modifier = Modifier.width(38.dp), style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = selectedElem.normWidth,
                        onValueChange = { newW ->
                            val idx = placedElements.indexOfFirst { it.id == selectedElem.id }
                            if (idx >= 0) {
                                placedElements[idx] = when (val cur = placedElements[idx]) {
                                    is FillElement.SignatureStamp -> cur.copy(normWidth = newW)
                                    is FillElement.TextStamp -> cur.copy(
                                        normWidth = newW,
                                        fontSizePt = (10f + newW * 24f).coerceIn(9f, 28f)
                                    )
                                    is FillElement.CheckmarkStamp -> cur.copy(normWidth = newW.coerceIn(0.03f, 0.16f))
                                    is FillElement.WhiteoutBox -> cur.copy(normWidth = newW)
                                }
                            }
                        },
                        valueRange = 0.05f..0.75f,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        placedElements.removeAll { it.id == selectedElem.id }
                        selectedElementId = null
                    }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Remove item", tint = MaterialTheme.colorScheme.error)
                    }
                }
            }

            errorMessage?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    scope.launch {
                        if (!checkCanExport()) {
                            onRequestUnlockGate("Daily free limit reached.")
                            return@launch
                        }
                        isSaving = true
                        errorMessage = null
                        val outFile = documentRepository.newWorkingPdfFile("filled")
                        when (val res = signatureEngine.applyFillElements(File(doc.filePath), outFile, placedElements.toList())) {
                            is PdfOperationResult.Success -> {
                                val savedDoc = documentRepository.registerFile(
                                    file = res.outputFile,
                                    title = "${doc.title}_signed",
                                    pageCount = res.pageCount,
                                    sourceType = DocumentSourceType.SIGNED
                                )
                                consumeExportCredit()
                                isSaving = false
                                onSigned(savedDoc.id)
                            }
                            is PdfOperationResult.Failure -> {
                                isSaving = false
                                errorMessage = res.message
                            }
                        }
                    }
                },
                enabled = placedElements.isNotEmpty() && !isSaving,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (isSaving) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.onPrimary, strokeWidth = 2.dp)
                } else {
                    Icon(Icons.Rounded.Check, contentDescription = null)
                    Text("  Save Filled & Signed PDF (${placedElements.size})")
                }
            }
        }
    }

    if (showTextDialog) {
        var textInput by remember { mutableStateOf("") }
        var inkColor by remember { mutableStateOf(FillInkColor.BLACK) }
        AlertDialog(
            onDismissRequest = { showTextDialog = false },
            title = { Text("Add Text to Page") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textInput,
                        onValueChange = { textInput = it },
                        label = { Text("Name, Address, ID#, etc.") },
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FillInkColor.entries.forEach { color ->
                            FilterChip(
                                selected = inkColor == color,
                                onClick = { inkColor = color },
                                label = { Text(color.label) }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = textInput.isNotBlank(),
                    onClick = {
                        val elem = FillElement.TextStamp(
                            pageIndex = pageIndex,
                            normX = 0.14f,
                            normY = 0.40f,
                            normWidth = 0.40f,
                            text = textInput.trim(),
                            fontSizePt = 14f,
                            color = inkColor
                        )
                        placedElements.add(elem)
                        selectedElementId = elem.id
                        showTextDialog = false
                    }
                ) { Text("Place") }
            },
            dismissButton = {
                TextButton(onClick = { showTextDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ToolMiniButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(10.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
private fun SignatureDrawStep(
    modifier: Modifier,
    hasSavedSignature: Boolean,
    onUseSaved: () -> Unit,
    onDoneDrawing: (Bitmap) -> Unit
) {
    val strokes = remember { mutableStateListOf<InkStroke>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var inkColor by remember { mutableStateOf(Color(0xFF0F172A)) }
    var canvasSize by remember { mutableStateOf(IntSize(900, 450)) }

    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            "Sign below with your finger. Saved cleanly with a transparent background.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = inkColor == Color(0xFF0F172A),
                onClick = { inkColor = Color(0xFF0F172A) },
                label = { Text("Black") }
            )
            FilterChip(
                selected = inkColor == Color(0xFF0F4C81),
                onClick = { inkColor = Color(0xFF0F4C81) },
                label = { Text("Blue Ink") }
            )
            Spacer(Modifier.weight(1f))
            if (hasSavedSignature) {
                OutlinedButton(onClick = onUseSaved) {
                    Icon(Icons.Rounded.Draw, contentDescription = null)
                    Text(" Use Saved")
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color.White, RoundedCornerShape(16.dp))
                .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(16.dp))
                .onSizeChanged { canvasSize = it }
                .pointerInput(inkColor) {
                    detectDragGestures(
                        onDragStart = { start -> activePoints = listOf(start) },
                        onDrag = { change, _ ->
                            change.consume()
                            activePoints = activePoints + change.position
                        },
                        onDragEnd = {
                            if (activePoints.isNotEmpty()) {
                                strokes.add(InkStroke(activePoints, inkColor, 10f))
                                activePoints = emptyList()
                            }
                        },
                        onDragCancel = { activePoints = emptyList() }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val all = if (activePoints.isNotEmpty()) {
                    strokes + InkStroke(activePoints, inkColor, 10f)
                } else {
                    strokes
                }
                all.forEach { stroke ->
                    if (stroke.points.size >= 2) {
                        val path = Path().apply {
                            moveTo(stroke.points.first().x, stroke.points.first().y)
                            stroke.points.drop(1).forEach { pt -> lineTo(pt.x, pt.y) }
                        }
                        drawPath(
                            path = path,
                            color = stroke.color,
                            style = Stroke(
                                width = stroke.strokeWidthPx,
                                cap = StrokeCap.Round,
                                join = StrokeJoin.Round
                            )
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null)
                Text(" Undo")
            }
            OutlinedButton(
                onClick = { strokes.clear() },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                Text(" Clear")
            }
            Button(
                onClick = {
                    val bmp = renderTransparentSignatureBitmap(
                        strokes = strokes,
                        width = canvasSize.width.coerceAtLeast(300),
                        height = canvasSize.height.coerceAtLeast(180)
                    )
                    onDoneDrawing(bmp)
                },
                enabled = strokes.isNotEmpty(),
                modifier = Modifier.weight(1.4f)
            ) {
                Text("Place on PDF")
            }
        }
    }
}

private fun renderTransparentSignatureBitmap(
    strokes: List<InkStroke>,
    width: Int,
    height: Int
): Bitmap {
    val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    strokes.forEach { stroke ->
        if (stroke.points.size >= 2) {
            paint.color = stroke.color.toArgb()
            paint.strokeWidth = stroke.strokeWidthPx
            val path = AndroidPath().apply {
                moveTo(stroke.points.first().x, stroke.points.first().y)
                stroke.points.drop(1).forEach { pt -> lineTo(pt.x, pt.y) }
            }
            canvas.drawPath(path, paint)
        }
    }
    return bmp
}
