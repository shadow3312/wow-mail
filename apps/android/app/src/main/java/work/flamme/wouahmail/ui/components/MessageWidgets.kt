package work.flamme.wouahmail.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.outlined.Cake
import androidx.compose.material.icons.outlined.Call
import androidx.compose.material.icons.outlined.Contacts
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.MailOutline
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Phone
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Place
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import work.flamme.wouahmail.contacts.ContactDetails
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.AttachmentKind
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.LinkSegment
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.attachmentKind
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.core.joinNames
import work.flamme.wouahmail.core.linkify
import work.flamme.wouahmail.core.parseQuoteBlock
import work.flamme.wouahmail.core.quoteOnlyText
import work.flamme.wouahmail.core.splitEmphasis
import work.flamme.wouahmail.core.splitQuotedText
import work.flamme.wouahmail.core.tidyPlainText
import work.flamme.wouahmail.core.typeLabel
import work.flamme.wouahmail.data.Correspondence
import work.flamme.wouahmail.ui.AttachmentProgress
import work.flamme.wouahmail.ui.isLocal
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.rememberThumbnail
import work.flamme.wouahmail.ui.theme.AvatarTintsDark
import work.flamme.wouahmail.ui.theme.AvatarTintsLight
import work.flamme.wouahmail.ui.theme.FontSize
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

// ------------------------------------------------------------------ helpers

/**
 * HTML is rendered when it carries real layout (images, tables) or is the only
 * body; otherwise the plain-text part reads better in a chat bubble.
 */
fun shouldRenderHtml(m: Message): Boolean {
    val html = m.bodyHtmlSanitized ?: return false
    return Regex("<(img|table)\\b", RegexOption.IGNORE_CASE).containsMatchIn(html) || m.bodyText.isBlank()
}

/** First lines of a message's own text, for quote blocks and reply previews. */
fun messageSnippet(m: Message): String {
    val body = splitQuotedText(m.bodyText).body.replace(Regex("\\s+"), " ").trim()
    return body.ifEmpty { m.subject.ifEmpty { "Message sans texte" } }
}

fun formatClock(timestamp: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = timestamp }
    return "%02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

/** The message a bubble answers, shown as a quote block on top of it. */
data class QuotedParent(val id: String, val senderName: String, val snippet: String, val isOwn: Boolean)

// ----------------------------------------------------------------- rich text

