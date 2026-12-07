package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.Shortcut
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.WouahApp
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.AttachmentKind
import work.flamme.wouahmail.core.ContactSuggestion
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.attachmentKind
import work.flamme.wouahmail.core.composeForwardBody
import work.flamme.wouahmail.core.filterContacts
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.core.formatForwardDate
import work.flamme.wouahmail.core.forwardSubject
import work.flamme.wouahmail.core.parseAddressList
import work.flamme.wouahmail.core.splitQuotedText
import work.flamme.wouahmail.core.typeLabel
import work.flamme.wouahmail.mail.PickedAttachment
import work.flamme.wouahmail.mail.SendInput
import work.flamme.wouahmail.mail.SendResult
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AppButton
import work.flamme.wouahmail.ui.components.AttachmentPickerSheet
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.BarAction
import work.flamme.wouahmail.ui.components.ButtonKind
import work.flamme.wouahmail.ui.components.Divider
import work.flamme.wouahmail.ui.components.SendCountdown
import work.flamme.wouahmail.ui.components.UNDO_SEND_SECONDS
import work.flamme.wouahmail.ui.components.UndoSend
import work.flamme.wouahmail.ui.components.rememberAttachmentPicker
import work.flamme.wouahmail.ui.components.rememberBitmap
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.rememberThumbnail
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

private const val AUTOSAVE_DELAY_MS = 1500L
private val EMAIL = Regex("""^[^\s@<>(),;]+@[^\s@<>(),;]+\.[^\s@<>(),;]{2,}$""")

private data class ComposeData(
    val accounts: List<work.flamme.wouahmail.core.Account> = emptyList(),
    val drafts: List<work.flamme.wouahmail.core.Draft> = emptyList(),
    val contacts: List<ContactSuggestion> = emptyList(),
)

