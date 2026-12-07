package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Forum
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.RuleAction
import work.flamme.wouahmail.core.RuleMatchType
import work.flamme.wouahmail.core.ThreadSummary
import work.flamme.wouahmail.core.VibrationMode
import work.flamme.wouahmail.core.createId
import work.flamme.wouahmail.notify.BUILT_IN_SOUNDS
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AppButton
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.Badge
import work.flamme.wouahmail.ui.components.ButtonKind
import work.flamme.wouahmail.ui.components.ChipOption
import work.flamme.wouahmail.ui.components.Divider
import work.flamme.wouahmail.ui.components.EmptyState
import work.flamme.wouahmail.ui.components.Field
import work.flamme.wouahmail.ui.components.FilterChips
import work.flamme.wouahmail.ui.components.SectionTitle
import work.flamme.wouahmail.ui.components.TextInput
import work.flamme.wouahmail.ui.components.formatThreadTime
import work.flamme.wouahmail.ui.components.press
import work.flamme.wouahmail.ui.components.previewText
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

private val MATCH_TYPES = listOf(
    ChipOption(RuleMatchType.SENDER, "Expéditeur"), ChipOption(RuleMatchType.DOMAIN, "Domaine"),
    ChipOption(RuleMatchType.SUBJECT, "Objet"), ChipOption(RuleMatchType.ALL, "Tous"),
)
private val ACTIONS = listOf(ChipOption(RuleAction.NOTIFY, "Notifier"), ChipOption(RuleAction.SILENT, "Silencieux"))
private val VIBRATIONS = listOf(
    ChipOption(VibrationMode.DEFAULT, "Normale"), ChipOption(VibrationMode.SHORT, "Courte"),
    ChipOption(VibrationMode.LONG, "Longue"), ChipOption(VibrationMode.NONE, "Aucune"),
)
private fun placeholder(type: RuleMatchType) = when (type) {
    RuleMatchType.SENDER -> "nom@exemple.com"
    RuleMatchType.DOMAIN -> "exemple.com"
    RuleMatchType.SUBJECT -> "mots-clés de l’objet"
    else -> ""
}

private fun newRule(sender: String?) = NotificationRule(createId("rule"), null, RuleMatchType.SENDER, sender ?: "", RuleAction.NOTIFY, "default", VibrationMode.DEFAULT, true, 0)

@Composable
fun RuleEditScreen(ruleId: String?, prefillSender: String?) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    var draft by remember { mutableStateOf<NotificationRule?>(null) }
    LaunchedEffect(ruleId) {
        draft = if (ruleId == null) newRule(prefillSender) else withContext(Dispatchers.IO) { mail.listRules().firstOrNull { it.id == ruleId } } ?: newRule(prefillSender)
    }
    val d = draft
    val editing = ruleId != null
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding().imePadding()) {
        AppBar(if (d == null) "Règle" else if (editing) "Modifier la règle" else "Nouvelle règle", onBack = { nav.back() })
        if (d == null) return@Column
        Column(Modifier.clipScroll().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            SectionTitle("Déclencheur")
            FilterChips(MATCH_TYPES, d.matchType) { draft = d.copy(matchType = it) }
            if (d.matchType != RuleMatchType.ALL) {
                Field("Valeur") { TextInput(d.matchValue, { draft = d.copy(matchValue = it) }, placeholder = placeholder(d.matchType)) }
            } else {
                Text("La règle s’applique à tous les messages.", style = Type.caption, color = colors.textSecondary)
            }
            SectionTitle("Action")
            FilterChips(ACTIONS, d.action) { draft = d.copy(action = it) }
            if (d.action == RuleAction.NOTIFY) {
                SectionTitle("Sonnerie")
                FilterChips(BUILT_IN_SOUNDS.map { ChipOption(it.id, it.name) }, d.soundId ?: "default") { draft = d.copy(soundId = it) }
                AppButton("Écouter", kind = ButtonKind.SECONDARY) { mail.notifier.presentTest(d.soundId) }
                SectionTitle("Vibration")
                FilterChips(VIBRATIONS, d.vibrationMode) { draft = d.copy(vibrationMode = it) }
            } else {
                Text("Les messages correspondants n’afficheront aucune notification.", style = Type.caption, color = colors.textSecondary)
            }
            Column(Modifier.padding(top = Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                AppButton("Enregistrer", Modifier.fillMaxWidth()) {
                    mail.saveRule(d.copy(createdAt = if (d.createdAt > 0) d.createdAt else System.currentTimeMillis()))
                    nav.back()
                }
                if (editing) AppButton("Supprimer", Modifier.fillMaxWidth(), kind = ButtonKind.DANGER) { mail.deleteRule(d.id); nav.back() }
            }
        }
    }
}

