package work.flamme.wouahmail.ui

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.effectiveMimeType
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.mail.MailService
import java.io.File
import kotlin.coroutines.resume

/** The attachment has a usable copy on the phone. */
fun Attachment.isLocal() = localPath != null && File(localPath).exists()

private fun onCellular(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    cm.getNetworkCapabilities(cm.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) == true
}.getOrDefault(false)

/** First page of a PDF, rendered on white (cached next to the file). */
fun pdfThumbnail(file: File, width: Int = 600): Bitmap? = runCatching {
    val cached = File(file.parentFile, ".thumb_${file.name}.png")
    if (cached.exists()) return@runCatching android.graphics.BitmapFactory.decodeFile(cached.path)
    ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use { renderer ->
            renderer.openPage(0).use { page ->
                val height = (width.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(AColor.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                runCatching { cached.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) } }
                bitmap
            }
        }
    }
}.getOrNull()

/** A frame of a video (local file). */
fun videoThumbnail(file: File): Bitmap? = runCatching {
    MediaMetadataRetriever().run {
        try { setDataSource(file.path); getFrameAtTime(1_000_000) ?: frameAtTime } finally { release() }
    }
}.getOrNull()

@Composable
fun rememberThumbnail(path: String?, kind: String): ImageBitmap? {
    val bitmap by produceState<ImageBitmap?>(null, path, kind) {
        value = if (path == null) null else withContext(Dispatchers.IO) {
            val file = File(path)
            when (kind) {
                "pdf" -> pdfThumbnail(file)
                "video" -> videoThumbnail(file)
                else -> null
            }?.asImageBitmap()
        }
    }
    return bitmap
}

data class AttachmentProgress(val id: String, val ratio: Float?)

/**
 * Download / save / share flows for attachments, shared by the conversation
 * and files screens. Asks before big downloads on mobile data.
 */
class AttachmentActions(private val context: Context, private val mail: MailService, private val ui: UiState, private val launch: (suspend () -> Unit) -> Unit) {
    val progress = mutableStateOf<AttachmentProgress?>(null)

    /** True when the download may proceed (asks on mobile data for big files). */
    suspend fun allowDownload(a: Attachment): Boolean {
        if (a.isLocal()) return true
        val limitMb = mail.settings.value.cellularConfirmMb
        if (limitMb <= 0 || a.sizeBytes <= limitMb * 1024 * 1024 || !onCellular(context)) return true
        return withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                ui.showAlert(
                    "Données mobiles",
                    "« ${a.filename} » fait ${formatFileSize(a.sizeBytes)}. Le télécharger quand même ?",
                    listOf(
                        AlertButton("Annuler", cancel = true) { if (cont.isActive) cont.resume(false) },
                        AlertButton("Télécharger") { if (cont.isActive) cont.resume(true) },
                    ),
                )
            }
        }
    }

    suspend fun resolve(id: String): Attachment = withContext(Dispatchers.IO) { mail.resolveAttachment(id) }

    private suspend fun localFile(a: Attachment): File? {
        if (!allowDownload(a)) return null
        progress.value = AttachmentProgress(a.id, null)
        return try { resolve(a.id).localPath?.let(::File) } finally { progress.value = null }
    }

    fun save(a: Attachment) = launch {
        try {
            val file = localFile(a) ?: return@launch
            withContext(Dispatchers.IO) { saveToDownloads(file, a) }
            ui.toast("Fichier enregistré")
        } catch (e: Exception) {
            ui.showAlert("Téléchargement impossible", e.message ?: e.toString())
        }
    }

    fun share(a: Attachment) = launch {
        try {
            val file = localFile(a) ?: return@launch
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = effectiveMimeType(a.mimeType, a.filename)
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Partager").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            ui.showAlert("Partage impossible", e.message ?: e.toString())
        }
    }

    /** Types the app cannot render: hand them to an installed app. */
    fun openWith(a: Attachment, file: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, effectiveMimeType(a.mimeType, a.filename))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(Intent.createChooser(intent, "Ouvrir avec").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { ui.toast("Aucune application pour ouvrir ce fichier") }
    }

    private fun saveToDownloads(file: File, a: Attachment) {
        val mime = effectiveMimeType(a.mimeType, a.filename)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, a.filename)
                put(MediaStore.Downloads.MIME_TYPE, mime)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: error("Enregistrement refusé par le système.")
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            values.clear(); values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            @Suppress("DEPRECATION")
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).apply { mkdirs() }
            var target = File(dir, a.filename)
            var n = 1
            while (target.exists()) target = File(dir, "${a.filename.substringBeforeLast('.')} ($n).${a.filename.substringAfterLast('.', "bin")}").also { n++ }
            file.copyTo(target)
        }
    }
}

@Composable
fun rememberAttachmentActions(): AttachmentActions {
    val context = LocalContext.current
    val mail = LocalMail.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    return remember { AttachmentActions(context.applicationContext, mail, ui) { block -> scope.launch { block() } } }
}