@Composable
fun ComposeScreen(route: Route.Compose) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var toList by remember { mutableStateOf(parseAddressList(route.to)) }
    var ccList by remember { mutableStateOf(emptyList<EmailAddress>()) }
    var ccOpen by remember { mutableStateOf(false) }
    var picking by remember { mutableStateOf<String?>(null) }
    var subject by remember { mutableStateOf(route.subject) }
    var body by remember { mutableStateOf(route.body) }
    var sending by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val picked = remember { mutableStateListOf<PickedAttachment>() }
    var draftId by remember { mutableStateOf(route.draftId) }
    var dismissedResume by remember { mutableStateOf(false) }
    var attachOpen by remember { mutableStateOf(false) }
    val undoSend = remember { UndoSend() }
    val prefilled = route.to.isNotEmpty() || route.subject.isNotEmpty() || route.body.isNotEmpty() || route.forwardOf != null

    val data by rememberQuery(ComposeData()) { m ->
        ComposeData(
            accounts = m.listAccounts(),
            // Leftover empty drafts are noise: never offered.
            drafts = m.listDrafts().filter { it.to.isNotEmpty() || it.subject.isNotBlank() || it.body.isNotBlank() },
            contacts = m.listContacts(),
        )
    }
    // Forwarding: the original is shown as a card and appended when sending.
    val forwarded by rememberQuery<Pair<Message, List<Attachment>>?>(null, route.forwardOf) { m -> route.forwardOf?.let { m.getMessageWithAttachments(it) } }
    var droppedForward by remember { mutableStateOf(setOf<String>()) }
    val forwardFiles = forwarded?.second.orEmpty().filter { it.id !in droppedForward }
    var subjectFromForward by remember { mutableStateOf(false) }
    LaunchedEffect(forwarded) {
        val f = forwarded
        if (f != null && !subjectFromForward) {
            subjectFromForward = true
            if (subject.isEmpty()) subject = forwardSubject(f.first.subject)
        }
    }
    // Opened from a saved draft.
    LaunchedEffect(route.draftId) {
        route.draftId?.let { id -> withContext(Dispatchers.IO) { mail.getDraft(id) }?.let { d -> toList = d.to; ccList = d.cc; ccOpen = d.cc.isNotEmpty(); subject = d.subject; body = d.body } }
    }

    val to = toList.joinToString(", ") { it.address }
    val cc = ccList.joinToString(", ") { it.address }
    // Nothing typed, chosen or attached yet: it is not a draft.
    val hasContent = toList.isNotEmpty() || ccList.isNotEmpty() || subject.isNotBlank() || body.isNotBlank() || picked.isNotEmpty() || route.forwardOf != null
    val account = data.accounts.firstOrNull { it.id == mail.settings.value.activeAccountId } ?: data.accounts.firstOrNull()
    val resumable = if (!prefilled && !dismissedResume && draftId == null && !hasContent) data.drafts.firstOrNull() else null

    // Autosave a moment after the user stops typing; emptying every field removes the draft.
    LaunchedEffect(account, to, cc, subject, body, hasContent, undoSend.secondsLeft) {
        if (account == null || undoSend.secondsLeft != null) return@LaunchedEffect
        delay(AUTOSAVE_DELAY_MS)
        withContext(Dispatchers.IO) {
            if (!hasContent) {
                draftId?.let { mail.discardDraft(it) }
                draftId = null
            } else {
                draftId = mail.saveDraft(draftId, account.id, to, cc, subject, body)
            }
        }
    }
    LaunchedEffect(undoSend.tick) { undoSend.run() }
    DisposableEffect(Unit) { onDispose { undoSend.flush() } }

    val deliver: () -> Unit = {
        val a = account
        if (a != null) WouahApp.instance.scope.launch {
            sending = true
            error = null
            try {
                // The original's files travel with the forward (downloaded if needed).
                val forwardedFiles = withContext(Dispatchers.IO) {
                    forwardFiles.map { f ->
                        val resolved = mail.resolveAttachment(f.id)
                        PickedAttachment(resolved.localPath!!, f.filename, f.mimeType, f.sizeBytes)
                    }
                }
                val result = mail.send(
                    SendInput(
                        a.id, to = to, cc = cc, subject = subject,
                        body = forwarded?.let { composeForwardBody(body, it.first) } ?: body,
                        attachments = picked.toList() + forwardedFiles,
                    ),
                )
                when (result) {
                    is SendResult.Sent -> {
                        draftId?.let { withContext(Dispatchers.IO) { mail.discardDraft(it) } }
                        if (nav.current is Route.Compose) nav.back()
                    }
                    is SendResult.Failed -> error = result.error.ifEmpty { "L'envoi a échoué." }
                }
            } catch (e: Exception) {
                error = e.message ?: e.toString()
            } finally {
                sending = false
            }
        }
    }
    val canSend = toList.isNotEmpty() && account != null && !sending && undoSend.secondsLeft == null
    val onSend = {
        if (account == null) error = "Aucun compte configuré."
        else if (canSend) undoSend.schedule(deliver) {}
    }
    val pick = rememberAttachmentPicker { files -> picked.addAll(files) }
    val totalSize = picked.sumOf { it.sizeBytes }

    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))) {
        AppBar(
            title = "Nouveau message",
            subtitle = if (hasContent && draftId != null) "Brouillon enregistré" else null,
            onBack = { undoSend.flush(); nav.back() },
            actions = if (hasContent && picking == null) listOf(
                BarAction(Icons.Outlined.DeleteOutline, "Supprimer le brouillon") {
                    scope.launch { draftId?.let { withContext(Dispatchers.IO) { mail.discardDraft(it) } }; nav.back() }
                },
            ) else emptyList(),
        )
        Column(Modifier.weight(1f).clipScroll().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
            if (resumable != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = Spacing.sm).clip(RoundedCornerShape(Radius.md)).background(colors.primaryContainer).padding(start = Spacing.md, end = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Icon(Icons.Outlined.EditNote, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Text("Brouillon : ${resumable.subject.ifEmpty { "Sans objet" }}", style = Type.caption, color = colors.text, maxLines = 2, modifier = Modifier.weight(1f))
                    AppButton("Reprendre", kind = ButtonKind.GHOST) {
                        draftId = resumable.id; toList = resumable.to; ccList = resumable.cc; ccOpen = resumable.cc.isNotEmpty(); subject = resumable.subject; body = resumable.body
                    }
                    Icon(Icons.Filled.Close, "Ignorer", tint = colors.textSecondary, modifier = Modifier.size(18.dp).clickable { dismissedResume = true })
                }
            }
            if (picking == null) {
                Row(Modifier.fillMaxWidth().padding(vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically) {
                    Text("De", style = Type.body, color = colors.textSecondary, modifier = Modifier.width(36.dp))
                    Text(account?.emailAddress ?: "Aucun compte configuré", style = Type.body, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Divider()
            }
            if (picking != "cc") {
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.weight(1f)) {
                        RecipientField("À", toList, { toList = it }, data.contacts, { mail.photoFor(it) }, { open -> picking = if (open) "to" else null }, autoFocus = !prefilled && toList.isEmpty() && route.draftId == null)
                    }
                    if (picking == null && !ccOpen && ccList.isEmpty()) {
                        Text("Cc", style = Type.bodySemibold, color = colors.primary, modifier = Modifier.padding(top = Spacing.md).clickable { ccOpen = true }.padding(Spacing.xs))
                    }
                }
            }
            if ((ccOpen || ccList.isNotEmpty()) && picking != "to") {
                RecipientField("Cc", ccList, { ccList = it }, data.contacts, { mail.photoFor(it) }, { open -> picking = if (open) "cc" else null })
            }
            // While choosing people, the suggestions take the screen (messaging-app style).
            if (picking == null) {
                Box(Modifier.fillMaxWidth().padding(vertical = Spacing.md)) {
                    if (subject.isEmpty()) Text("Objet", style = Type.body, color = colors.textMuted)
                    BasicTextField(subject, { subject = it }, Modifier.fillMaxWidth(), textStyle = Type.body.copy(color = colors.text), cursorBrush = SolidColor(colors.primary), singleLine = true)
                }
                Divider()
                Box(Modifier.fillMaxWidth().heightIn(min = 160.dp).padding(vertical = Spacing.md)) {
                    if (body.isEmpty()) Text("Rédigez votre message", style = Type.body, color = colors.textMuted)
                    BasicTextField(body, { body = it }, Modifier.fillMaxWidth(), textStyle = Type.body.copy(color = colors.text, fontSize = 16.sp, lineHeight = 23.sp), cursorBrush = SolidColor(colors.primary))
                }
                forwarded?.let { f -> ForwardedCard(f.first, forwardFiles, { droppedForward = droppedForward + it }, mail.photoFor(f.first.senderAddress)) }
                if (picked.isNotEmpty()) {
                    Column(Modifier.padding(top = Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        val s = if (picked.size > 1) "s" else ""
                        Text("${picked.size} pièce$s jointe$s" + if (totalSize > 0) " · ${formatFileSize(totalSize)}" else "", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)
                        picked.forEachIndexed { i, file ->
                            ComposeAttachmentCard(file, onRename = { name -> picked[i] = file.copy(filename = name) }, onRemove = { picked.removeAt(i) })
                        }
                    }
                }
                error?.let { Text(it, style = Type.caption, color = colors.danger) }
                if (data.accounts.isEmpty()) AppButton("Ajouter un compte", kind = ButtonKind.SECONDARY) { nav.push(Route.Login) }
                Spacer(Modifier.heightIn(min = Spacing.lg))
            }
        }
        if (picking == null) {
            Divider()
            Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.surfaceAlt).clickable { attachOpen = true }.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Filled.AttachFile, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                    Text("Joindre", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
                }
                Spacer(Modifier.weight(1f))
                val left = undoSend.secondsLeft
                if (left != null) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        Text("Envoi dans $left s", style = Type.caption, color = colors.textSecondary)
                        SendCountdown(UNDO_SEND_SECONDS, left, { undoSend.cancel() }, 44.dp)
                    }
                } else {
                    Row(
                        Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.primary.copy(alpha = if (canSend) 1f else 0.45f)).clickable(enabled = canSend) { onSend() }
                            .padding(horizontal = Spacing.lg, vertical = Spacing.sm + 2.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        Text(if (sending) "Envoi…" else "Envoyer", style = Type.bodySemibold, color = colors.onPrimary)
                        Icon(Icons.AutoMirrored.Filled.Send, null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
    if (attachOpen) AttachmentPickerSheet(onPick = { pick(it) }, onClose = { attachOpen = false })
}

/**
 * « À » field like a messaging app: chosen people as chips with their avatar,
 * and while the field is active, the people you already wrote to, filtered as
 * you type. A typed address is accepted with space, comma or Entrée.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RecipientField(
    label: String,
    recipients: List<EmailAddress>,
    onChange: (List<EmailAddress>) -> Unit,
    contacts: List<ContactSuggestion>,
    photoOf: (String) -> String?,
    onPickingChange: (Boolean) -> Unit,
    autoFocus: Boolean = false,
) {
    var query by remember { mutableStateOf("") }
    var focused by remember { mutableStateOf(false) }
    // Each pick rebuilds the input: the keyboard's half-typed word (« clai ») is tied to
    // the old connection and would come back into the emptied field, hiding the person
    // just chosen from the list. A fresh input drops it; focus is given back at once.
    var inputEpoch by remember { mutableIntStateOf(0) }
    var rebuilding by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val suggestions = remember(contacts, query, recipients) { filterContacts(contacts, query, recipients.map { it.address }).take(50) }
    val add = { r: EmailAddress ->
        if (recipients.none { it.address.equals(r.address, ignoreCase = true) }) onChange(recipients + r)
        query = ""
        if (focused) { rebuilding = true; inputEpoch++ }
    }
    val commitTyped = {
        val typed = query.trim()
        if (EMAIL.matches(typed)) add(EmailAddress("", typed))
        else if (typed.isNotEmpty()) suggestions.firstOrNull()?.let { add(EmailAddress(it.name, it.address)) }
    }
    LaunchedEffect(autoFocus) { if (autoFocus) runCatching { focus.requestFocus() } }
    LaunchedEffect(inputEpoch) {
        if (inputEpoch > 0) { runCatching { focus.requestFocus() }; rebuilding = false }
    }
    val showTypedRow = EMAIL.matches(query.trim()) && suggestions.none { it.address.equals(query.trim(), ignoreCase = true) }

    Column {
        Row(Modifier.fillMaxWidth().clickable { runCatching { focus.requestFocus() } }.padding(vertical = Spacing.sm), verticalAlignment = Alignment.Top) {
            Text(label, style = Type.body, color = colors.textSecondary, modifier = Modifier.width(36.dp).padding(top = 6.dp))
            FlowRow(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(Spacing.xs), verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                recipients.forEach { r ->
                    Row(
                        Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.primaryContainer).padding(start = 3.dp, end = Spacing.sm, top = 3.dp, bottom = 3.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Avatar(r.name.ifEmpty { r.address }, 22.dp, photoOf(r.address))
                        Text(r.name.ifEmpty { r.address }, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 200.dp))
                        Icon(Icons.Filled.Close, "Retirer ${r.name.ifEmpty { r.address }}", tint = colors.textSecondary, modifier = Modifier.size(14.dp).clickable { onChange(recipients.filter { it.address != r.address }) })
                    }
                }
                Box(Modifier.widthIn(min = 120.dp).padding(vertical = 6.dp)) {
                    if (query.isEmpty() && recipients.isEmpty()) Text("Nom ou adresse email", style = Type.body, color = colors.textMuted)
                    key(inputEpoch) { BasicTextField(
                        query,
                        { text ->
                            // A typed address becomes a chip on separator; otherwise keep typing.
                            val m = Regex("^(.*?)[\\s,;]+$").find(text)
                            if (m != null && EMAIL.matches(m.groupValues[1].trim())) add(EmailAddress("", m.groupValues[1].trim())) else query = text
                        },
                        Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { state ->
                            // The old input leaving during a rebuild is not the user leaving the field.
                            if (rebuilding && !state.isFocused) return@onFocusChanged
                            if (state.isFocused != focused) {
                                if (!state.isFocused) commitTyped()
                                focused = state.isFocused
                                onPickingChange(state.isFocused)
                            }
                        },
                        textStyle = Type.body.copy(color = colors.text),
                        cursorBrush = SolidColor(colors.primary),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false, imeAction = ImeAction.Next),
                        keyboardActions = KeyboardActions(onNext = { commitTyped() }),
                    ) }
                }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 0.dp).heightIn(min = 1.dp).background(if (focused) colors.primary else colors.border).padding(top = if (focused) 1.dp else 0.dp))
        if (focused) {
            Column(Modifier.padding(top = Spacing.sm)) {
                if (recipients.isNotEmpty()) {
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = Spacing.xs).clip(RoundedCornerShape(Radius.pill)).background(colors.primary).clickable { focusManager.clearFocus() }.padding(vertical = Spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("Continuer", style = Type.bodySemibold, color = colors.onPrimary)
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                    }
                }
                if (showTypedRow) SuggestionRow(query.trim(), "Utiliser cette adresse", null) { add(EmailAddress("", query.trim())) }
                if (suggestions.isNotEmpty()) {
                    Text(if (query.isNotBlank()) "Contacts" else "Contacts récents", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textSecondary, modifier = Modifier.padding(vertical = Spacing.sm))
                }
                suggestions.forEach { s ->
                    SuggestionRow(
                        s.name.ifEmpty { s.address },
                        if (s.name.isNotEmpty()) s.address else if (s.count > 0) "${s.count} échange${if (s.count > 1) "s" else ""}" else "",
                        photoOf(s.address),
                    ) { add(EmailAddress(s.name, s.address)) }
                }
                if (!showTypedRow && query.isNotBlank() && suggestions.isEmpty()) {
                    Text("Aucun contact. Tapez une adresse complète.", style = Type.body, color = colors.textSecondary, modifier = Modifier.padding(vertical = Spacing.lg))
                }
            }
        }
    }
}

@Composable
private fun SuggestionRow(title: String, subtitle: String, photo: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).clickable(onClick = onClick).padding(vertical = Spacing.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
        Avatar(title, 44.dp, photo)
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle.isNotEmpty()) Text(subtitle, style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The forwarded message under the editable text: not editable, sent as is. */
@Composable
private fun ForwardedCard(message: Message, attachments: List<Attachment>, onRemoveAttachment: (String) -> Unit, photoUri: String?) {
    val name = message.senderName.ifEmpty { message.senderAddress }
    val preview = remember(message.bodyText) { splitQuotedText(message.bodyText).body.trim() }
    Column(
        Modifier.fillMaxWidth().padding(top = Spacing.sm).clip(RoundedCornerShape(Radius.md)).border(1.dp, colors.border, RoundedCornerShape(Radius.md)).background(colors.surfaceAlt).padding(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Outlined.Shortcut, null, tint = colors.primary, modifier = Modifier.size(16.dp))
            Text("Message transféré", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            Avatar(name, 36.dp, photoUri)
            Column(Modifier.weight(1f)) {
                Text(name, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(formatForwardDate(message.receivedAt), style = Type.caption, color = colors.textMuted, maxLines = 1)
            }
        }
        Text(message.subject.ifEmpty { "Sans objet" }, style = Type.bodySemibold, color = colors.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (preview.isNotEmpty()) Text(preview, style = Type.body, color = colors.textSecondary, maxLines = 6, overflow = TextOverflow.Ellipsis)
        attachments.forEach { a ->
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.sm)).background(colors.background).padding(horizontal = Spacing.sm, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Filled.AttachFile, null, tint = colors.textSecondary, modifier = Modifier.size(14.dp))
                Text("${a.filename} · ${formatFileSize(a.sizeBytes)}", style = Type.caption, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Icon(Icons.Filled.Close, "Ne pas transférer ${a.filename}", tint = colors.textSecondary, modifier = Modifier.size(14.dp).clickable { onRemoveAttachment(a.id) })
            }
        }
    }
}

/**
 * A file about to be sent: preview (photo, first frame of a video, or type
 * icon), name that can be edited (the extension is kept), type and size.
 */
@Composable
private fun ComposeAttachmentCard(file: PickedAttachment, onRename: (String) -> Unit, onRemove: () -> Unit) {
    val kind = attachmentKind(file.mimeType, file.filename)
    val dot = file.filename.lastIndexOf('.')
    val base = if (dot > 0) file.filename.substring(0, dot) else file.filename
    val extension = if (dot > 0) file.filename.substring(dot) else ""
    var editing by remember { mutableStateOf(false) }
    var draft by remember { mutableStateOf(base) }
    val commit = {
        val cleaned = draft.replace(Regex("[\\\\/:*?\"<>|]+"), " ").replace(Regex("\\s+"), " ").trim()
        if (cleaned.isNotEmpty()) onRename(cleaned + extension) else draft = base
        editing = false
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.md)).border(1.dp, colors.border, RoundedCornerShape(Radius.md)).background(colors.surfaceAlt).padding(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(Radius.sm)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            val bitmap = when (kind) {
                AttachmentKind.IMAGE -> rememberBitmap(file.uri, 200)
                else -> null
            }
            if (bitmap != null) Image(bitmap, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(if (kind == AttachmentKind.PDF) Icons.Filled.PictureAsPdf else Icons.AutoMirrored.Outlined.InsertDriveFile, null, tint = if (kind == AttachmentKind.PDF) colors.danger else colors.primary, modifier = Modifier.size(30.dp))
        }
        Column(Modifier.weight(1f)) {
            if (editing) {
                val focus = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BasicTextField(
                        draft, { draft = it }, Modifier.weight(1f).focusRequester(focus).onFocusChanged { if (!it.isFocused && editing) commit() },
                        textStyle = Type.bodySemibold.copy(color = colors.text), cursorBrush = SolidColor(colors.primary), singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { commit() }),
                    )
                    Text(extension, style = Type.caption, color = colors.textSecondary)
                }
            } else {
                Row(Modifier.clickable { draft = base; editing = true }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(file.filename, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Icon(Icons.Outlined.Edit, "Renommer ${file.filename}", tint = colors.textMuted, modifier = Modifier.size(15.dp))
                }
            }
            Text("${typeLabel(file.mimeType, file.filename)} · ${if (file.sizeBytes > 0) formatFileSize(file.sizeBytes) else "taille inconnue"}", style = Type.caption, color = colors.textSecondary)
        }
        Box(Modifier.size(32.dp).clip(CircleShape).background(colors.background).clickable(onClick = onRemove), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Close, "Retirer ${file.filename}", tint = colors.textSecondary, modifier = Modifier.size(18.dp))
        }
    }
}
