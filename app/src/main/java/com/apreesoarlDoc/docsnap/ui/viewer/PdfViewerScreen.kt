package com.apreesoarlDoc.docsnap.ui.viewer

import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.apreesoarlDoc.docsnap.data.repository.DocumentRepository
import com.apreesoarlDoc.docsnap.ui.util.formatFileSize
import com.apreesoarlDoc.docsnap.ui.util.renderPdfPageBitmap
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PdfViewerScreen(
    docId: String,
    documentRepository: DocumentRepository,
    onSignClick: (String) -> Unit,
    onOrganizeClick: (String) -> Unit,
    onCompressClick: (String) -> Unit,
    onOcrClick: (String) -> Unit,
    onProtectClick: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val docs by documentRepository.documents.collectAsState()
    val doc = remember(docId, docs) { docs.firstOrNull { it.id == docId } }

    var pageIndex by remember { mutableIntStateOf(0) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    LaunchedEffect(doc, pageIndex) {
        if (doc != null) {
            pageBitmap = renderPdfPageBitmap(File(doc.filePath), pageIndex, maxWidthPx = 1400)
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(doc?.title ?: "PDF Preview", maxLines = 1)
                        doc?.let {
                            Text(
                                "${it.pageCount} pages • ${formatFileSize(it.sizeBytes)} • No Watermark",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    doc?.let { current ->
                        IconButton(onClick = {
                            context.startActivity(
                                Intent.createChooser(
                                    documentRepository.createShareIntent(current),
                                    "Share PDF"
                                )
                            )
                        }) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share PDF")
                        }
                        Box {
                            IconButton(onClick = { moreMenuExpanded = true }) {
                                Icon(Icons.Rounded.MoreVert, contentDescription = "More tools")
                            }
                            DropdownMenu(
                                expanded = moreMenuExpanded,
                                onDismissRequest = { moreMenuExpanded = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Extract Text (OCR)") },
                                    leadingIcon = { Icon(Icons.Rounded.TextSnippet, null) },
                                    onClick = { moreMenuExpanded = false; onOcrClick(current.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Compress PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.Compress, null) },
                                    onClick = { moreMenuExpanded = false; onCompressClick(current.id) }
                                )
                                DropdownMenuItem(
                                    text = { Text("Password-Lock PDF") },
                                    leadingIcon = { Icon(Icons.Rounded.Lock, null) },
                                    onClick = { moreMenuExpanded = false; onProtectClick(current.id) }
                                )
                            }
                        }
                    }
                }
            )
        },
        bottomBar = {
            doc?.let { current ->
                BottomAppBar {
                    TextButton(
                        onClick = {
                            scope.launch {
                                val res = documentRepository.saveToDownloads(current)
                                snackbarHostState.showSnackbar(
                                    res.fold(
                                        onSuccess = { path -> "Saved to $path" },
                                        onFailure = { err -> err.localizedMessage ?: "Save failed" }
                                    )
                                )
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Save")
                    }
                    TextButton(
                        onClick = { onOrganizeClick(current.id) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.ViewCarousel, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Pages")
                    }
                    TextButton(
                        onClick = { onSignClick(current.id) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.Draw, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Fill & Sign")
                    }
                }
            }
        }
    ) { padding ->
        if (doc == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("Document not found.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Color(0xFFE2E8F0))
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(12.dp),
                contentAlignment = Alignment.Center
            ) {
                val bmp = pageBitmap
                if (bmp != null) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "PDF Page ${pageIndex + 1}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = if (doc.sourceType.name == "PROTECTED") {
                            "Password-protected PDF preview is locked."
                        } else {
                            "Rendering page..."
                        },
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (doc.pageCount > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedButton(
                        enabled = pageIndex > 0,
                        onClick = { pageIndex = (pageIndex - 1).coerceAtLeast(0) }
                    ) { Text("Previous") }
                    Text("Page ${pageIndex + 1} of ${doc.pageCount}")
                    OutlinedButton(
                        enabled = pageIndex < doc.pageCount - 1,
                        onClick = { pageIndex = (pageIndex + 1).coerceAtMost(doc.pageCount - 1) }
                    ) { Text("Next") }
                }
            }
        }
    }
}