/**
 * Every conversation (subject) with one person, newest first; unread ones
 * stand out.
 */
@Composable
fun ContactScreen(address: String, paramName: String) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val key = address.lowercase()
    val data by rememberQuery(emptyList<ThreadSummary>() to 0L, address) { m ->
        m.listConversations().filter { it.contact.address.lowercase() == key }.sortedByDescending { it.lastMessage.receivedAt } to System.currentTimeMillis()
    }
    val (threads, now) = data
    val name = threads.firstOrNull()?.contact?.name?.ifEmpty { null } ?: paramName.ifEmpty { address }
    val unread = threads.count { it.unreadCount > 0 }
    val confirmDelete = { t: ThreadSummary ->
        ui.confirmDestructive("Supprimer la conversation ?", "« ${t.lastMessage.subject.ifEmpty { "Sans objet" }} » ira dans la corbeille.", "Supprimer") {
            scope.launch { mail.deleteThread(t.id); if (threads.size <= 1) nav.back() }
        }
    }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        AppBar(
            name,
            subtitle = "${threads.size} sujets" + if (unread > 0) " · $unread non lu${if (unread > 1) "s" else ""}" else "",
            onBack = { nav.back() },
            leading = { Avatar(name, 38.dp, mail.photoFor(address)) },
        )
        if (threads.isEmpty()) {
            EmptyState(Icons.Outlined.Forum, "Aucune conversation", modifier = Modifier.fillMaxSize())
            return@Column
        }
        LazyColumn(Modifier.clipScroll().weight(1f)) {
            itemsIndexed(threads, key = { _, it -> it.id }) { index, t ->
                if (index > 0) Divider(inset = Spacing.lg + 40.dp + Spacing.md)
                val isUnread = t.unreadCount > 0
                val preview = previewText(t.lastMessage.bodyText)
                Row(
                    Modifier.fillMaxWidth().press({ nav.push(Route.Thread(t.id, name, address)) }, { confirmDelete(t) }).padding(start = Spacing.lg, end = Spacing.xs, top = Spacing.md, bottom = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Box(Modifier.size(40.dp).clip(CircleShape).background(if (isUnread) colors.primary else colors.primaryContainer), contentAlignment = Alignment.Center) {
                        Icon(if (isUnread) Icons.Filled.MarkChatUnread else Icons.AutoMirrored.Filled.Chat, null, tint = if (isUnread) colors.onPrimary else colors.primary, modifier = Modifier.size(20.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.lastMessage.subject.ifEmpty { "Sans objet" }, style = Type.body, fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(formatThreadTime(t.lastMessage.receivedAt, now), style = Type.caption, color = if (isUnread) colors.primary else colors.textMuted)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (t.hasAttachments) Icon(Icons.Filled.AttachFile, null, tint = colors.textMuted, modifier = Modifier.size(15.dp))
                            Text(
                                "${t.messageCount} message${if (t.messageCount > 1) "s" else ""}" + if (preview.isNotEmpty()) " · $preview" else "",
                                style = Type.caption, color = if (isUnread) colors.text else colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f),
                            )
                            Badge(t.unreadCount)
                        }
                    }
                    IconButton(onClick = { confirmDelete(t) }) { Icon(Icons.Outlined.DeleteOutline, "Supprimer « ${t.lastMessage.subject.ifEmpty { "Sans objet" }} »", tint = colors.textMuted) }
                }
            }
        }
    }
}
