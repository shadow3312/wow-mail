package work.flamme.wouahmail.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AllInbox
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.ReportGmailerrorred
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PeopleOutline
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import work.flamme.wouahmail.core.MAILBOXES
import work.flamme.wouahmail.core.DrawerSection
import work.flamme.wouahmail.core.MailboxCount
import work.flamme.wouahmail.core.MailboxId
import work.flamme.wouahmail.core.ThreadSummary
import work.flamme.wouahmail.core.badgeCount
import work.flamme.wouahmail.core.splitQuotedText
import work.flamme.wouahmail.ui.theme.FontSize
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import java.util.Calendar

private val WEEKDAYS = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")
private val MONTHS_SHORT = listOf("janv.", "févr.", "mars", "avr.", "mai", "juin", "juil.", "août", "sept.", "oct.", "nov.", "déc.")

private fun startOfDay(t: Long) = Calendar.getInstance().apply {
    timeInMillis = t; set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
}.timeInMillis

private fun pad(v: Int) = if (v < 10) "0$v" else "$v"

/** HH:MM today, « Hier », the weekday within a week, « 12 janv. » this year, else DD/MM/YYYY. */
fun formatThreadTime(timestamp: Long, now: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = timestamp }
    val days = Math.round((startOfDay(now) - startOfDay(timestamp)) / 86_400_000.0)
    return when {
        days <= 0 -> "${pad(c.get(Calendar.HOUR_OF_DAY))}:${pad(c.get(Calendar.MINUTE))}"
        days == 1L -> "Hier"
        days < 7 -> WEEKDAYS[c.get(Calendar.DAY_OF_WEEK) - 1]
        c.get(Calendar.YEAR) == Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.YEAR) -> "${c.get(Calendar.DAY_OF_MONTH)} ${MONTHS_SHORT[c.get(Calendar.MONTH)]}"
        else -> "${pad(c.get(Calendar.DAY_OF_MONTH))}/${pad(c.get(Calendar.MONTH) + 1)}/${c.get(Calendar.YEAR)}"
    }
}

/** One-line preview: the new text of the last message, quoted history removed. */
fun previewText(bodyText: String) = splitQuotedText(bodyText).body.replace(Regex("\\s+"), " ").trim()

@Composable
fun ConversationRow(
    thread: ThreadSummary,
    now: Long,
    isOwnLast: Boolean = false,
    selected: Boolean = false,
    photoUri: String? = null,
    subjectCount: Int = 1,
    unreadCount: Int = thread.unreadCount,
    isPinned: Boolean = thread.isPinned,
    isStarred: Boolean = thread.isStarred,
    hasAttachments: Boolean = thread.hasAttachments,
    isSpam: Boolean = thread.isSpam,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val unread = unreadCount > 0
    val last = thread.lastMessage
    val sender = thread.contact.name.ifEmpty { thread.contact.address }
    val preview = previewText(last.bodyText)
    val subject = last.subject.trim()
    val ring = if (selected) colors.primaryContainer else colors.background
    Row(
        Modifier.fillMaxWidth().background(ring).press(onClick, onLongClick).padding(vertical = 11.dp, horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box {
            Avatar(sender, 50.dp, photoUri, badge = subjectCount, badgeRing = ring)
            if (selected) {
                Box(
                    Modifier.align(Alignment.BottomEnd).offset(2.dp, 2.dp).size(22.dp).clip(CircleShape).background(colors.background).padding(2.dp).clip(CircleShape).background(colors.primary),
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Default.Check, null, tint = colors.onPrimary, modifier = Modifier.size(14.dp)) }
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                Text(sender, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp, letterSpacing = (-0.1).sp,
                    fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium, color = colors.text)
                if (isSpam) {
                    Text("Spam", Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.dangerContainer).padding(horizontal = 7.dp, vertical = 1.dp),
                        fontSize = 11.sp, lineHeight = 15.sp, fontWeight = FontWeight.SemiBold, color = colors.danger)
                }
                Text(formatThreadTime(last.receivedAt, now), style = Type.caption, fontWeight = if (unread) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (unread) colors.primary else colors.textMuted)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                if (isOwnLast) Icon(Icons.Default.DoneAll, null, tint = colors.primary, modifier = Modifier.size(16.dp))
                if (hasAttachments) Icon(Icons.Default.AttachFile, null, tint = colors.textMuted, modifier = Modifier.size(15.dp).rotate(45f))
                val text = buildAnnotatedString {
                    if (subject.isNotEmpty()) withStyle(SpanStyle(fontWeight = if (unread) FontWeight.Bold else FontWeight.Medium)) { append(subject) }
                    if (subject.isNotEmpty() && preview.isNotEmpty()) append(" · ")
                    append(preview)
                    if (subject.isEmpty() && preview.isEmpty()) withStyle(SpanStyle(fontStyle = FontStyle.Italic, color = colors.textMuted)) {
                        append(if (hasAttachments) "Pièce jointe" else "Message sans texte")
                    }
                }
                Text(text, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, lineHeight = 20.sp,
                    color = if (unread) colors.text else colors.textSecondary)
                if (isPinned) Icon(Icons.Default.PushPin, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                if (isStarred) Icon(Icons.Default.Star, null, tint = colors.textMuted, modifier = Modifier.size(16.dp))
                Badge(unreadCount)
            }
        }
    }
}

