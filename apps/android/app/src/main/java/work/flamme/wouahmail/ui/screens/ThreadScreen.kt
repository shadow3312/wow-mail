package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.WouahApp
import work.flamme.wouahmail.contacts.ContactDetails
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.ReplyMode
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.copyChanges
import work.flamme.wouahmail.core.findQuotedMessage
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.core.historyBubbles
import work.flamme.wouahmail.core.HistorySource
import work.flamme.wouahmail.core.hostOf
import work.flamme.wouahmail.core.isNoReplyAddress
import work.flamme.wouahmail.core.joinNames
import work.flamme.wouahmail.core.parseListUnsubscribe
import work.flamme.wouahmail.core.parseMessageIds
import work.flamme.wouahmail.data.Correspondence
import work.flamme.wouahmail.mail.PickedAttachment
import work.flamme.wouahmail.mail.SendInput
import work.flamme.wouahmail.mail.SendResult
import work.flamme.wouahmail.ui.AlertButton
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.MenuItem
import work.flamme.wouahmail.ui.PopupMenu
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AttachmentPickerSheet
import work.flamme.wouahmail.ui.components.AttachmentViewer
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.BarAction
import work.flamme.wouahmail.ui.components.ChatComposer
import work.flamme.wouahmail.ui.components.ComposerFile
import work.flamme.wouahmail.ui.components.ContactSheet
import work.flamme.wouahmail.ui.components.EmptyState
import work.flamme.wouahmail.ui.components.MessageBubble
import work.flamme.wouahmail.ui.components.PeopleSheet
import work.flamme.wouahmail.ui.components.QuotedParent
import work.flamme.wouahmail.ui.components.ReplyPreview
import work.flamme.wouahmail.ui.components.UndoSend
import work.flamme.wouahmail.ui.components.messageSnippet
import work.flamme.wouahmail.ui.components.rememberAttachmentPicker
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.rememberAttachmentActions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import java.util.Calendar
import kotlin.math.roundToInt

private data class ThreadData(
    val messages: List<Message> = emptyList(),
    val attachments: Map<String, List<Attachment>> = emptyMap(),
    val isSpam: Boolean = false,
    val selfAddress: String = "",
    val now: Long = 0,
    val loaded: Boolean = false,
)

private sealed class Row {
    abstract val key: String
    data class Msg(override val key: String, val message: Message, val showSender: Boolean, val fromHistory: Boolean) : Row()
    data class Day(override val key: String, val label: String) : Row()
    data class Copy(override val key: String, val text: String, val added: Boolean, val people: List<EmailAddress>) : Row()
}

private val MONTHS = listOf("janvier", "fevrier", "mars", "avril", "mai", "juin", "juillet", "aout", "septembre", "octobre", "novembre", "decembre")

private fun startOfDay(t: Long) = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun dayKey(t: Long) = Calendar.getInstance().apply { timeInMillis = t }.let { "${it.get(Calendar.YEAR)}-${it.get(Calendar.MONTH)}-${it.get(Calendar.DAY_OF_MONTH)}" }

/** « Aujourd'hui », « Hier », or « 12 mars 2026 » */
private fun dayLabel(t: Long, now: Long): String {
    val days = ((startOfDay(now) - startOfDay(t)) / 86_400_000.0).roundToInt()
    if (days <= 0) return "Aujourd'hui"
    if (days == 1) return "Hier"
    val c = Calendar.getInstance().apply { timeInMillis = t }
    return "${c.get(Calendar.DAY_OF_MONTH)} ${MONTHS[c.get(Calendar.MONTH)]} ${c.get(Calendar.YEAR)}"
}

/** Full text of a message (copy action). */
private fun fullText(m: Message) = m.bodyText.trim().ifEmpty { m.subject }

/** Swipe a bubble to the right to answer it. */
@Composable
private fun SwipeToReply(enabled: Boolean, onReply: () -> Unit, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val threshold = with(LocalDensity.current) { 64.dp.toPx() }
    Box(
        Modifier.pointerInput(Unit) {
            detectHorizontalDragGestures(
                onDragEnd = {
                    if (offset.value >= threshold) onReply()
                    scope.launch { offset.animateTo(0f) }
                },
                onDragCancel = { scope.launch { offset.animateTo(0f) } },
            ) { change, amount ->
                val next = (offset.value + amount).coerceIn(0f, threshold * 1.4f)
                if (next != offset.value) change.consume()
                scope.launch { offset.snapTo(next) }
            }
        },
    ) {
        Icon(
            Icons.AutoMirrored.Filled.Reply, null, tint = colors.primary,
            modifier = Modifier.align(Alignment.CenterStart).padding(start = Spacing.lg).alpha((offset.value / threshold).coerceIn(0f, 1f)),
        )
        Box(Modifier.offset { IntOffset(offset.value.roundToInt(), 0) }) { content() }
    }
}

