package work.flamme.wouahmail.ui.components

import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.AttachmentKind
import work.flamme.wouahmail.core.attachmentKind
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.core.typeLabel
import work.flamme.wouahmail.mail.PickedAttachment
import work.flamme.wouahmail.ui.AttachmentActions
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import java.io.File

private val MutedWhite = Color(0xB3FFFFFF)

/** Full-screen gallery: image (zoom), video, PDF; other types go to the system. */
@Composable
fun AttachmentViewer(attachments: List<Attachment>, startIndex: Int, actions: AttachmentActions, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, maxOf(0, attachments.size - 1))) { attachments.size }
    var zoomed by remember { mutableStateOf(false) }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Column(Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding()) {
            val current = attachments.getOrNull(pager.currentPage)
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.xs, vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) { Icon(Icons.Filled.Close, "Fermer", tint = Color.White) }
                if (current != null) {
                    Column(Modifier.weight(1f)) {
                        Text(current.filename, style = Type.bodySemibold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${typeLabel(current.mimeType, current.filename)} · ${formatFileSize(current.sizeBytes)}" +
                                if (attachments.size > 1) "  ·  ${pager.currentPage + 1}/${attachments.size}" else "",
                            style = Type.caption, color = MutedWhite,
                        )
                    }
                    val busy = actions.progress.value?.takeIf { it.id == current.id }
                    if (busy != null) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs), modifier = Modifier.padding(end = Spacing.md)) {
                            CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
                            busy.ratio?.let { Text("${(it * 100).toInt()} %", style = Type.caption, color = Color.White) }
                        }
                    } else {
                        IconButton(onClick = { actions.save(current) }) { Icon(Icons.Filled.FileDownload, "Télécharger", tint = Color.White) }
                        IconButton(onClick = { actions.share(current) }) { Icon(Icons.Filled.Share, "Partager", tint = Color.White) }
                    }
                }
            }
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !zoomed, beyondViewportPageCount = 0) { page ->
                ViewerPage(attachments[page], active = page == pager.currentPage, actions) { zoomed = it }
            }
        }
    }
}

@Composable
private fun ViewerPage(a: Attachment, active: Boolean, actions: AttachmentActions, onZoomChange: (Boolean) -> Unit) {
    var path by remember(a.id) { mutableStateOf<String?>(null) }
    var error by remember(a.id) { mutableStateOf<String?>(null) }
    var declined by remember(a.id) { mutableStateOf(false) }
    val kind = attachmentKind(a.mimeType, a.filename)
    // Only the visible page downloads, so swiping past big files costs nothing.
    LaunchedEffect(active, declined) {
        if (!active || path != null || declined) return@LaunchedEffect
        if (!actions.allowDownload(a)) { declined = true; return@LaunchedEffect }
        runCatching { actions.resolve(a.id) }
            .onSuccess { path = it.localPath }
            .onFailure { error = it.message ?: it.toString() }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val p = path
        when {
            declined -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Text("Téléchargement annulé.", style = Type.body, color = Color.White)
                AppButton("Télécharger") { declined = false }
            }
            error != null -> Text(error!!, style = Type.body, color = Color.White, modifier = Modifier.padding(Spacing.xl))
            p == null -> CircularProgressIndicator(color = Color.White)
            kind == AttachmentKind.IMAGE -> ZoomableImage(p, onZoomChange)
            kind == AttachmentKind.VIDEO -> if (active) VideoPlayer(p)
            kind == AttachmentKind.PDF -> PdfPages(p)
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                Icon(Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = Color.White, modifier = Modifier.size(64.dp))
                Text(a.filename, style = Type.body, color = Color.White)
                AppButton("Ouvrir avec…") { actions.openWith(a, File(p)) }
            }
        }
    }
}

@Composable
private fun ZoomableImage(path: String, onZoomChange: (Boolean) -> Unit) {
    val bitmap = rememberBitmap(path, 2048)
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val state = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offset = if (scale <= 1f) Offset.Zero else offset + pan
        onZoomChange(scale > 1.01f)
    }
    if (bitmap == null) { CircularProgressIndicator(color = Color.White); return }
    Image(
        bitmap, null, contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero; onZoomChange(false) } else { scale = 2.5f; onZoomChange(true) }
                })
            }
            .transformable(state, canPan = { scale > 1f })
            .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
    )
}

@Composable
private fun VideoPlayer(path: String) {
    AndroidView(
        factory = { ctx ->
            VideoView(ctx).apply {
                val controller = MediaController(ctx)
                controller.setAnchorView(this)
                setMediaController(controller)
                setVideoURI(Uri.fromFile(File(path)))
                setOnPreparedListener { start() }
            }
        },
        onRelease = { it.stopPlayback() },
        modifier = Modifier.fillMaxWidth(),
    )
}

/** Every page of a PDF rendered with the system PdfRenderer, scrolled vertically. */
@Composable
private fun PdfPages(path: String) {
    val renderer by produceState<Pair<ParcelFileDescriptor, PdfRenderer>?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val fd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                fd to PdfRenderer(fd)
            }.getOrNull()
        }
    }
    DisposableEffect(renderer) { onDispose { renderer?.let { runCatching { it.second.close(); it.first.close() } } } }
    val r = renderer?.second
    if (r == null) { CircularProgressIndicator(color = Color.White); return }
    LazyColumn(Modifier.clipScroll().fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        items(r.pageCount) { index ->
            val page by produceState<Bitmap?>(null, r, index) {
                value = withContext(Dispatchers.IO) {
                    synchronized(r) {
                        runCatching {
                            r.openPage(index).use { pg ->
                                val width = 1400
                                val bmp = Bitmap.createBitmap(width, (width.toFloat() * pg.height / pg.width).toInt(), Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(AColor.WHITE)
                                pg.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                bmp
                            }
                        }.getOrNull()
                    }
                }
            }
            val b = page
            if (b != null) Image(b.asImageBitmap(), "Page ${index + 1}", modifier = Modifier.fillMaxWidth().aspectRatio(b.width.toFloat() / b.height))
            else Box(Modifier.fillMaxWidth().aspectRatio(0.707f).background(Color(0xFF222222)))
        }
        item { Spacer(Modifier.height(Spacing.md)) }
    }
}

/** Gallery, camera or document picker; the picked files are described by the mail service. */
@Composable
fun rememberAttachmentPicker(onPicked: (List<PickedAttachment>) -> Unit): (AttachmentSource) -> Unit {
    val context = LocalContext.current
    val mail = LocalMail.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val deliver: (List<Uri>) -> Unit = { uris ->
        if (uris.isNotEmpty()) scope.launch {
            val files = withContext(Dispatchers.IO) { uris.mapNotNull { runCatching { mail.describePicked(it) }.getOrNull() } }
            if (files.isNotEmpty()) onPicked(files)
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(), deliver)
    val documents = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments(), deliver)
    var photoUri by remember { mutableStateOf<Uri?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok -> photoUri?.takeIf { ok }?.let { deliver(listOf(it)) } }
    return { source ->
        when (source) {
            AttachmentSource.GALLERY -> gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
            AttachmentSource.DOCUMENT -> documents.launch(arrayOf("*/*"))
            AttachmentSource.CAMERA -> {
                val dir = File(context.cacheDir, "camera").apply { mkdirs() }
                val file = File(dir, "Photo_${java.text.SimpleDateFormat("yyyyMMdd_HHmmss", java.util.Locale.ROOT).format(System.currentTimeMillis())}.jpg")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                photoUri = uri
                runCatching { camera.launch(uri) }
            }
        }
    }
}
