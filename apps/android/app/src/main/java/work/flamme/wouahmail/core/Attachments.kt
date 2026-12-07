package work.flamme.wouahmail.core

import kotlin.math.roundToLong

enum class AttachmentKind { IMAGE, VIDEO, AUDIO, PDF, DOCUMENT, ARCHIVE, FILE }

private val EXTENSION_MIME = mapOf(
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
    "webp" to "image/webp", "heic" to "image/heic", "mp4" to "video/mp4", "mov" to "video/quicktime",
    "m4v" to "video/x-m4v", "webm" to "video/webm", "mp3" to "audio/mpeg", "m4a" to "audio/mp4",
    "wav" to "audio/wav", "pdf" to "application/pdf",
)

private fun extensionOf(filename: String) = filename.substringAfterLast('.', "").lowercase()

fun effectiveMimeType(mimeType: String, filename: String): String {
    val declared = mimeType.trim().lowercase()
    if (declared.isNotEmpty() && declared != "application/octet-stream") return declared
    return EXTENSION_MIME[extensionOf(filename)] ?: declared.ifEmpty { "application/octet-stream" }
}

fun attachmentKind(mimeType: String, filename: String): AttachmentKind {
    val mime = effectiveMimeType(mimeType, filename)
    return when {
        mime.startsWith("image/") -> AttachmentKind.IMAGE
        mime.startsWith("video/") -> AttachmentKind.VIDEO
        mime.startsWith("audio/") -> AttachmentKind.AUDIO
        mime == "application/pdf" -> AttachmentKind.PDF
        Regex("zip|rar|7z|tar|gzip").containsMatchIn(mime) -> AttachmentKind.ARCHIVE
        Regex("word|excel|sheet|powerpoint|presentation|opendocument|rtf|^text/").containsMatchIn(mime) -> AttachmentKind.DOCUMENT
        else -> AttachmentKind.FILE
    }
}

fun isPreviewable(kind: AttachmentKind) = kind == AttachmentKind.IMAGE || kind == AttachmentKind.VIDEO || kind == AttachmentKind.PDF

/** "850 o", "12,4 Ko", "3,2 Mo". */
fun formatFileSize(bytes: Long): String {
    if (bytes <= 0) return "0 o"
    val units = listOf("o", "Ko", "Mo", "Go")
    var value = bytes.toDouble()
    var unit = 0
    while (value >= 1024 && unit < units.lastIndex) { value /= 1024; unit++ }
    if (unit == 0) return "${value.roundToLong()} o"
    val text = if (value >= 100) value.roundToLong().toString() else {
        val r = (value * 10).roundToLong() / 10.0
        if (r == r.toLong().toDouble()) r.toLong().toString() else r.toString()
    }
    return "${text.replace('.', ',')} ${units[unit]}"
}

fun typeLabel(mimeType: String, filename: String): String {
    val ext = extensionOf(filename)
    if (ext.isNotEmpty() && ext.length <= 5) return if (ext == "jpg") "JPEG" else ext.uppercase()
    val subtype = effectiveMimeType(mimeType, filename).substringAfter('/', "")
    return subtype.split(Regex("[+.;-]")).first().ifEmpty { "Fichier" }.uppercase()
}