/** Bottom sheet with a title and subtitle, sized to its content. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(title: String? = null, subtitle: String? = null, onClose: () -> Unit, content: @Composable (dismiss: (after: () -> Unit) -> Unit) -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val dismiss: (() -> Unit) -> Unit = { after -> scope.launch { state.hide() }.invokeOnCompletion { onClose(); after() } }
    ModalBottomSheet(onDismissRequest = onClose, sheetState = state, containerColor = colors.surface, scrimColor = colors.scrim) {
        Column(Modifier.fillMaxWidth().heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.8f).dp)) {
            if (title != null) {
                Column(Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.md)) {
                    Text(title, style = Type.subtitle, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (subtitle != null) Text(subtitle, style = Type.caption, color = colors.textSecondary)
                }
            }
            content(dismiss)
            Spacer(Modifier.windowInsetsPadding(WindowInsets.navigationBars).height(Spacing.md))
        }
    }
}

fun sortSubjects(threads: List<ThreadSummary>) =
    threads.sortedWith(compareByDescending<ThreadSummary> { it.unreadCount > 0 }.thenByDescending { it.lastMessage.receivedAt })

/** Several subjects with one person: pick which conversation to open; long press to delete. */
@Composable
fun SubjectsSheet(name: String, threads: List<ThreadSummary>, now: Long, onPick: (ThreadSummary) -> Unit, onClose: () -> Unit, onDelete: (List<ThreadSummary>) -> Unit) {
    var selected by remember { mutableStateOf(setOf<String>()) }
    val unread = threads.count { it.unreadCount > 0 }
    Sheet(name, "${threads.size} conversations" + if (unread > 0) " · $unread non lue${if (unread > 1) "s" else ""}" else "", onClose) { dismiss ->
        if (selected.isNotEmpty()) {
            Row(
                Modifier.padding(horizontal = Spacing.lg).padding(bottom = Spacing.sm).fillMaxWidth().clip(RoundedCornerShape(Radius.md))
                    .background(colors.primaryContainer).padding(horizontal = Spacing.md, vertical = Spacing.sm),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                Icon(Icons.Default.Close, "Annuler la sélection", tint = colors.onPrimaryContainer, modifier = Modifier.clickable { selected = emptySet() })
                Text("${selected.size} sélectionné${if (selected.size > 1) "s" else ""}", Modifier.weight(1f), style = Type.bodySemibold, color = colors.onPrimaryContainer)
                Row(
                    Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.danger).clickable {
                        val chosen = threads.filter { it.id in selected }; selected = emptySet(); onDelete(chosen)
                    }.padding(horizontal = Spacing.md, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Icons.Outlined.DeleteOutline, null, tint = colors.onPrimary, modifier = Modifier.size(18.dp))
                    Text("Supprimer", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimary)
                }
            }
        }
        Column(Modifier.clipScroll().verticalScroll(rememberScrollState())) {
            sortSubjects(threads).forEach { t ->
                val isUnread = t.unreadCount > 0
                val isSel = t.id in selected
                Row(
                    Modifier.fillMaxWidth().background(if (isSel) colors.primaryContainer else Color.Transparent)
                        .press({ if (selected.isNotEmpty()) selected = selected.toggle(t.id) else dismiss { onPick(t) } }, { selected = selected.toggle(t.id) })
                        .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (isUnread) colors.primary else Color.Transparent))
                    Column(Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(t.lastMessage.subject.trim().ifEmpty { "Sans objet" }, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = Type.body, fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Medium, color = colors.text)
                            Text(formatThreadTime(t.lastMessage.receivedAt, now), style = Type.caption, color = if (isUnread) colors.primary else colors.textMuted)
                        }
                        val preview = previewText(t.lastMessage.bodyText)
                        if (preview.isNotEmpty()) Text(preview, maxLines = 1, overflow = TextOverflow.Ellipsis, style = Type.caption, color = colors.textSecondary)
                    }
                    Badge(t.unreadCount)
                }
            }
        }
    }
}