/** Plain text with tappable links and *emphasis*. */
@Composable
fun RichText(text: String, color: Color, style: TextStyle = Type.body, maxLines: Int = Int.MAX_VALUE) {
    val context = LocalContext.current
    val link = colors.link
    val annotated = remember(text, link) {
        buildAnnotatedString {
            for (part in splitEmphasis(text)) {
                val start = if (part.bold) pushStyle(SpanStyle(fontWeight = FontWeight.Bold)) else -1
                for (segment in linkify(part.text)) {
                    when (segment) {
                        is LinkSegment.Text -> append(segment.text)
                        is LinkSegment.Url, is LinkSegment.Email -> {
                            val href = if (segment is LinkSegment.Url) segment.href else (segment as LinkSegment.Email).href
                            withLink(LinkAnnotation.Clickable(href, TextLinkStyles(SpanStyle(color = link, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline))) { openLink(context, href) }) {
                                append(segment.text)
                            }
                        }
                    }
                }
                if (start >= 0) pop()
            }
        }
    }
    Text(annotated, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

// ------------------------------------------------------------ quoted history

private const val NEST_DEPTH = 2
private const val MAX_CHAIN = 40

private fun quoteChain(text: String): List<String> {
    val chain = ArrayList<String>()
    var next: String? = text
    while (next != null && chain.size < MAX_CHAIN) {
        chain += next
        next = splitQuotedText(parseQuoteBlock(next).text).quoted
    }
    return chain
}

/**
 * Quoted history as cards: author and date, the quoted text, then deeper
 * quotes. Past two levels the chain is flattened (one card per message).
 */
@Composable
fun QuotedHistory(text: String, textColor: Color, depth: Int = 0, onClick: (() -> Unit)? = null, leaf: Boolean = false) {
    val block = remember(text) { parseQuoteBlock(text) }
    val inner = remember(block) { splitQuotedText(block.text) }
    val own = remember(inner) { tidyPlainText(inner.body).trim() }
    val flat = depth + 1 >= NEST_DEPTH
    val quoted = if (leaf) null else inner.quoted
    Row(
        Modifier.padding(top = Spacing.xs).fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(Radius.sm)).background(colors.quoteBackground)
            .let { if (onClick != null) it.clickable(onClick = onClick) else it },
    ) {
        Box(Modifier.width(3.dp).fillMaxHeight().background(if (depth % 2 == 0) colors.primary else colors.textMuted))
        Column(Modifier.weight(1f).padding(horizontal = Spacing.sm, vertical = Spacing.xs + 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (block.author != null || block.date != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Icon(Icons.AutoMirrored.Filled.Reply, null, tint = colors.textMuted, modifier = Modifier.size(14.dp))
                    block.author?.let { Text(it, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false)) }
                    block.date?.let { Text(it, style = Type.caption, color = colors.textMuted, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
            }
            if (own.isNotEmpty()) RichText(own, textColor, Type.body.copy(fontSize = 14.sp, lineHeight = 20.sp))
            if (quoted != null && !flat) QuotedHistory(quoted, textColor, depth + 1)
            if (quoted != null && flat) quoteChain(quoted).forEachIndexed { i, item -> QuotedHistory(item, textColor, NEST_DEPTH + i, leaf = true) }
            if (onClick != null) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text("Voir le message", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.link)
                    Icon(Icons.Filled.ArrowUpward, null, tint = colors.link, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

// --------------------------------------------------------------- attachments

private fun kindIcon(kind: AttachmentKind): ImageVector = when (kind) {
    AttachmentKind.IMAGE -> Icons.Filled.Image
    AttachmentKind.VIDEO -> Icons.Filled.Videocam
    AttachmentKind.AUDIO -> Icons.Filled.Audiotrack
    AttachmentKind.PDF -> Icons.Filled.PictureAsPdf
    AttachmentKind.DOCUMENT -> Icons.Outlined.Description
    AttachmentKind.ARCHIVE -> Icons.Filled.FolderZip
    AttachmentKind.FILE -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

fun attachmentIcon(a: Attachment) = kindIcon(attachmentKind(a.mimeType, a.filename))

@Composable
fun AttachmentList(
    attachments: List<Attachment>,
    onOpen: (Attachment) -> Unit,
    resolve: (suspend (String) -> Attachment)?,
    onSave: ((Attachment) -> Unit)?,
    progress: AttachmentProgress?,
    autoPreviewMaxBytes: Long,
) {
    Column(Modifier.widthIn(min = 220.dp), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        attachments.forEach { a -> AttachmentTile(a, onOpen, resolve, onSave, progress?.takeIf { it.id == a.id }, autoPreviewMaxBytes) }
    }
}

@Composable
private fun AttachmentTile(
    a: Attachment,
    onOpen: (Attachment) -> Unit,
    resolve: (suspend (String) -> Attachment)?,
    onSave: ((Attachment) -> Unit)?,
    progress: AttachmentProgress?,
    autoPreviewMaxBytes: Long,
) {
    val kind = attachmentKind(a.mimeType, a.filename)
    var fetched by remember(a.id) { mutableStateOf<String?>(null) }
    // Small images and PDFs are fetched for a thumbnail.
    LaunchedEffect(a.id, a.localPath) {
        if ((kind == AttachmentKind.IMAGE || kind == AttachmentKind.PDF) && !a.isLocal() && resolve != null && a.sizeBytes <= autoPreviewMaxBytes) {
            fetched = runCatching { resolve(a.id).localPath }.getOrNull()
        }
    }
    val localPath = a.localPath?.takeIf { a.isLocal() } ?: fetched
    val meta = "${typeLabel(a.mimeType, a.filename)} · ${formatFileSize(a.sizeBytes)}"
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(colors.quoteBackground).clickable { onOpen(a) }) {
        val preview = when (kind) {
            AttachmentKind.IMAGE -> rememberBitmap(localPath, 900)
            AttachmentKind.VIDEO -> rememberThumbnail(localPath, "video")
            AttachmentKind.PDF -> rememberThumbnail(localPath, "pdf")
            else -> null
        }
        if (preview != null) {
            Box(contentAlignment = Alignment.Center) {
                Image(preview, null, contentScale = ContentScale.Crop, alignment = if (kind == AttachmentKind.PDF) Alignment.TopCenter else Alignment.Center, modifier = Modifier.fillMaxWidth().height(150.dp))
                if (kind == AttachmentKind.VIDEO) {
                    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
                        Icon(Icons.Filled.PlayArrow, null, tint = Color.White)
                    }
                }
            }
        }
        Row(Modifier.padding(Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Box(Modifier.size(38.dp).clip(RoundedCornerShape(Radius.sm)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(kindIcon(kind), null, tint = if (kind == AttachmentKind.PDF) colors.danger else colors.primary, modifier = Modifier.size(22.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(a.filename, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(meta + if (a.isLocal()) " · Téléchargé" else "", style = Type.caption, color = colors.textMuted)
            }
            if (progress != null) {
                Column(Modifier.widthIn(min = 32.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = colors.primary, strokeWidth = 2.dp)
                    progress.ratio?.let { Text("${(it * 100).toInt()} %", style = Type.caption, color = colors.textMuted) }
                }
            } else if (onSave != null) {
                IconButton(onClick = { onSave(a) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Filled.FileDownload, "Télécharger ${a.filename}", tint = colors.primary)
                }
            }
        }
    }
}

// --------------------------------------------------------------- copy faces

private const val MAX_FACES = 4

@Composable
fun CopyAvatars(people: List<EmailAddress>, photoOf: (String) -> String?, onClick: (List<EmailAddress>) -> Unit, textColor: Color) {
    if (people.isEmpty()) return
    val shown = people.take(MAX_FACES)
    val extra = people.size - shown.size
    Column {
        Divider(Modifier.padding(top = 2.dp))
        Row(
            Modifier.fillMaxWidth().clickable { onClick(people) }.padding(top = Spacing.xs + 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Filled.Group, null, tint = colors.textMuted, modifier = Modifier.size(14.dp))
            Text("Cc", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textMuted)
            Row {
                shown.forEachIndexed { i, p ->
                    Box(
                        Modifier.offset(x = (-8 * i).dp).clip(CircleShape).border(1.5.dp, colors.surface, CircleShape).clickable { onClick(listOf(p)) },
                    ) { Avatar(p.name.ifEmpty { p.address }, 22.dp, photoOf(p.address)) }
                }
                if (extra > 0) {
                    Box(
                        Modifier.offset(x = (-8 * shown.size).dp).size(22.dp).clip(CircleShape).border(1.5.dp, colors.surface, CircleShape).background(colors.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) { Text("+$extra", fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer) }
                }
            }
            Text(
                joinNames(people), style = Type.caption, color = textColor, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.offset(x = (-8 * (shown.size - 1 + if (extra > 0) 1 else 0)).dp).weight(1f),
            )
        }
    }
}

// ------------------------------------------------------------------- bubble

@Composable
fun MessageBubble(
    message: Message,
    isOwn: Boolean,
    showSender: Boolean,
    quoted: QuotedParent? = null,
    parentInThread: Boolean = quoted != null,
    fromHistory: Boolean = false,
    onQuoteClick: (String) -> Unit = {},
    findQuoted: ((String) -> String?)? = null,
    attachments: List<Attachment> = emptyList(),
    onOpenAttachment: (Attachment) -> Unit = {},
    resolveAttachment: (suspend (String) -> Attachment)? = null,
    onSaveAttachment: ((Attachment) -> Unit)? = null,
    attachmentProgress: AttachmentProgress? = null,
    autoPreviewMaxBytes: Long = 3L * 1024 * 1024,
    blockRemoteImages: Boolean = false,
    onCopyClick: ((List<EmailAddress>) -> Unit)? = null,
    photoOf: (String) -> String? = { null },
    selected: Boolean = false,
    highlighted: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
) {
    var showHistory by remember { mutableStateOf(false) }
    val html = remember(message.id, message.bodyHtmlSanitized) { shouldRenderHtml(message) }
    val split = remember(message.bodyText) { splitQuotedText(message.bodyText) }
    val bodyText = remember(split) { tidyPlainText(split.body).trim() }
    // A reply that is only a quote: shown as a quote card, never as raw "> ".
    val quoteOnly = remember(html, message.bodyText) { if (html) null else quoteOnlyText(message.bodyText) }
    val historyText = quoteOnly ?: split.quoted
    val historyTarget = remember(historyText, findQuoted) { historyText?.let { findQuoted?.invoke(it) } }
    val openHistoryTarget = historyTarget?.let { { onQuoteClick(it) } }
    val historyOpen = quoteOnly != null || (showHistory && split.quoted != null)
    val textColor = if (isOwn) colors.bubbleOutgoingText else colors.bubbleIncomingText
    val screen = LocalConfiguration.current.screenWidthDp.dp
    val bubbleShape = if (isOwn) RoundedCornerShape(topStart = 16.dp, topEnd = 4.dp, bottomEnd = 16.dp, bottomStart = 16.dp)
    else RoundedCornerShape(topStart = 4.dp, topEnd = 16.dp, bottomEnd = 16.dp, bottomStart = 16.dp)

    Box(
        Modifier.fillMaxWidth()
            .background(if (selected || highlighted) colors.primaryContainer.copy(alpha = 0.67f) else Color.Transparent)
            .let { if (onClick != null || onLongClick != null) it.press(onClick ?: {}, onLongClick) else it }
            .padding(horizontal = if (html) Spacing.xs else Spacing.md, vertical = 2.dp),
        contentAlignment = if (isOwn) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        val inner = screen - (if (html) Spacing.xs else Spacing.md) * 2
        val width = when {
            html -> Modifier.fillMaxWidth()
            historyOpen -> Modifier.width(inner * 0.86f)
            else -> Modifier.widthIn(
                min = when { attachments.isNotEmpty() -> inner * 0.7f; quoted != null -> inner * 0.62f; else -> 0.dp },
                max = inner * 0.82f,
            )
        }
        Column(
            width.shadow(1.dp, bubbleShape).clip(bubbleShape).background(if (isOwn) colors.bubbleOutgoing else colors.bubbleIncoming)
                .padding(start = if (html) Spacing.xs else Spacing.sm + 2.dp, end = if (html) Spacing.xs else Spacing.sm + 2.dp, top = Spacing.xs + 2.dp, bottom = Spacing.xs),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            if (showSender && !isOwn) {
                Text(message.senderName.ifEmpty { message.senderAddress }, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
            }
            if (quoted != null) {
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(Radius.sm)).background(colors.quoteBackground).clickable { onQuoteClick(quoted.id) }) {
                    Box(Modifier.width(3.dp).fillMaxHeight().background(colors.primary))
                    Column(Modifier.padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
                        Text(if (quoted.isOwn) "Vous" else quoted.senderName, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
                        Text(quoted.snippet, style = Type.caption, color = colors.textSecondary, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            val sanitized = message.bodyHtmlSanitized
            if (html && sanitized != null) {
                HtmlMessageView(sanitized, allowHistory = !parentInThread, blockImages = blockRemoteImages)
            } else {
                if (quoteOnly != null) QuotedHistory(quoteOnly, textColor, onClick = openHistoryTarget)
                // A mail that only carries files has no text: no empty line above them.
                if (quoteOnly == null && bodyText.isNotEmpty()) RichText(bodyText, textColor)
                // The parent is already in the conversation: no need to unfold it again.
                if (split.quoted != null && !parentInThread) {
                    Text(
                        if (showHistory) "Masquer l’historique" else "••• Historique",
                        style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.link,
                        modifier = Modifier.clickable { showHistory = !showHistory },
                    )
                    if (showHistory) QuotedHistory(split.quoted!!, textColor, onClick = openHistoryTarget)
                }
            }
            if (attachments.isNotEmpty()) {
                AttachmentList(attachments, onOpenAttachment, resolveAttachment, onSaveAttachment, attachmentProgress, autoPreviewMaxBytes)
            }
            if (message.cc.isNotEmpty() && onCopyClick != null) CopyAvatars(message.cc, photoOf, onCopyClick, textColor)
            Row(Modifier.align(Alignment.End), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                val tiny = Modifier.size(12.dp)
                if (fromHistory) Icon(Icons.Filled.History, "Retrouvé dans l’historique", tint = colors.textMuted, modifier = tiny)
                if (message.isStarred) Icon(Icons.Filled.Star, null, tint = colors.textMuted, modifier = tiny)
                if (message.hasAttachments) Icon(Icons.Filled.AttachFile, null, tint = colors.textMuted, modifier = tiny)
                Text(formatClock(message.receivedAt), fontSize = FontSize.xs, lineHeight = 14.sp, color = colors.textMuted)
                if (isOwn && !fromHistory) {
                    Icon(if (message.syncState == SyncState.PENDING) Icons.Filled.Schedule else Icons.Filled.DoneAll, null, tint = colors.primary, modifier = Modifier.size(15.dp))
                }
            }
        }
    }
}

// ------------------------------------------------------------------ composer

const val UNDO_SEND_SECONDS = 5

/** Stop ring of a mail waiting out its undo delay. */
@Composable
fun SendCountdown(seconds: Int, secondsLeft: Int, onStop: () -> Unit, size: Dp = 48.dp) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(seconds * 1000, easing = LinearEasing)) }
    val ring = colors.primary
    Box(Modifier.size(size).clip(CircleShape).background(colors.primaryContainer).clickable(onClick = onStop), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val stroke = 3.dp.toPx()
            drawArc(ring, -90f, 360f * (1 - progress.value), false, topLeft = Offset(stroke / 2, stroke / 2), size = Size(this.size.width - stroke, this.size.height - stroke), style = Stroke(stroke, cap = StrokeCap.Round))
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(Icons.Filled.Stop, "Arrêter l’envoi ($secondsLeft s)", tint = ring, modifier = Modifier.size(size * 0.42f))
            Text("$secondsLeft", fontSize = 10.sp, lineHeight = 10.sp, fontWeight = FontWeight.Bold, color = ring, modifier = Modifier.offset(y = (-3).dp))
        }
    }
}

data class ReplyPreview(val senderName: String, val snippet: String)
data class ComposerFile(val filename: String, val sizeBytes: Long)

/** Messaging composer: rounded pill with an optional reply preview, round send button. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    sending: Boolean = false,
    replyTo: ReplyPreview? = null,
    onCancelReply: () -> Unit = {},
    attachments: List<ComposerFile> = emptyList(),
    onAttach: (() -> Unit)? = null,
    onRemoveAttachment: (Int) -> Unit = {},
    pendingSecondsLeft: Int? = null,
    onStopSend: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val canSend = (value.isNotBlank() || attachments.isNotEmpty()) && !sending
    Row(
        modifier.fillMaxWidth().padding(start = Spacing.sm, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.sm),
        verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(Spacing.xs + 2.dp),
    ) {
        Column(Modifier.weight(1f).shadow(1.dp, RoundedCornerShape(24.dp)).clip(RoundedCornerShape(24.dp)).background(colors.surface).padding(Spacing.xs)) {
            if (replyTo != null) {
                Row(Modifier.padding(2.dp).fillMaxWidth().height(IntrinsicSize.Min).clip(RoundedCornerShape(Radius.md)).background(colors.quoteBackground), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(4.dp).fillMaxHeight().background(colors.primary))
                    Column(Modifier.weight(1f).padding(horizontal = Spacing.sm, vertical = Spacing.xs)) {
                        Text(replyTo.senderName, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
                        Text(replyTo.snippet, style = Type.caption, color = colors.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    IconButton(onClick = onCancelReply) { Icon(Icons.Filled.Close, "Annuler la réponse", tint = colors.textSecondary, modifier = Modifier.size(18.dp)) }
                }
            }
            if (attachments.isNotEmpty()) {
                FlowRow(Modifier.padding(Spacing.xs), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    attachments.forEachIndexed { i, f ->
                        Row(
                            Modifier.clip(RoundedCornerShape(Radius.md)).background(colors.quoteBackground).padding(horizontal = Spacing.sm, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Filled.AttachFile, null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                            Text("${f.filename} · ${formatFileSize(f.sizeBytes)}", style = Type.caption, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                            Icon(Icons.Filled.Close, "Retirer ${f.filename}", tint = colors.textSecondary, modifier = Modifier.size(14.dp).clickable { onRemoveAttachment(i) })
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.Bottom) {
                Box(Modifier.weight(1f).heightIn(min = 40.dp).padding(horizontal = Spacing.md, vertical = Spacing.sm), contentAlignment = Alignment.CenterStart) {
                    if (value.isEmpty()) Text("Message", fontSize = 16.sp, color = colors.textMuted)
                    BasicTextField(
                        value, onValueChange,
                        textStyle = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, color = colors.text),
                        cursorBrush = SolidColor(colors.primary),
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (onAttach != null) IconButton(onClick = onAttach) { Icon(Icons.Filled.AttachFile, "Joindre un fichier", tint = colors.textSecondary, modifier = Modifier.size(22.dp)) }
            }
        }
        if (pendingSecondsLeft != null) {
            SendCountdown(UNDO_SEND_SECONDS, pendingSecondsLeft, onStopSend)
        } else {
            Box(
                Modifier.size(48.dp).clip(CircleShape).background(colors.fab.copy(alpha = if (canSend) 1f else 0.55f)).clickable(enabled = canSend, onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                if (sending) CircularProgressIndicator(Modifier.size(22.dp), color = colors.onFab, strokeWidth = 2.dp)
                else Icon(Icons.AutoMirrored.Filled.Send, "Envoyer", tint = colors.onFab, modifier = Modifier.size(22.dp))
            }
        }
    }
}

/** Undo-send state: the mail leaves after [UNDO_SEND_SECONDS], unless stopped. */
class UndoSend {
    var secondsLeft by mutableStateOf<Int?>(null)
        private set
    private var deliver: (() -> Unit)? = null
    private var restore: (() -> Unit)? = null
    private var token = 0

    fun schedule(deliver: () -> Unit, restore: () -> Unit) {
        flush()
        this.deliver = deliver
        this.restore = restore
        token++
        secondsLeft = UNDO_SEND_SECONDS
    }

    /** Called by the composable ticking the countdown. */
    suspend fun run() {
        val mine = token
        while (secondsLeft != null && mine == token) {
            delay(1000)
            if (mine != token) return
            val left = (secondsLeft ?: return) - 1
            if (left <= 0) { flush(); return }
            secondsLeft = left
        }
    }

    val tick get() = token

    /** Send now (leaving the screen). */
    fun flush() {
        val d = deliver
        deliver = null; restore = null; secondsLeft = null
        d?.invoke()
    }

    fun cancel() {
        val r = restore
        deliver = null; restore = null; secondsLeft = null; token++
        r?.invoke()
    }
}

// -------------------------------------------------------------------- sheets

/** Bottom sheet listing several people (those in copy); picking one opens their contact. */
@Composable
fun PeopleSheet(title: String, people: List<EmailAddress>, photoOf: (String) -> String?, onPick: (EmailAddress) -> Unit, onClose: () -> Unit) {
    Sheet(title = title, onClose = onClose) { dismiss ->
        Column(Modifier.clipScroll().verticalScroll(rememberScrollState())) {
            people.forEach { p ->
                Row(
                    Modifier.fillMaxWidth().clickable { dismiss { onPick(p) } }.padding(horizontal = Spacing.xl, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Avatar(p.name.ifEmpty { p.address }, 44.dp, photoOf(p.address))
                    Column(Modifier.weight(1f)) {
                        Text(p.name.ifEmpty { p.address }, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        if (p.name.isNotEmpty()) Text(p.address, style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

enum class AttachmentSource { GALLERY, CAMERA, DOCUMENT }

/** Which kind of item to attach: gallery, camera or document. */
@Composable
fun AttachmentPickerSheet(onPick: (AttachmentSource) -> Unit, onClose: () -> Unit) {
    val tints = if (colors.isDark) AvatarTintsDark else AvatarTintsLight
    val options = listOf(
        Triple(AttachmentSource.GALLERY, "Galerie", Icons.Outlined.PhotoLibrary) to tints[0],
        Triple(AttachmentSource.CAMERA, "Appareil photo", Icons.Outlined.PhotoCamera) to tints[2],
        Triple(AttachmentSource.DOCUMENT, "Document", Icons.AutoMirrored.Outlined.InsertDriveFile) to tints[1],
    )
    Sheet(title = "Joindre", subtitle = "Photos, vidéos ou fichiers", onClose = onClose) { dismiss ->
        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), horizontalArrangement = Arrangement.SpaceEvenly) {
            options.forEach { (o, tint) ->
                Column(Modifier.width(96.dp).clip(RoundedCornerShape(Radius.md)).clickable { dismiss { onPick(o.first) } }.padding(Spacing.xs), horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(tint.bg), contentAlignment = Alignment.Center) {
                        Icon(o.third, null, tint = tint.fg, modifier = Modifier.size(28.dp))
                    }
                    Spacer(Modifier.height(Spacing.sm))
                    Text(o.second, style = Type.caption, fontWeight = FontWeight.Medium, color = colors.text, textAlign = TextAlign.Center, maxLines = 2)
                }
            }
        }
    }
}

private val LONG_DATE = SimpleDateFormat("d MMMM yyyy", Locale.FRENCH)
private fun formatLongDate(timestamp: Long?) = if (timestamp == null) "Inconnue" else LONG_DATE.format(timestamp)

/** Contact card as a bottom sheet: actions, phone details, exchange stats. */
@Composable
fun ContactSheet(
    name: String,
    address: String,
    photoUri: String?,
    details: ContactDetails?,
    stats: Correspondence?,
    onCompose: () -> Unit,
    onCopyAddress: () -> Unit,
    onCall: (String) -> Unit,
    onClose: () -> Unit,
) {
    val phones = details?.phones.orEmpty()
    val organization = listOfNotNull(details?.jobTitle, details?.organization).joinToString(" · ")
    Sheet(onClose = onClose) { dismiss ->
        Column(Modifier.clipScroll().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Avatar(name, 84.dp, photoUri)
                Text(name, style = Type.title, color = colors.text, textAlign = TextAlign.Center)
                if (name != address) Text(address, style = Type.body, color = colors.textSecondary, textAlign = TextAlign.Center)
                if (organization.isNotEmpty()) Text(organization, style = Type.caption, color = colors.textMuted, textAlign = TextAlign.Center)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
                SheetAction(Icons.Outlined.Edit, "Écrire") { dismiss(onCompose) }
                SheetAction(Icons.Outlined.ContentCopy, "Copier", onCopyAddress)
                phones.firstOrNull()?.let { p -> SheetAction(Icons.Outlined.Call, "Appeler") { onCall(p) } }
            }
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(colors.surfaceAlt)) {
                DetailRow(Icons.Outlined.MailOutline, "E-mail", address)
                phones.forEach { p -> DetailRow(Icons.Outlined.Phone, "Téléphone", p) { onCall(p) } }
                details?.addresses?.forEach { DetailRow(Icons.Outlined.Place, "Adresse", it) }
                details?.birthday?.let { DetailRow(Icons.Outlined.Cake, "Anniversaire", it) }
                DetailRow(
                    if (details != null) Icons.Outlined.Contacts else Icons.Outlined.PersonOutline, "Contacts",
                    if (details != null) "Dans tes contacts" else "Inconnu de tes contacts",
                )
            }
            if (stats != null) {
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(colors.surfaceAlt)) {
                    DetailRow(Icons.Outlined.Forum, "Échanges", "${stats.received} reçu${if (stats.received > 1) "s" else ""} · ${stats.sent} envoyé${if (stats.sent > 1) "s" else ""}")
                    DetailRow(Icons.Outlined.History, "Premier échange", formatLongDate(stats.firstAt))
                    DetailRow(Icons.Outlined.Schedule, "Dernier échange", formatLongDate(stats.lastAt))
                }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, label: String, onClick: () -> Unit) {
    Column(Modifier.width(88.dp).clip(RoundedCornerShape(Radius.md)).clickable(onClick = onClick).padding(Spacing.xs), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(22.dp))
        }
        Text(label, style = Type.caption, fontWeight = FontWeight.Medium, color = colors.text)
    }
}

@Composable
private fun DetailRow(icon: ImageVector, label: String, value: String, onClick: (() -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Icon(icon, null, tint = colors.primary, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Text(label, style = Type.caption, color = colors.textMuted)
            Text(value, style = Type.bodyMedium, color = colors.text)
        }
    }
}
