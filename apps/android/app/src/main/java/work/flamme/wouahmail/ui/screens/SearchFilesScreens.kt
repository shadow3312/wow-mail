package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.AttachmentKind
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.attachmentKind
import work.flamme.wouahmail.core.excerptAround
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.core.highlightSegments
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AttachmentList
import work.flamme.wouahmail.ui.components.AttachmentViewer
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.SubjectsSheet
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.components.ChipOption
import work.flamme.wouahmail.ui.components.Divider
import work.flamme.wouahmail.ui.components.EmptyState
import work.flamme.wouahmail.ui.components.FilterChips
import work.flamme.wouahmail.ui.rememberAttachmentActions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import java.text.SimpleDateFormat
import java.util.Locale

/** Text with the searched terms highlighted (tinted background, accent colour). */
@Composable
fun HighlightText(text: String, query: String, style: TextStyle, color: Color, maxLines: Int = 1) {
    val bg = colors.primaryContainer
    val fg = colors.onPrimaryContainer
    val annotated = remember(text, query, bg) {
        buildAnnotatedString {
            highlightSegments(text, query).forEach { s ->
                if (s.match) withStyle(SpanStyle(background = bg, color = fg, fontWeight = FontWeight.Bold)) { append(s.text) } else append(s.text)
            }
        }
    }
    Text(annotated, style = style, color = color, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

private enum class Scope(val label: String) { MESSAGES("Messages"), FILES("Fichiers"), MEDIA("Photos et vidéos"), PDF("PDF") }

private fun inScope(scope: Scope, a: Attachment): Boolean {
    val kind = attachmentKind(a.mimeType, a.filename)
    return when (scope) {
        Scope.MEDIA -> kind == AttachmentKind.IMAGE || kind == AttachmentKind.VIDEO
        Scope.PDF -> kind == AttachmentKind.PDF
        else -> true
    }
}

private val SHORT_DATE = SimpleDateFormat("dd/MM/yyyy", Locale.FRENCH)

@Composable
fun SearchScreen(initialQuery: String = "") {
    val mail = LocalMail.current
    val settings by mail.settings.collectAsState()
    val previewMax = (settings.autoPreviewMaxMb * 1024 * 1024).toLong()
    val nav = LocalNav.current
    val ui = work.flamme.wouahmail.ui.LocalUi.current
    val coroutines = androidx.compose.runtime.rememberCoroutineScope()
    val actions = rememberAttachmentActions()
    var query by rememberSaveable { mutableStateOf(initialQuery) }
    // Screenshot tests: results at the first frame.
    val instant = work.flamme.wouahmail.ui.SyncQueries.enabled && initialQuery.isNotBlank()
    var scope by rememberSaveable { mutableStateOf(Scope.MESSAGES) }
    var results by remember { mutableStateOf(if (instant) mail.search(initialQuery) else emptyList()) }
    var files by remember { mutableStateOf(emptyList<Pair<Attachment, Message>>()) }
    var people by remember { mutableStateOf(if (instant) mail.searchPeople(initialQuery) else emptyList()) }
    var allPeople by rememberSaveable { mutableStateOf(false) }
    var subjectsOf by remember { mutableStateOf<work.flamme.wouahmail.mail.PersonResult?>(null) }
    var searched by remember { mutableStateOf(instant) }
    val focus = remember { FocusRequester() }
    val trimmed = query.trim()
    LaunchedEffect(trimmed) {
        if (trimmed.isEmpty()) return@LaunchedEffect
        delay(200)
        val (hits, fileHits) = withContext(Dispatchers.IO) { mail.search(trimmed) to mail.searchFiles(trimmed) }
        val found = withContext(Dispatchers.IO) { runCatching { mail.searchPeople(trimmed) }.getOrDefault(emptyList()) }
        results = hits; files = fileHits; people = found; allPeople = false; searched = true
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val visibleResults = if (trimmed.isEmpty()) emptyList() else results
    val visiblePeople = if (trimmed.isEmpty()) emptyList() else people
    val now = System.currentTimeMillis()
    fun openPerson(p: work.flamme.wouahmail.mail.PersonResult) = when {
        p.threads.size == 1 -> nav.push(Route.Thread(p.threads[0].id, p.name.ifEmpty { p.address }, p.address))
        p.threads.size > 1 -> subjectsOf = p
        else -> nav.push(Route.Compose(to = p.address))
    }
    val visibleFiles = if (trimmed.isEmpty()) emptyList() else files.filter { inScope(scope, it.first) }

    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
        // The field is the header and gets the keyboard at once (no second tap).
        Row(Modifier.fillMaxWidth().padding(end = Spacing.lg, top = Spacing.xs, bottom = Spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = { nav.back() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Retour", tint = colors.text) }
            Row(
                Modifier.weight(1f).height(46.dp).clip(RoundedCornerShape(23.dp)).background(colors.surfaceAlt).padding(start = Spacing.md),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(Icons.Filled.Search, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
                Box(Modifier.weight(1f)) {
                    if (query.isEmpty()) Text("Rechercher", style = Type.body, color = colors.textMuted)
                    BasicTextField(
                        query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus),
                        textStyle = Type.body.copy(color = colors.text), cursorBrush = SolidColor(colors.primary), singleLine = true,
                        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, imeAction = ImeAction.Search),
                    )
                }
                if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Filled.Close, "Effacer", tint = colors.textMuted, modifier = Modifier.size(18.dp)) }
            }
        }
        FilterChips(
            Scope.entries.map { ChipOption(it, if (it == Scope.FILES && files.isNotEmpty()) "Fichiers (${files.size})" else it.label) },
            scope,
        ) { scope = it }
        val empty: @Composable () -> Unit = {
            if (trimmed.isNotEmpty() && searched) EmptyState(Icons.Filled.Search, "Aucun résultat", modifier = Modifier.fillMaxSize())
            else EmptyState(Icons.Filled.Search, "Rechercher dans vos messages", "Personne, objet, contenu ou nom de fichier.", Modifier.fillMaxSize())
        }
        if (scope != Scope.MESSAGES) {
            if (visibleFiles.isEmpty()) empty() else LazyColumn(Modifier.clipScroll().weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                itemsIndexed(visibleFiles, key = { _, it -> it.first.id }) { _, (a, m) ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        AttachmentList(listOf(a), { nav.push(Route.Thread(m.threadId)) }, { actions.resolve(it) }, { actions.save(it) }, actions.progress.value, previewMax)
                        HighlightText("${a.filename} · ${m.senderName.ifEmpty { m.senderAddress }} · ${SHORT_DATE.format(m.receivedAt)}", trimmed, Type.caption, colors.textMuted)
                    }
                }
            }
        } else {
            if (visibleResults.isEmpty() && visiblePeople.isEmpty()) empty() else LazyColumn(Modifier.clipScroll().weight(1f).navigationBarsPadding()) {
                // People first: the conversation with someone is often what is looked for.
                if (visiblePeople.isNotEmpty()) {
                    item(key = "people-title") { SectionTitle("Personnes") }
                    val shown = if (allPeople) visiblePeople else visiblePeople.take(PEOPLE_SHOWN)
                    itemsIndexed(shown, key = { _, p -> "person:" + p.address.lowercase() }) { _, p ->
                        PersonRow(p, trimmed, now, mail.photoFor(p.address)) { openPerson(p) }
                    }
                    if (!allPeople && visiblePeople.size > PEOPLE_SHOWN) item(key = "people-more") {
                        Text(
                            "Voir tout (${visiblePeople.size})",
                            Modifier.fillMaxWidth().clickable { allPeople = true }.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                            style = Type.bodySemibold, color = colors.primary,
                        )
                    }
                    if (visibleResults.isNotEmpty()) item(key = "messages-title") { SectionTitle("Messages") }
                }
                itemsIndexed(visibleResults, key = { _, it -> it.id }) { index, m ->
                    if (index > 0) Divider(inset = Spacing.lg + 40.dp + Spacing.md)
                    Row(
                        Modifier.fillMaxWidth().clickable { nav.push(Route.Thread(m.threadId)) }.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                    ) {
                        Avatar(m.senderName.ifEmpty { m.senderAddress }, 40.dp, mail.photoFor(m.senderAddress))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            HighlightText(m.subject.ifEmpty { "Sans objet" }, trimmed, Type.bodySemibold, colors.text)
                            HighlightText(mail.displayName(m.senderAddress, m.senderName).ifEmpty { m.senderAddress }, trimmed, Type.caption, colors.textSecondary)
                            HighlightText(excerptAround(m.bodyText, trimmed), trimmed, Type.caption, colors.textMuted, maxLines = 2)
                        }
                    }
                }
            }
        }
    }
    subjectsOf?.let { p ->
        SubjectsSheet(
            p.name.ifEmpty { p.address }, p.threads, now,
            onPick = { t -> subjectsOf = null; nav.push(Route.Thread(t.id, p.name.ifEmpty { p.address }, p.address)) },
            onClose = { subjectsOf = null },
            onDelete = { threads ->
                ui.confirmDestructive("Supprimer ${threads.size} conversation${if (threads.size > 1) "s" else ""} ?", "Les emails seront placés dans la corbeille, d’où vous pourrez les restaurer.", "Supprimer") {
                    coroutines.launch {
                        threads.forEach { mail.deleteThread(it.id) }
                        val removed = threads.map { it.id }.toSet()
                        val left = p.threads.filter { it.id !in removed }
                        people = people.map { if (it.address == p.address) it.copy(threads = left) else it }
                        subjectsOf = if (left.size > 1) p.copy(threads = left) else null
                    }
                }
            },
        )
    }
}