fun Set<String>.toggle(id: String) = if (id in this) this - id else this + id

fun mailboxIcon(id: MailboxId): ImageVector = when (id) {
    MailboxId.ALL -> Icons.Default.AllInbox
    MailboxId.PRIMARY -> Icons.Default.Inbox
    MailboxId.PROMOTIONS -> Icons.Default.LocalOffer
    MailboxId.SOCIAL -> Icons.Outlined.PeopleOutline
    MailboxId.UPDATES -> Icons.Outlined.Info
    MailboxId.FORUMS -> Icons.Default.Forum
    MailboxId.STARRED -> Icons.Outlined.StarOutline
    MailboxId.SENT -> Icons.AutoMirrored.Filled.Send
    MailboxId.SPAM -> Icons.Default.ReportGmailerrorred
    MailboxId.ARCHIVED -> Icons.Default.Inventory2
}

data class DrawerLink(val label: String, val icon: ImageVector, val alert: Boolean = false, val onClick: () -> Unit)

/** Side drawer content: inbox categories and folders with unread badges, then links. */
@Composable
fun MailboxDrawerContent(current: MailboxId?, counts: Map<MailboxId, MailboxCount>, subtitle: String?, links: List<DrawerLink>, onOpen: (MailboxId) -> Unit) {
    Column(Modifier.fillMaxHeight().width(minOf(LocalConfiguration.current.screenWidthDp * 0.84f, 340f).dp).background(colors.surface).windowInsetsPadding(WindowInsets.statusBars).padding(top = Spacing.md)) {
        Column(Modifier.padding(horizontal = Spacing.xl).padding(bottom = Spacing.md)) {
            Text("Wouah Mail", fontSize = 24.sp, lineHeight = 30.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, color = colors.brand)
            if (subtitle != null) Text(subtitle, style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(Modifier.clipScroll().verticalScroll(rememberScrollState()).padding(horizontal = Spacing.sm).windowInsetsPadding(WindowInsets.navigationBars)) {
            Text("BOÎTE DE RÉCEPTION", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textMuted, modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm))
            MAILBOXES.filter { it.section == DrawerSection.INBOX }.forEach { DrawerItem(it.id, it.label, current, counts, onOpen) }
            Box(Modifier.padding(vertical = Spacing.sm, horizontal = Spacing.lg).fillMaxWidth().height(1.dp).background(colors.separator))
            MAILBOXES.filter { it.section == DrawerSection.FOLDERS }.forEach { DrawerItem(it.id, it.label, current, counts, onOpen) }
            if (links.isNotEmpty()) Box(Modifier.padding(vertical = Spacing.sm, horizontal = Spacing.lg).fillMaxWidth().height(1.dp).background(colors.separator))
            links.forEach { link ->
                Row(
                    Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(Radius.pill)).clickable(onClick = link.onClick).padding(horizontal = Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                ) {
                    Icon(link.icon, null, tint = colors.textSecondary, modifier = Modifier.size(22.dp))
                    Text(link.label, Modifier.weight(1f), style = Type.bodyMedium, color = colors.text)
                    if (link.alert) Box(Modifier.size(10.dp).clip(CircleShape).background(colors.danger))
                }
            }
            Spacer(Modifier.height(Spacing.lg))
        }
    }
}

@Composable
private fun DrawerItem(id: MailboxId, label: String, current: MailboxId?, counts: Map<MailboxId, MailboxCount>, onOpen: (MailboxId) -> Unit) {
    val active = id == current
    val count = badgeCount(id, counts[id])
    Row(
        Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(Radius.pill)).background(if (active) colors.primaryContainer else Color.Transparent)
            .clickable { onOpen(id) }.padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        Icon(mailboxIcon(id), null, tint = if (active) colors.onPrimaryContainer else colors.textSecondary, modifier = Modifier.size(22.dp))
        Text(label, Modifier.weight(1f), maxLines = 1, style = Type.body, fontWeight = if (active || count > 0) FontWeight.SemiBold else FontWeight.Medium,
            color = if (active) colors.onPrimaryContainer else colors.text)
        if (count > 0) {
            Box(Modifier.height(22.dp).clip(RoundedCornerShape(11.dp)).background(if (id == MailboxId.SPAM) colors.danger else colors.primary).padding(horizontal = 7.dp), contentAlignment = Alignment.Center) {
                Text(if (count > 999) "999+" else count.toString(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.onPrimary)
            }
        }
    }
}
