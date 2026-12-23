package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.NavigateBefore
import androidx.compose.material.icons.automirrored.outlined.NavigateNext
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FitScreen
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.InvertColors
import androidx.compose.material.icons.outlined.Slideshow
import androidx.compose.material.icons.outlined.TableChart
import androidx.compose.material.icons.outlined.TextDecrease
import androidx.compose.material.icons.outlined.TextIncrease
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material.icons.outlined.ZoomOut
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.engine.OfficeParser
import com.example.model.OfficeDocument
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalBrowserChrome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.Locale

private data class DocTypeStyle(
    val badge: String,
    val label: String,
    val color: Color,
    val icon: ImageVector
)

private fun docTypeStyleFor(fileName: String?): DocTypeStyle {
    val ext = fileName?.substringAfterLast('.', "")?.lowercase(Locale.ROOT) ?: ""
    return when (ext) {
        "pdf" -> DocTypeStyle("PDF", "Dokumen PDF", Color(0xFFDC2626), Icons.Outlined.Description)
        "doc", "docx", "odt", "rtf" -> DocTypeStyle(ext.uppercase(), "Dokumen Teks", Color(0xFF2563EB), Icons.Outlined.Description)
        "xls", "xlsx", "ods", "csv", "tsv" -> DocTypeStyle(ext.uppercase(), "Spreadsheet", Color(0xFF059669), Icons.Outlined.TableChart)
        "ppt", "pptx", "odp" -> DocTypeStyle(ext.uppercase(), "Presentasi", Color(0xFFD97706), Icons.Outlined.Slideshow)
        "json", "xml", "kt", "java", "cpp", "c", "h", "py", "js", "css", "yaml", "yml", "ini", "conf", "log" ->
            DocTypeStyle(ext.uppercase(), "Kode & Log", Color(0xFF7C3AED), Icons.Outlined.Description)
        "" -> DocTypeStyle("DOC", "PDF & Office", Color(0xFF2563EB), Icons.Outlined.Description)
        else -> DocTypeStyle(ext.take(4).uppercase(), "Dokumen Teks", Color(0xFF475569), Icons.Outlined.Description)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DocumentViewerScreen(
    selectedDoc: Pair<Uri, String>?,
    isDarkTheme: Boolean,
    onSelectDoc: (Uri, String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    // Ensure hardware/gesture Back always returns to previous browser screen
    BackHandler(onBack = onNavigateBack)

    val context = LocalContext.current
    val chrome = LocalBrowserChrome.current
    var invertPdfNight by remember(isDarkTheme) { mutableStateOf(isDarkTheme) }

    val openDocLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            var displayName = "dokumen"
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) displayName = c.getString(0) ?: "dokumen"
                }
            }
            onSelectDoc(uri, displayName)
        }
    }

    val launchPicker: () -> Unit = {
        openDocLauncher.launch(
            arrayOf(
                "application/pdf",
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/vnd.openxmlformats-officedocument.presentationml.presentation",
                "text/*",
                "application/json",
                "*/*"
            )
        )
    }

    val style = remember(selectedDoc?.second) { docTypeStyleFor(selectedDoc?.second) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Modern Document Header Bar
        Surface(
            color = chrome.toolbarColor,
            tonalElevation = 1.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = style.color.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, style.color.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = style.badge,
                        color = style.color,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = selectedDoc?.second ?: "Viewer Dokumen",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = style.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                if (selectedDoc?.second?.endsWith(".pdf", ignoreCase = true) == true) {
                    Surface(
                        shape = CircleShape,
                        color = if (invertPdfNight) chrome.accentSoft else MaterialTheme.colorScheme.surfaceVariant
                    ) {
                        IconButton(onClick = { invertPdfNight = !invertPdfNight }) {
                            Icon(
                                Icons.Outlined.InvertColors,
                                contentDescription = "Mode malam PDF",
                                tint = if (invertPdfNight) chrome.accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
                Button(
                    onClick = launchPicker,
                    colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                    shape = RoundedCornerShape(chrome.cornerRadius + 2.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier.testTag("open_document_button")
                ) {
                    Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Buka File")
                }
            }
        }
        HorizontalDivider(color = chrome.borderColor, thickness = chrome.borderWidth)

        if (selectedDoc == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                    tonalElevation = 2.dp,
                    modifier = Modifier.widthIn(max = 460.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(68.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    Brush.linearGradient(
                                        listOf(chrome.accent.copy(alpha = 0.22f), style.color.copy(alpha = 0.16f))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Outlined.Description, null, tint = chrome.accent, modifier = Modifier.size(34.dp))
                        }
                        Text(
                            "Viewer PDF & Office Modern",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            "Baca dokumen, spreadsheet, dan presentasi langsung di Bali Browser dengan tampilan rapi dan nyaman di mata.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            listOf("PDF", "DOCX", "XLSX", "PPTX", "ODT", "CSV", "RTF", "TXT").forEach { fmt ->
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = chrome.accentSoft
                                ) {
                                    Text(
                                        fmt,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = chrome.accent,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Button(
                            onClick = launchPicker,
                            colors = ButtonDefaults.buttonColors(containerColor = chrome.accent),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Outlined.FolderOpen, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Pilih File Dokumen")
                        }
                    }
                }
            }
        } else {
            val (uri, name) = selectedDoc
            if (name.endsWith(".pdf", ignoreCase = true)) {
                PdfRendererView(uri = uri, nightInvert = invertPdfNight)
            } else if (name.substringAfterLast('.').lowercase() in listOf("doc", "docx", "xls", "xlsx", "pptx")) {
                com.example.ui.components.WebDocViewer(uri, name.substringAfterLast('.').lowercase())
            } else {
                OfficeDocumentView(uri = uri, fileName = name)
            }
        }
    }
}

@Composable
private fun PdfRendererView(uri: Uri, nightInvert: Boolean) {
    val context = LocalContext.current
    val chrome = LocalBrowserChrome.current
    val renderMutex = remember(uri) { Mutex() }
    var renderer by remember(uri) { mutableStateOf<PdfRenderer?>(null) }
    var pfd by remember(uri) { mutableStateOf<ParcelFileDescriptor?>(null) }
    var pageCount by remember(uri) { mutableIntStateOf(0) }
    var currentPage by remember(uri) { mutableIntStateOf(0) }
    var bitmap by remember(uri) { mutableStateOf<Bitmap?>(null) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var isRendering by remember(uri) { mutableStateOf(true) }
    var errorMsg by remember(uri) { mutableStateOf<String?>(null) }

    LaunchedEffect(uri) {
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                runCatching {
                    val descriptor = context.contentResolver.openFileDescriptor(uri, "r")
                        ?: error("Tidak bisa membuka PDF")
                    val r = PdfRenderer(descriptor)
                    pfd = descriptor
                    renderer = r
                    pageCount = r.pageCount
                    currentPage = 0
                    errorMsg = null
                }.onFailure {
                    errorMsg = it.localizedMessage ?: "Gagal membuka PDF"
                    isRendering = false
                }
            }
        }
    }

    DisposableEffect(uri) {
        onDispose {
            // Safe guarded close prevents IllegalStateException if user presses Back mid-render
            val r = renderer
            val d = pfd
            renderer = null
            pfd = null
            if (renderMutex.tryLock()) {
                try {
                    runCatching { r?.close() }
                    runCatching { d?.close() }
                } finally {
                    renderMutex.unlock()
                }
            }
        }
    }

    LaunchedEffect(renderer, currentPage, zoom) {
        val r = renderer ?: return@LaunchedEffect
        if (currentPage !in 0 until pageCount) return@LaunchedEffect
        isRendering = true
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                runCatching {
                    r.openPage(currentPage).use { page ->
                        val scale = (1.6f * zoom).coerceIn(1.0f, 3.0f)
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).toInt(),
                            (page.height * scale).toInt(),
                            Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(android.graphics.Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap = bmp
                    }
                }
            }
        }
        isRendering = false
    }

    val invertFilter = remember(nightInvert) {
        if (nightInvert) {
            ColorFilter.colorMatrix(
                ColorMatrix(
                    floatArrayOf(
                        -1f, 0f, 0f, 0f, 255f,
                        0f, -1f, 0f, 0f, 255f,
                        0f, 0f, -1f, 0f, 255f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        } else null
    }

    if (errorMsg != null) {
        EmptyStateBox(Icons.Outlined.Description, "Gagal membaca PDF", errorMsg ?: "")
        return
    }

    val deskColor = if (nightInvert) Color(0xFF0E1015) else Color(0xFFE7EAF0)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(deskColor)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .horizontalScroll(rememberScrollState())
                .padding(start = 12.dp, end = 12.dp, top = 14.dp, bottom = 92.dp),
            contentAlignment = Alignment.TopCenter
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    shadowElevation = 6.dp,
                    color = if (nightInvert) Color(0xFF1A1D24) else Color.White,
                    border = BorderStroke(0.5.dp, Color.Black.copy(alpha = 0.08f)),
                    modifier = Modifier.widthIn(max = 900.dp)
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Halaman PDF ${currentPage + 1}",
                        contentScale = ContentScale.Fit,
                        colorFilter = invertFilter,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                    )
                }
            } else {
                ViewerLoadingCard("Memuat halaman PDF...")
            }
        }

        if (isRendering && bitmap != null) {
            LinearProgressIndicator(
                color = chrome.accent,
                trackColor = Color.Transparent,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
                    .align(Alignment.TopCenter)
            )
        }

        // Sleek floating control pill
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
            shadowElevation = 8.dp,
            tonalElevation = 4.dp,
            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(horizontal = 12.dp, vertical = 14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                IconButton(onClick = { if (currentPage > 0) currentPage-- }, enabled = currentPage > 0) {
                    Icon(Icons.AutoMirrored.Outlined.NavigateBefore, "Halaman sebelumnya")
                }
                Text(
                    "${if (pageCount > 0) currentPage + 1 else 0} / $pageCount",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                IconButton(
                    onClick = { if (currentPage < pageCount - 1) currentPage++ },
                    enabled = currentPage < pageCount - 1
                ) {
                    Icon(Icons.AutoMirrored.Outlined.NavigateNext, "Halaman berikutnya")
                }
                VerticalDivider(
                    modifier = Modifier.height(24.dp).padding(horizontal = 4.dp),
                    color = chrome.borderColor
                )
                IconButton(onClick = { zoom = (zoom - 0.25f).coerceAtLeast(0.75f) }) {
                    Icon(Icons.Outlined.ZoomOut, "Perkecil", modifier = Modifier.size(20.dp))
                }
                Text(
                    "${(zoom * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium
                )
                IconButton(onClick = { zoom = (zoom + 0.25f).coerceAtMost(2.5f) }) {
                    Icon(Icons.Outlined.ZoomIn, "Perbesar", modifier = Modifier.size(20.dp))
                }
                if (zoom != 1f) {
                    IconButton(onClick = { zoom = 1f }) {
                        Icon(Icons.Outlined.FitScreen, "Reset zoom", modifier = Modifier.size(19.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewerLoadingCard(message: String) {
    val chrome = LocalBrowserChrome.current
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
            tonalElevation = 2.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = chrome.accent,
                    strokeWidth = 2.5.dp,
                    modifier = Modifier.size(20.dp)
                )
                Text(message, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private fun columnLetters(index: Int): String {
    var n = index
    val sb = StringBuilder()
    do {
        sb.insert(0, ('A' + (n % 26)))
        n = n / 26 - 1
    } while (n >= 0)
    return sb.toString()
}

@Composable
private fun OfficeDocumentView(uri: Uri, fileName: String) {
    val context = LocalContext.current
    val chrome = LocalBrowserChrome.current
    var sheetIndex by remember(uri, fileName) { mutableIntStateOf(0) }
    var doc by remember(uri, fileName, sheetIndex) { mutableStateOf<OfficeDocument?>(null) }

    LaunchedEffect(uri, fileName, sheetIndex) {
        doc = withContext(Dispatchers.IO) {
            OfficeParser.parseFromUri(context, uri, fileName, sheetIndex)
        }
    }

    val loaded = doc
    if (loaded == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            ViewerLoadingCard("Menyiapkan dokumen...")
        }
        return
    }

    when (loaded) {
        is OfficeDocument.ErrorDoc -> {
            EmptyStateBox(Icons.Outlined.Description, "Tidak dapat membuka file", loaded.message)
        }

        is OfficeDocument.TextDoc -> {
            val isCode = fileName.substringAfterLast('.', "").lowercase() in setOf(
                "json", "xml", "kt", "java", "cpp", "c", "h", "py", "js", "css", "yaml", "yml", "ini", "conf", "log"
            )
            var textScale by remember { mutableFloatStateOf(1f) }
            Column(modifier = Modifier.fillMaxSize()) {
                // Reading comfort toolbar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        "${loaded.paragraphs.size} paragraf",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { textScale = (textScale - 0.1f).coerceAtLeast(0.8f) }) {
                            Icon(Icons.Outlined.TextDecrease, "Perkecil teks", modifier = Modifier.size(19.dp))
                        }
                        Text("${(textScale * 100).toInt()}%", style = MaterialTheme.typography.labelSmall)
                        IconButton(onClick = { textScale = (textScale + 0.1f).coerceAtMost(1.5f) }) {
                            Icon(Icons.Outlined.TextIncrease, "Perbesar teks", modifier = Modifier.size(19.dp))
                        }
                    }
                }
                HorizontalDivider(color = chrome.borderColor, thickness = 0.5.dp)

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isCode && chrome.isDark) Color(0xFF14161D) else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                        tonalElevation = 1.dp,
                        modifier = Modifier
                            .padding(14.dp)
                            .widthIn(max = 820.dp)
                            .fillMaxSize()
                    ) {
                        LazyColumn(
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(if (isCode) 4.dp else 10.dp)
                        ) {
                            items(loaded.paragraphs) { p ->
                                if (p.isHeading && !isCode) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(4.dp)
                                                .height(22.dp)
                                                .clip(RoundedCornerShape(2.dp))
                                                .background(chrome.accent)
                                        )
                                        Text(
                                            text = p.text,
                                            fontSize = (18f * textScale).sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                } else {
                                    Text(
                                        text = p.text,
                                        fontFamily = if (isCode) JetBrainsMonoFontFamily else MaterialTheme.typography.bodyLarge.fontFamily,
                                        fontSize = ((if (isCode) 12.5f else 15f) * textScale).sp,
                                        lineHeight = ((if (isCode) 19f else 23f) * textScale).sp,
                                        fontWeight = if (p.isBold) FontWeight.SemiBold else FontWeight.Normal,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        is OfficeDocument.SpreadsheetDoc -> {
            val colCount = remember(loaded.rows) { loaded.rows.maxOfOrNull { it.size } ?: 0 }
            Column(modifier = Modifier.fillMaxSize()) {
                // Sheet Tabs Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surface)
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    loaded.sheetNames.forEachIndexed { idx, sName ->
                        val active = idx == loaded.activeSheetIndex
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (active) Color(0xFF059669) else MaterialTheme.colorScheme.surfaceVariant,
                            onClick = { sheetIndex = idx }
                        ) {
                            Text(
                                text = sName,
                                color = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = chrome.accentSoft
                    ) {
                        Text(
                            text = "${loaded.rows.size} baris • $colCount kolom",
                            style = MaterialTheme.typography.labelSmall,
                            color = chrome.accent,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                HorizontalDivider(color = chrome.borderColor, thickness = 0.5.dp)

                val hScroll = rememberScrollState()
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .horizontalScroll(hScroll)
                ) {
                    // Column letter header row (A, B, C...)
                    item(key = "col_headers") {
                        Row {
                            Surface(
                                border = BorderStroke(0.5.dp, chrome.borderColor),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.width(44.dp)
                            ) {
                                Text(
                                    "#",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                            for (c in 0 until colCount) {
                                Surface(
                                    border = BorderStroke(0.5.dp, chrome.borderColor),
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    modifier = Modifier.width(136.dp)
                                ) {
                                    Text(
                                        columnLetters(c),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        textAlign = TextAlign.Center,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(vertical = 8.dp)
                                    )
                                }
                            }
                        }
                    }
                    itemsIndexed(loaded.rows) { rIdx, row ->
                        val isHeader = rIdx == 0
                        val rowBg = when {
                            isHeader -> Color(0xFF059669).copy(alpha = 0.12f)
                            rIdx % 2 == 0 -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            else -> MaterialTheme.colorScheme.surface
                        }
                        Row(modifier = Modifier.background(rowBg)) {
                            Surface(
                                border = BorderStroke(0.5.dp, chrome.borderColor),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                modifier = Modifier.width(44.dp)
                            ) {
                                Text(
                                    "${rIdx + 1}",
                                    style = MaterialTheme.typography.labelSmall,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(vertical = 9.dp)
                                )
                            }
                            for (c in 0 until colCount) {
                                val cell = row.getOrNull(c).orEmpty()
                                Surface(
                                    border = BorderStroke(0.5.dp, chrome.borderColor.copy(alpha = 0.7f)),
                                    color = rowBg,
                                    modifier = Modifier.width(136.dp)
                                ) {
                                    Text(
                                        text = cell.ifBlank { " " },
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (isHeader) FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 9.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        is OfficeDocument.PresentationDoc -> {
            var slideIdx by remember(loaded) { mutableIntStateOf(0) }
            val total = loaded.slides.size
            val slide = loaded.slides.getOrNull(slideIdx)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                LinearProgressIndicator(
                    progress = { if (total > 0) (slideIdx + 1f) / total else 0f },
                    color = Color(0xFFD97706),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 860.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .widthIn(max = 860.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (slide != null) {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 10f)
                        ) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(Color(0xFFD97706), chrome.accent)
                                            )
                                        )
                                )
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(rememberScrollState())
                                        .padding(24.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = Color(0xFFD97706).copy(alpha = 0.14f)
                                        ) {
                                            Text(
                                                "SLIDE ${slideIdx + 1}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.ExtraBold,
                                                color = Color(0xFFD97706),
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                            )
                                        }
                                        Text(
                                            "${slideIdx + 1} dari $total",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        slide.title,
                                        style = MaterialTheme.typography.headlineSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    HorizontalDivider(color = chrome.borderColor)
                                    slide.bullets.forEach { b ->
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            verticalAlignment = Alignment.Top
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .padding(top = 8.dp)
                                                    .size(7.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFD97706))
                                            )
                                            Text(
                                                b,
                                                style = MaterialTheme.typography.bodyLarge,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom slide navigation pill
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(chrome.borderWidth, chrome.borderColor),
                    shadowElevation = 4.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        IconButton(onClick = { if (slideIdx > 0) slideIdx-- }, enabled = slideIdx > 0) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateBefore, "Slide sebelumnya")
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                            val showDots = total.coerceAtMost(8)
                            repeat(showDots) { idx ->
                                val active = idx == (slideIdx % showDots)
                                Box(
                                    modifier = Modifier
                                        .height(7.dp)
                                        .width(if (active) 20.dp else 7.dp)
                                        .clip(CircleShape)
                                        .background(if (active) Color(0xFFD97706) else MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }
                        }
                        IconButton(
                            onClick = { if (slideIdx < loaded.slides.lastIndex) slideIdx++ },
                            enabled = slideIdx < loaded.slides.lastIndex
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.NavigateNext, "Slide berikutnya")
                        }
                    }
                }
            }
        }
    }
}