@Composable
fun ThreadScreen(id: String, paramName: String, paramAddress: String) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by mail.settings.collectAsState()
    val listState = rememberLazyListState()
    val attachmentActions = rememberAttachmentActions()
    val undoSend = remember { UndoSend() }

    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var replyTo by remember { mutableStateOf<Message?>(null) }
    var selected by remember { mutableStateOf(setOf<String>()) }
    var highlighted by remember { mutableStateOf<String?>(null) }
    val menuOpen = remember { mutableStateOf(false) }
    var viewedIndex by remember { mutableStateOf<Int?>(null) }
    val picked = remember { mutableStateListOf<PickedAttachment>() }
    var attachOpen by remember { mutableStateOf(false) }
    var sheetPerson by remember { mutableStateOf<EmailAddress?>(null) }
    var correspondence by remember { mutableStateOf<Correspondence?>(null) }
    var details by remember { mutableStateOf<ContactDetails?>(null) }
    var copyPeople by remember { mutableStateOf<List<EmailAddress>?>(null) }
    // Set when leaving after « Marquer comme non lu »: the refresh that follows
    // must not mark the conversation read again.
    var keepUnread by remember { mutableStateOf(false) }

    val data by rememberQuery(ThreadData(), id) { m ->
        val messages = if (keepUnread) m.getThreadMessages(id) else m.openThread(id)
        ThreadData(
            messages = messages,
            attachments = m.getThreadAttachments(id),
            isSpam = m.isThreadSpam(id),
            selfAddress = messages.firstOrNull()?.let { m.getAccount(it.accountId)?.emailAddress } ?: "",
            now = System.currentTimeMillis(),
            loaded = true,
        )
    }
    LaunchedEffect(undoSend.tick) { undoSend.run() }
    // Leaving the screen sends a mail still waiting out its undo delay.
    DisposableEffect(Unit) { onDispose { undoSend.flush() } }

    val messages = data.messages
    val allAttachments = remember(messages, data.attachments) { messages.flatMap { data.attachments[it.id].orEmpty() } }
    val attachmentsSize = allAttachments.sumOf { it.sizeBytes }
    val self = data.selfAddress.lowercase()
    val isOwn = { m: Message -> m.senderAddress.lowercase() == self }

    // The other party: last sender who is not us (falls back to our recipient).
    val lastOther = messages.lastOrNull { !isOwn(it) }
    val correspondent = lastOther?.let { mail.displayName(it.senderAddress, it.senderName).ifEmpty { it.senderAddress } }
        ?: messages.firstOrNull()?.to?.firstOrNull()?.let { mail.displayName(it.address, it.name).ifEmpty { it.address } }
        ?: paramName
    val correspondentAddress = lastOther?.senderAddress ?: messages.firstOrNull()?.to?.firstOrNull()?.address ?: paramAddress
    val noReply = correspondentAddress.isNotEmpty() && isNoReplyAddress(correspondentAddress)
    val subject = messages.lastOrNull()?.subject?.trim().orEmpty()
    val defaultReplyTarget = lastOther ?: messages.lastOrNull()

    // Resolve In-Reply-To to the quoted parent inside this conversation.
    val parents = remember(messages, self) {
        val byId = HashMap<String, Message>()
        messages.forEach { m -> parseMessageIds(m.messageIdHeader).forEach { byId[it] = m } }
        val result = HashMap<String, Pair<QuotedParent, Boolean>>()
        messages.forEachIndexed { index, m ->
            val parent = parseMessageIds(m.inReplyTo).firstOrNull()?.let { byId[it] }
            if (parent != null && parent.id != m.id) {
                result[m.id] = QuotedParent(parent.id, parent.senderName.ifEmpty { parent.senderAddress }, messageSnippet(parent), isOwn(parent)) to
                    // Like a chat app, a reply to the message just above needs no quote.
                    (messages.getOrNull(index - 1)?.id == parent.id)
            }
        }
        result
    }

    // Quoted messages missing from the conversation become bubbles of their own.
    val history = remember(messages, self) {
        val result = historyBubbles(messages.map { HistorySource(it.id, it.bodyText, it.receivedAt, it.senderName, it.senderAddress) })
        val ownNames = messages.filter(isOwn).map { it.senderName.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val template = messages.lastOrNull()
        val rebuilt = if (template == null) emptyList() else result.bubbles.map { b ->
            template.copy(
                id = b.id, remoteUid = null, messageIdHeader = null, inReplyTo = null, referencesHeader = null,
                // Without an address, our own name tells our messages apart.
                senderAddress = b.senderAddress.ifEmpty { if (b.senderName.lowercase() in ownNames) self else b.senderName },
                senderName = b.senderName, to = emptyList(), cc = emptyList(), bodyText = b.text, bodyHtmlSanitized = null,
                receivedAt = b.receivedAt, isRead = true, isStarred = false, hasAttachments = false, syncState = SyncState.SYNCED,
                listUnsubscribe = null, listUnsubscribePost = null,
            )
        }
        Triple(rebuilt, result.covered, rebuilt.map { it.id }.toSet())
    }

    // Newest first for the reversed list, with a day chip above each day.
    val rows = remember(data, history) {
        val changes = copyChanges(messages, data.selfAddress)
        val out = ArrayList<Row>()
        var currentDay = ""
        var previousSender = ""
        for (m in (messages + history.first).sortedBy { it.receivedAt }) {
            val key = dayKey(m.receivedAt)
            if (key != currentDay) {
                currentDay = key
                previousSender = ""
                out += Row.Day("day-$key", dayLabel(m.receivedAt, data.now))
            }
            // « Marc a été ajouté en copie » when the Cc list changes along the thread.
            val change = changes[m.id]
            val by = if (m.senderAddress.lowercase() == self) "vous" else m.senderName.ifEmpty { m.senderAddress }
            if (change != null && change.added.isNotEmpty()) {
                out += Row.Copy("cc-add-${m.id}", "${joinNames(change.added)} ajouté${if (change.added.size > 1) "s" else ""} en copie par $by", true, change.added)
            }
            if (change != null && change.removed.isNotEmpty()) {
                out += Row.Copy("cc-del-${m.id}", "${joinNames(change.removed)} ${if (change.removed.size > 1) "ne sont" else "n’est"} plus en copie", false, change.removed)
            }
            val sender = m.senderAddress.lowercase()
            out += Row.Msg(m.id, m, sender != previousSender, m.id in history.third)
            previousSender = sender
        }
        out.reversed()
    }

    val jumpTo: (String) -> Unit = { messageId ->
        val index = rows.indexOfFirst { it is Row.Msg && it.message.id == messageId }
        if (index >= 0) scope.launch {
            listState.animateScrollToItem(index)
            highlighted = messageId
            delay(1500)
            highlighted = null
        }
    }
    val findQuoted: (String) -> String? = { quoted -> findQuotedMessage(quoted, messages, { it.id }, { it.bodyText })?.id }

    // ----------------------------------------------------------------- actions
    val goBack: () -> Unit = {
        undoSend.flush()
        nav.back()
    }
    val openPerson = { person: EmailAddress ->
        correspondence = null
        details = null
        sheetPerson = person
        scope.launch {
            correspondence = withContext(Dispatchers.IO) { mail.getCorrespondence(person.address) }
            details = withContext(Dispatchers.IO) { mail.contacts.details(person.address) }
        }
        Unit
    }
    // People in copy: one → their contact; several → pick in a sheet first.
    val onCopyClick = { people: List<EmailAddress> -> if (people.size == 1) openPerson(people[0]) else copyPeople = people }
    val openContactProfile = { if (correspondentAddress.isNotEmpty()) openPerson(EmailAddress(correspondent, correspondentAddress)) }
    val pick = rememberAttachmentPicker { files -> picked.addAll(files) }

    val deliver = { input: SendInput ->
        WouahApp.instance.scope.launch {
            sending = true
            try {
                when (val result = mail.send(input)) {
                    is SendResult.Sent -> Unit
                    is SendResult.Failed -> {
                        // Give the text back so nothing is lost.
                        draft = input.body
                        picked.clear(); picked.addAll(input.attachments)
                        ui.showAlert("Échec de l'envoi", result.error.ifEmpty { "Le message n'a pas pu être envoyé." })
                    }
                }
            } finally { sending = false }
        }
        Unit
    }
    // The message leaves after a short delay, during which the stop ring takes it back.
    val onSend = {
        val body = draft.trim()
        val target = replyTo ?: defaultReplyTarget
        if ((body.isNotEmpty() || picked.isNotEmpty()) && target != null) {
            val input = SendInput(target.accountId, to = "", subject = "", body = body, replyToMessageId = target.id, mode = ReplyMode.REPLY, attachments = picked.toList())
            val previousReply = replyTo
            draft = ""
            picked.clear()
            replyTo = null
            undoSend.schedule({ deliver(input) }) {
                draft = input.body
                picked.clear(); picked.addAll(input.attachments)
                replyTo = previousReply
            }
        }
    }

    val selectedMessages = messages.filter { it.id in selected }
    val clearSelection = { selected = emptySet() }
    val toggleSelected = { messageId: String -> selected = if (messageId in selected) selected - messageId else selected + messageId }
    val allStarred = selectedMessages.isNotEmpty() && selectedMessages.all { it.isStarred }
    val selectionActions = buildList {
        if (selectedMessages.size == 1) add(BarAction(Icons.AutoMirrored.Filled.Reply, "Repondre") { replyTo = selectedMessages[0]; clearSelection() })
        add(BarAction(if (allStarred) Icons.Filled.Star else Icons.Outlined.StarBorder, if (allStarred) "Retirer des favoris" else "Ajouter aux favoris") {
            scope.launch { selectedMessages.forEach { mail.toggleStar(it.id, !allStarred) }; clearSelection() }
        })
        add(BarAction(Icons.Outlined.ContentCopy, "Copier") {
            context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Wouah Mail", selectedMessages.joinToString("\n\n") { fullText(it) }))
            clearSelection()
        })
        if (selectedMessages.size == 1) add(BarAction(Icons.Outlined.Shortcut, "Transferer") { nav.push(Route.Compose(forwardOf = selectedMessages[0].id)); clearSelection() })
        add(BarAction(Icons.Outlined.DeleteOutline, "Supprimer") {
            ui.confirmDestructive("Supprimer ?", "Les emails selectionnes iront dans la corbeille.", "Supprimer") {
                scope.launch { selectedMessages.forEach { mail.deleteMessageById(it.id) }; clearSelection() }
            }
        })
    }

    val threadStarred = messages.any { it.isStarred }
    // Newsletter: the most recent List-Unsubscribe of the correspondent.
    val unsubscribe = remember(messages) {
        messages.asReversed().map { parseListUnsubscribe(it.listUnsubscribe) }.firstOrNull { it.url != null || it.mailto != null }
    }
    val onUnsubscribe = {
        val u = unsubscribe
        if (u != null) ui.showAlert(
            "Se désabonner ?",
            if (u.url != null) "La page de désabonnement de ${hostOf(u.url) ?: "l’expéditeur"} va s’ouvrir." else "Un email de désabonnement sera envoyé à l’expéditeur.",
            listOf(
                AlertButton("Annuler", cancel = true),
                AlertButton("Se désabonner", destructive = true) {
                    if (u.url != null) { openLink(context, u.url); return@AlertButton }
                    val target = defaultReplyTarget ?: return@AlertButton
                    val raw = (u.mailto ?: "").replace(Regex("^mailto:", RegexOption.IGNORE_CASE), "")
                    val address = Uri.decode(raw.substringBefore('?'))
                    val subjectParam = Uri.parse("mailto:?${raw.substringAfter('?', "")}").getQueryParameter("subject") ?: "unsubscribe"
                    scope.launch {
                        val result = mail.send(SendInput(target.accountId, to = address, subject = subjectParam, body = "unsubscribe"))
                        ui.toast(if (result is SendResult.Sent) "Demande de désabonnement envoyée" else "Échec de l’envoi")
                    }
                },
            ),
        )
    }
    val toggleSpam = {
        scope.launch {
            val wasSpam = data.isSpam
            mail.setThreadSpam(id, !wasSpam)
            ui.toast(if (wasSpam) "Remis dans la boîte de réception" else "Signalé comme spam")
        }
        Unit
    }
    val menuItems = buildList {
        if (unsubscribe != null) add(MenuItem("Se désabonner") { onUnsubscribe() })
        add(MenuItem(if (data.isSpam) "Ce n’est pas du spam" else "Signaler comme spam") { toggleSpam() })
        add(MenuItem("Marquer comme non lu") { scope.launch { keepUnread = true; mail.markThreadRead(id, false); goBack() } })
        add(MenuItem("Archiver") { mail.archiveThread(id); goBack() })
        add(MenuItem("Supprimer la conversation", destructive = true) { scope.launch { mail.deleteThread(id); goBack() } })
    }

    // ------------------------------------------------------------------ render
    androidx.activity.compose.BackHandler(enabled = selected.isNotEmpty()) { clearSelection() }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
        if (selected.isNotEmpty()) {
            AppBar(title = selected.size.toString(), onBack = clearSelection, actions = selectionActions)
        } else {
            Box {
                AppBar(
                    title = correspondent.ifEmpty { subject.ifEmpty { " " } },
                    subtitle = subject.ifEmpty { if (messages.isNotEmpty()) "Sans objet" else null },
                    onBack = goBack,
                    onTitleClick = openContactProfile,
                    leading = {
                        Box(Modifier.clip(RoundedCornerShape(50)).clickable(onClick = openContactProfile)) {
                            Avatar(correspondent.ifEmpty { subject.ifEmpty { "?" } }, 38.dp, mail.photoFor(correspondentAddress))
                        }
                    },
                    actions = listOf(
                        BarAction(if (threadStarred) Icons.Filled.Star else Icons.Outlined.StarBorder, if (threadStarred) "Retirer des favoris" else "Ajouter aux favoris") {
                            scope.launch { mail.setThreadStarred(id, !threadStarred) }
                        },
                        BarAction(Icons.Filled.MoreVert, "Plus d'options") { menuOpen.value = true },
                    ),
                )
                Box(Modifier.align(Alignment.TopEnd).padding(top = 48.dp)) { PopupMenu(menuOpen, menuItems) }
            }
        }
        Column(Modifier.weight(1f).fillMaxWidth().background(colors.chatBackground)) {
            if (data.isSpam) {
                Row(
                    Modifier.fillMaxWidth().background(colors.dangerContainer).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(Icons.Filled.Report, null, tint = colors.danger, modifier = Modifier.size(20.dp))
                    Text("Classé comme spam. Méfiez-vous des liens et des pièces jointes.", style = Type.caption, color = colors.text, modifier = Modifier.weight(1f))
                    Text("Pas un spam", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.link, modifier = Modifier.clickable { toggleSpam() })
                }
            }
            if (allAttachments.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().background(colors.surface).clickable { nav.push(Route.Files(id)) }.padding(horizontal = Spacing.lg, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    val n = allAttachments.size
                    val s = if (n > 1) "s" else ""
                    Icon(Icons.Filled.AttachFile, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text("$n pièce$s jointe$s · ${formatFileSize(attachmentsSize)}", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.text, modifier = Modifier.weight(1f))
                    Text("Voir tout", style = Type.caption, color = colors.link)
                    Icon(Icons.Filled.ChevronRight, null, tint = colors.link, modifier = Modifier.size(18.dp))
                }
                work.flamme.wouahmail.ui.components.Divider()
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(state = listState, reverseLayout = true, modifier = Modifier.clipScroll().fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = Spacing.sm)) {
                    items(rows, key = { it.key }) { row ->
                        when (row) {
                            is Row.Day -> Box(Modifier.fillMaxWidth().padding(vertical = Spacing.sm), contentAlignment = Alignment.Center) {
                                Text(row.label, style = Type.caption, color = colors.textSecondary, modifier = Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.surface).padding(horizontal = Spacing.md, vertical = 4.dp))
                            }
                            is Row.Copy -> Box(Modifier.fillMaxWidth().padding(vertical = Spacing.sm, horizontal = Spacing.xl), contentAlignment = Alignment.Center) {
                                Row(
                                    Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.surface).clickable { onCopyClick(row.people) }.padding(horizontal = Spacing.md, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Icon(if (row.added) Icons.Filled.PersonAddAlt else Icons.Filled.PersonRemove, null, tint = if (row.added) colors.primary else colors.textMuted, modifier = Modifier.size(14.dp))
                                    Text(row.text, style = Type.caption, color = colors.textSecondary, maxLines = 2, textAlign = TextAlign.Center)
                                }
                            }
                            is Row.Msg -> {
                                val m = row.message
                                val selecting = selected.isNotEmpty()
                                if (row.fromHistory) {
                                    MessageBubble(m, isOwn(m), row.showSender, fromHistory = true)
                                } else {
                                    SwipeToReply(enabled = !selecting, onReply = { replyTo = m }) {
                                        val parent = parents[m.id]
                                        MessageBubble(
                                            message = m, isOwn = isOwn(m), showSender = row.showSender,
                                            quoted = parent?.takeIf { !it.second }?.first,
                                            parentInThread = parent != null || m.id in history.second,
                                            onQuoteClick = jumpTo, findQuoted = findQuoted,
                                            attachments = data.attachments[m.id].orEmpty(),
                                            onOpenAttachment = { a -> viewedIndex = allAttachments.indexOfFirst { it.id == a.id }.takeIf { it >= 0 } },
                                            resolveAttachment = { attachmentActions.resolve(it) },
                                            onSaveAttachment = { attachmentActions.save(it) },
                                            attachmentProgress = attachmentActions.progress.value,
                                            autoPreviewMaxBytes = (settings.autoPreviewMaxMb * 1024 * 1024).toLong(),
                                            blockRemoteImages = settings.blockRemoteImages,
                                            onCopyClick = onCopyClick,
                                            photoOf = { mail.photoFor(it) },
                                            selected = m.id in selected,
                                            highlighted = highlighted == m.id,
                                            onClick = if (selecting) ({ toggleSelected(m.id) }) else null,
                                            onLongClick = { toggleSelected(m.id) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                if (rows.isEmpty() && data.loaded) {
                    EmptyState(Icons.Outlined.Forum, "Conversation vide", "Aucun message dans ce fil.", Modifier.align(Alignment.Center))
                }
            }
            val bottom = Modifier.windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            if (noReply) {
                work.flamme.wouahmail.ui.components.Divider()
                Row(
                    Modifier.fillMaxWidth().background(colors.surface).then(bottom).padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally),
                ) {
                    Icon(Icons.Outlined.Block, null, tint = colors.textMuted, modifier = Modifier.size(18.dp))
                    Text("Cette adresse ne recoit pas de reponses.", style = Type.caption, color = colors.textMuted)
                }
            } else {
                ChatComposer(
                    value = draft, onValueChange = { draft = it }, onSend = onSend, sending = sending,
                    replyTo = replyTo?.let { ReplyPreview(if (isOwn(it)) "Vous" else it.senderName.ifEmpty { it.senderAddress }, messageSnippet(it)) },
                    onCancelReply = { replyTo = null },
                    attachments = picked.map { ComposerFile(it.filename, it.sizeBytes) },
                    onAttach = { attachOpen = true },
                    onRemoveAttachment = { picked.removeAt(it) },
                    pendingSecondsLeft = undoSend.secondsLeft,
                    onStopSend = { undoSend.cancel() },
                    modifier = bottom,
                )
            }
        }
    }

    viewedIndex?.let { index -> AttachmentViewer(allAttachments, index, attachmentActions) { viewedIndex = null } }
    if (attachOpen) AttachmentPickerSheet(onPick = { pick(it) }, onClose = { attachOpen = false })
    copyPeople?.let { people ->
        PeopleSheet("En copie", people, { mail.photoFor(it) }, onPick = { copyPeople = null; openPerson(it) }, onClose = { copyPeople = null })
    }
    sheetPerson?.let { person ->
        ContactSheet(
            name = mail.displayName(person.address, person.name).ifEmpty { person.address },
            address = person.address,
            photoUri = mail.photoFor(person.address),
            details = details,
            stats = correspondence,
            onCompose = { nav.push(Route.Compose(to = person.address)) },
            onCopyAddress = {
                context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Adresse", person.address))
                ui.toast("Adresse copiée")
            },
            onCall = { phone -> runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:" + phone.replace(Regex("[^\\d+]"), ""))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } },
            onClose = { sheetPerson = null },
        )
    }
}