private enum class FileFilter(val label: String) { ALL("Tous"), MEDIA("Photos et vidéos"), PDF("PDF"), OTHER("Autres") }

private fun matches(filter: FileFilter, kind: AttachmentKind) = when (filter) {
    FileFilter.MEDIA -> kind == AttachmentKind.IMAGE || kind == AttachmentKind.VIDEO
    FileFilter.PDF -> kind == AttachmentKind.PDF
    FileFilter.OTHER -> kind != AttachmentKind.IMAGE && kind != AttachmentKind.VIDEO && kind != AttachmentKind.PDF
    FileFilter.ALL -> true
}

/** Every file exchanged in a conversation, newest first, with type filters. */
@Composable
fun FilesScreen(threadId: String?) {
    val mail = LocalMail.current
    val settings by mail.settings.collectAsState()
    val previewMax = (settings.autoPreviewMaxMb * 1024 * 1024).toLong()
    val nav = LocalNav.current
    val actions = rememberAttachmentActions()
    var filter by rememberSaveable { mutableStateOf(FileFilter.ALL) }
    var viewed by remember { mutableStateOf<Int?>(null) }
    val data by rememberQuery<List<Attachment>?>(null, threadId) { m ->
        if (threadId == null) emptyList() else m.getThreadAttachments(threadId).values.flatten().reversed()
    }
    val visible = data.orEmpty().filter { matches(filter, attachmentKind(it.mimeType, it.filename)) }
    val total = visible.sumOf { it.sizeBytes }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding()) {
        AppBar("Fichiers", subtitle = "${visible.size} fichier${if (visible.size > 1) "s" else ""} · ${formatFileSize(total)}", onBack = { nav.back() })
        FilterChips(FileFilter.entries.map { ChipOption(it, it.label) }, filter) { filter = it }
        if (visible.isEmpty() && data != null) {
            EmptyState(Icons.Filled.AttachFile, "Aucun fichier", "Rien dans cette catégorie.", Modifier.fillMaxSize())
        } else {
            LazyColumn(Modifier.clipScroll().weight(1f).navigationBarsPadding(), contentPadding = PaddingValues(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                itemsIndexed(visible, key = { _, it -> it.id }) { index, a ->
                    AttachmentList(listOf(a), { viewed = index }, { actions.resolve(it) }, { actions.save(it) }, actions.progress.value, previewMax)
                }
            }
        }
    }
    viewed?.let { AttachmentViewer(visible, it, actions) { viewed = null } }
}

private const val PEOPLE_SHOWN = 5

@Composable
private fun SectionTitle(text: String) = Text(
    text, Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.md, bottom = Spacing.xs),
    style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textSecondary,
)

/** A person found by name or address: their conversations, or « Écrire » for a contact never written to. */
@Composable
private fun PersonRow(p: work.flamme.wouahmail.mail.PersonResult, query: String, now: Long, photo: String?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md), verticalAlignment = Alignment.CenterVertically,
    ) {
        Avatar(p.name.ifEmpty { p.address }, 40.dp, photo)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            HighlightText(p.name.ifEmpty { p.address }, query, Type.bodySemibold, colors.text)
            if (p.name.isNotEmpty()) HighlightText(p.address, query, Type.caption, colors.textSecondary)
            val n = p.threads.size
            if (n > 0) Text(
                "$n conversation${if (n > 1) "s" else ""}" + (p.lastAt?.let { " · " + work.flamme.wouahmail.ui.components.formatThreadTime(it, now) } ?: ""),
                style = Type.caption, color = colors.textMuted, maxLines = 1,
            )
        }
        if (p.threads.isEmpty()) {
            Text(
                "Écrire", Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.primaryContainer).padding(horizontal = Spacing.md, vertical = 6.dp),
                style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer,
            )
        }
    }
}
