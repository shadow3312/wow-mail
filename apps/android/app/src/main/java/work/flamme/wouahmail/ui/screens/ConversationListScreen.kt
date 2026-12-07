package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Inbox
import androidx.compose.material.icons.filled.LocalOffer
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Report
import androidx.compose.material.icons.filled.ReportOff
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Unsubscribe
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import work.flamme.wouahmail.core.ContactGroup
import work.flamme.wouahmail.core.ConversationFilter
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.MailboxCount
import work.flamme.wouahmail.core.MailboxId
import work.flamme.wouahmail.core.ThreadSummary
import work.flamme.wouahmail.core.groupThreadsByContact
import work.flamme.wouahmail.data.ConversationCounts
import work.flamme.wouahmail.data.ListOptions
import work.flamme.wouahmail.mail.toOptions
import work.flamme.wouahmail.core.mailbox
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.MenuItem
import work.flamme.wouahmail.ui.PopupMenu
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AppButton
import work.flamme.wouahmail.ui.components.BarAction
import work.flamme.wouahmail.ui.components.ButtonKind
import work.flamme.wouahmail.ui.components.ChipOption
import work.flamme.wouahmail.ui.components.ConversationRow
import work.flamme.wouahmail.ui.components.DrawerLink
import work.flamme.wouahmail.ui.components.EmptyState
import work.flamme.wouahmail.ui.components.Fab
import work.flamme.wouahmail.ui.components.FilterChips
import work.flamme.wouahmail.ui.components.MailboxDrawerContent
import work.flamme.wouahmail.ui.components.SearchPill
import work.flamme.wouahmail.ui.components.SubjectsSheet
import work.flamme.wouahmail.ui.components.SyncRing
import work.flamme.wouahmail.ui.components.toggle
import work.flamme.wouahmail.ui.rememberPermissions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.rememberCachedQuery
import androidx.compose.runtime.saveable.rememberSaveable
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import work.flamme.wouahmail.core.RealtimeMode

private const val PAGE_SIZE = 30

private enum class ActusCategory(val label: String, val category: MailCategory?) {
    ALL("Tout", null), PROMOTIONS("Promotions", MailCategory.PROMOTIONS), SOCIAL("Réseaux sociaux", MailCategory.SOCIAL), UPDATES("Notifications", MailCategory.UPDATES)
}

private data class ListData(
    val threads: List<ThreadSummary> = emptyList(),
    val counts: ConversationCounts = ConversationCounts(0, 0, 0, 0),
    val byCategory: Map<MailCategory, Int> = emptyMap(),
    val archivedCount: Int = 0,
    val selfAddresses: Set<String> = emptySet(),
    val hasAccounts: Boolean = true,
    val accounts: List<work.flamme.wouahmail.core.Account> = emptyList(),
    val now: Long = System.currentTimeMillis(),
)

private val EMPTY_COPY = mapOf(
    "discussions" to ("Aucune discussion" to "Vos échanges avec de vraies personnes apparaîtront ici."),
    "actus" to ("Aucune actu" to "Newsletters, promotions, notifications et réseaux sociaux arrivent ici."),
    "groupes" to ("Aucun groupe" to "Les listes de diffusion et forums auxquels vous êtes inscrit arrivent ici."),
    "favoris" to ("Aucun favori" to "Maintenez une conversation appuyée puis touchez l’étoile pour la retrouver ici."),
    "archived" to ("Aucune discussion archivée" to "Les conversations archivées sont rangées ici."),
    "mailbox" to ("Rien ici" to "Aucune conversation dans cette boîte pour le moment."),
)

/** Side drawer around a screen, with live counts. */
@Composable
fun WithDrawer(current: MailboxId?, open: Boolean, onOpenChange: (Boolean) -> Unit, permissionAlert: Boolean, content: @Composable () -> Unit) {
    val nav = LocalNav.current
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    LaunchedEffect(open) { if (open) drawer.open() else drawer.close() }
    LaunchedEffect(drawer) { snapshotFlow { drawer.isOpen }.collect { if (!it) onOpenChange(false) } }
    val data by rememberQuery(Pair(emptyMap<MailboxId, MailboxCount>(), null as String?), open) { m ->
        val accounts = m.listAccounts()
        val active = accounts.firstOrNull { it.id == m.activeAccountId() }
        val first = accounts.firstOrNull()
        m.countMailboxes() to when {
            active != null -> active.emailAddress
            accounts.size > 1 -> "Tous les comptes · ${accounts.size}"
            else -> first?.emailAddress
        }
    }
    fun go(action: () -> Unit) { scope.launch { drawer.close(); onOpenChange(false); action() } }
    ModalNavigationDrawer(
        drawerState = drawer,
        scrimColor = colors.scrim,
        drawerContent = {
            MailboxDrawerContent(
                current, data.first, data.second,
                links = listOf(
                    DrawerLink("Corbeille", Icons.Outlined.DeleteOutline) { go { nav.push(Route.Trash) } },
                    DrawerLink("Abonnements", Icons.Default.Unsubscribe) { go { nav.push(Route.Subscriptions) } },
                    DrawerLink("Paramètres", Icons.Default.Settings, alert = permissionAlert) { go { nav.push(Route.Settings) } },
                ),
            ) { id -> go { if (current != null) nav.replace(Route.Mailbox(id)) else nav.push(Route.Mailbox(id)) } }
        },
    ) { content() }
}

/**
 * Conversation list shared by the tabs, the archived screen and the drawer
 * mailboxes: search pill, filter chips, one row per person, long-press
 * selection with a contextual bar, infinite scroll and a compose button.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(tab: ConversationTab? = null, archived: Boolean = false, mailboxId: MailboxId? = null, title: String) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    val settings by mail.settings.collectAsState()
    val sync by mail.progress.collectAsState()
    val syncError by mail.syncError.collectAsState()
    val permissions = rememberPermissions(settings.realtimeMode == RealtimeMode.IDLE)
    var drawerOpen by remember { mutableStateOf(false) }
    // Saved: back from a conversation, the list is as it was left (filter, length, scroll).
    var filter by rememberSaveable { mutableStateOf(ConversationFilter.ALL) }
    var actus by rememberSaveable { mutableStateOf(ActusCategory.ALL) }
    var limit by rememberSaveable { mutableIntStateOf(PAGE_SIZE) }
    var refreshing by remember { mutableStateOf(false) }
    var loadingMore by remember { mutableStateOf(false) }
    var exhausted by rememberSaveable { mutableStateOf(false) }
    val arrived by mail.arrived.collectAsState()
    var selected by remember { mutableStateOf(setOf<String>()) }
    var subjectsOf by remember { mutableStateOf<ContactGroup?>(null) }
    val menuOpen = remember { mutableStateOf(false) }
    val sub = mailboxId != null

    val active = settings.activeAccountId
    val base: ListOptions = when {
        mailboxId != null -> mailbox(mailboxId).query.toOptions()
        archived -> ListOptions(archivedOnly = true)
        else -> ListOptions(tab = tab, category = if (tab == ConversationTab.ACTUS) actus.category else null)
    }.copy(accountId = active)
    val data by rememberCachedQuery("list:$active:$tab:$archived:$mailboxId:$actus:$filter", ListData(), base, limit) { m ->
        val accounts = m.listAccounts()
        ListData(
            threads = m.listConversations(base.copy(filter = if (filter == ConversationFilter.ALL) base.filter else filter, limit = limit)),
            counts = m.conversationCounts(base),
            byCategory = if (tab == ConversationTab.ACTUS) m.categoryCounts(ListOptions(tab = tab, accountId = active)) else emptyMap(),
            archivedCount = if (tab == ConversationTab.DISCUSSIONS) m.conversationCounts(ListOptions(archivedOnly = true, accountId = active)).all else 0,
            selfAddresses = accounts.map { it.emailAddress.lowercase() }.toSet(),
            hasAccounts = accounts.isNotEmpty(),
            accounts = accounts,
            now = System.currentTimeMillis(),
        )
    }
    val groups = remember(data.threads) { groupThreadsByContact(data.threads) }
    val selectedThreads = groups.filter { it.key in selected }.flatMap { it.threads }

    fun refresh() = scope.launch {
        refreshing = true; exhausted = false
        try { mail.syncAll() } finally { refreshing = false }
    }
    fun openThread(t: ThreadSummary) = nav.push(Route.Thread(t.id, t.contact.name.ifEmpty { t.contact.address }, t.contact.address))
    fun openGroup(g: ContactGroup) = if (g.threads.size == 1) openThread(g.threads[0]) else subjectsOf = g
    fun onSelection(action: suspend (ThreadSummary) -> Unit) = scope.launch {
        val chosen = selectedThreads
        selected = emptySet()
        chosen.forEach { action(it) }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(listState, groups.size, limit) {
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }.collect { last ->
            val total = listState.layoutInfo.totalItemsCount
            if (total == 0 || last < total - 6 || loadingMore || refreshing) return@collect
            if (data.threads.size >= limit) { limit += PAGE_SIZE; return@collect }
            if (exhausted || archived || sub) return@collect
            loadingMore = true
            try { exhausted = !mail.loadOlderConversations(PAGE_SIZE); limit += PAGE_SIZE } finally { loadingMore = false }
        }
    }

    val allPinned = selectedThreads.isNotEmpty() && selectedThreads.all { it.isPinned }
    val allStarred = selectedThreads.isNotEmpty() && selectedThreads.all { it.isStarred }
    val anyUnread = selectedThreads.any { it.unreadCount > 0 }
    val allSpam = selectedThreads.isNotEmpty() && selectedThreads.all { it.isSpam }
    val selectionActions = listOf(
        BarAction(Icons.Default.PushPin, if (allPinned) "Désépingler" else "Épingler") { onSelection { mail.setThreadPinned(it.id, !allPinned) } },
        BarAction(if (allStarred) Icons.Default.Star else Icons.Outlined.StarBorder, if (allStarred) "Retirer des favoris" else "Ajouter aux favoris") { onSelection { mail.setThreadStarred(it.id, !allStarred) } },
        BarAction(if (archived) Icons.Outlined.Unarchive else Icons.Default.Archive, if (archived) "Désarchiver" else "Archiver") {
            onSelection { if (archived) mail.unarchiveThread(it.id) else mail.archiveThread(it.id) }
        },
        BarAction(Icons.Outlined.DeleteOutline, "Supprimer") {
            val n = selectedThreads.size
            ui.confirmDestructive("Supprimer $n conversation${if (n > 1) "s" else ""} ?", "Les emails seront placés dans la corbeille.", "Supprimer") { onSelection { mail.deleteThread(it.id) } }
        },
        BarAction(if (allSpam) Icons.Default.ReportOff else Icons.Default.Report, if (allSpam) "Ce n’est pas du spam" else "Signaler comme spam") { onSelection { mail.setThreadSpam(it.id, !allSpam) } },
        BarAction(if (anyUnread) Icons.Default.MarkEmailRead else Icons.Default.MarkEmailUnread, if (anyUnread) "Marquer comme lu" else "Marquer comme non lu") { onSelection { mail.markThreadRead(it.id, anyUnread) } },
    )
    val menuItems = listOf(
        MenuItem("Nouveau message") { nav.push(Route.Compose()) },
        MenuItem("Ajouter un compte") { nav.push(Route.Login) },
        MenuItem("Discussions archivées") { nav.push(Route.Archived) },
        MenuItem("Tout marquer comme lu") {
            scope.launch { mail.listConversations(base.copy(filter = ConversationFilter.UNREAD)).forEach { mail.markThreadRead(it.id, true) } }
        },
        MenuItem("Corbeille") { nav.push(Route.Trash) },
        MenuItem("Paramètres", alert = if (permissions.missingVital) "Autorisation à accorder" else null) { nav.push(Route.Settings) },
    )
    val chips = buildList<ChipOption<ConversationFilter?>> {
        add(ChipOption(ConversationFilter.ALL, "Toutes", data.counts.all))
        add(ChipOption(ConversationFilter.UNREAD, "Non lus", data.counts.unread, Icons.Default.MarkEmailUnread))
        add(ChipOption(ConversationFilter.ATTACHMENTS, "Pièces jointes", data.counts.attachments, Icons.Default.AttachFile))
        if (mailboxId != MailboxId.SPAM) add(ChipOption(ConversationFilter.SPAM, "Spam", data.counts.spam, Icons.Default.Report))
        if (!archived && !sub) add(ChipOption(null, "Corbeille", 0, Icons.Outlined.DeleteOutline))
    }
    val emptyKey = when { sub -> "mailbox"; archived -> "archived"; else -> tab?.key ?: "discussions" }
    val (emptyTitle, emptyText) = EMPTY_COPY.getValue(emptyKey)

    val screen: @Composable () -> Unit = {
        Box(Modifier.fillMaxSize().background(colors.background).let { if (tab == null) it.navigationBarsPadding() else it }) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (selected.isNotEmpty()) {
                    AppBar(selected.size.toString(), onBack = { selected = emptySet() }, actions = selectionActions)
                } else {
                    Box {
                        AppBar(
                            title, brand = tab == ConversationTab.DISCUSSIONS,
                            onBack = if (archived || sub) ({ nav.back() }) else null,
                            leading = if (archived || sub) null else ({
                                androidx.compose.material3.IconButton(onClick = { drawerOpen = true }) { Icon(Icons.Default.Menu, "Boîtes et catégories", tint = colors.text) }
                            }),
                            onTitleClick = if (archived) null else ({ drawerOpen = true }),
                            actions = buildList {
                                if (!archived) add(BarAction(Icons.Default.Refresh, "Actualiser") { refresh() })
                                add(BarAction(Icons.Default.MoreVert, "Plus d’options", alert = permissions.missingVital) { menuOpen.value = true })
                            },
                        )
                        Box(Modifier.align(Alignment.TopEnd).padding(top = 48.dp)) { PopupMenu(menuOpen, menuItems) { close -> AccountSwitcher(data.accounts, active) { id -> close(); mail.setActiveAccount(id); limit = PAGE_SIZE; exhausted = false; scope.launch { listState.scrollToItem(0) } } } }
                    }
                }
                PullToRefreshBox(isRefreshing = refreshing && sync == null, onRefresh = { refresh() }, modifier = Modifier.weight(1f)) {
                    LazyColumn(state = listState, modifier = Modifier.clipScroll().fillMaxSize()) {
                        item(key = "header") {
                            Column {
                                if (!archived) SearchPill { nav.push(Route.Search) }
                                if (tab == ConversationTab.ACTUS) {
                                    FilterChips(
                                        ActusCategory.entries.map { c ->
                                            val icon = when (c) { ActusCategory.ALL -> Icons.Default.Inbox; ActusCategory.PROMOTIONS -> Icons.Default.LocalOffer; ActusCategory.SOCIAL -> Icons.Default.People; ActusCategory.UPDATES -> Icons.Outlined.Info }
                                            ChipOption(c, c.label, c.category?.let { data.byCategory[it] } ?: 0, icon)
                                        },
                                        actus,
                                    ) { actus = it; limit = PAGE_SIZE }
                                }
                                FilterChips(chips, filter) { next -> if (next == null) nav.push(Route.Trash) else { filter = next; limit = PAGE_SIZE } }
                                if (tab == ConversationTab.DISCUSSIONS && data.archivedCount > 0 && filter == ConversationFilter.ALL) {
                                    Row(
                                        Modifier.fillMaxWidth().clickable { nav.push(Route.Archived) }.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
                                    ) {
                                        Box(Modifier.width(52.dp), contentAlignment = Alignment.Center) { Icon(Icons.Default.Archive, null, tint = colors.textSecondary, modifier = Modifier.size(22.dp)) }
                                        Text("Archivées", Modifier.weight(1f), style = Type.bodySemibold, color = colors.text)
                                        Text(data.archivedCount.toString(), style = Type.caption, color = colors.primary)
                                    }
                                }
                            }
                        }
                        val progress = sync
                        if (progress != null && progress.total > 0 && progress.done < progress.total && groups.isNotEmpty() && !archived) {
                            item(key = "sync-progress") { SyncProgressBanner(progress.done, progress.total) }
                        }
                        val recent = arrived
                        if ((progress == null || progress.total == 0) && recent != null && groups.isNotEmpty() && !archived) {
                            item(key = "sync-arrived") { ArrivedBanner(recent) }
                        }
                        syncError?.let { error ->
                            item(key = "sync-error") {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm).clip(RoundedCornerShape(Radius.md))
                                        .background(colors.dangerContainer).padding(Spacing.md),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                ) {
                                    Icon(Icons.Outlined.Info, null, tint = colors.danger, modifier = Modifier.size(20.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("Synchronisation impossible", style = Type.bodySemibold, color = colors.danger)
                                        Text(error, style = Type.caption, color = colors.text)
                                    }
                                    Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                                        Text("Réessayer", Modifier.clickable { scope.launch { mail.syncAll() } }.padding(4.dp), style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.danger)
                                        val context = androidx.compose.ui.platform.LocalContext.current
                                        Text("Détails", Modifier.clickable {
                                            val report = work.flamme.wouahmail.CrashLog.peek() ?: error
                                            val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                                .putExtra(android.content.Intent.EXTRA_SUBJECT, "Rapport Wouah Mail").putExtra(android.content.Intent.EXTRA_TEXT, report)
                                            runCatching { context.startActivity(android.content.Intent.createChooser(send, "Partager le rapport").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                                        }.padding(4.dp), style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.danger)
                                    }
                                }
                            }
                        }
                        if (groups.isEmpty()) {
                            item(key = "empty") {
                                val s = sync
                                if (s != null && !archived) {
                                    Column(Modifier.fillMaxWidth().padding(top = 96.dp, start = Spacing.xl, end = Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                                        SyncRing(s.ratio, 96.dp, 7.dp)
                                        Text("Récupération de vos emails…", style = Type.subtitle, color = colors.text)
                                        Text(
                                            if (s.total > 0) "${s.done} sur ${s.total} emails · vos conversations apparaissent au fur et à mesure."
                                            else "Vos conversations apparaissent au fur et à mesure.",
                                            style = Type.body, color = colors.textSecondary, textAlign = TextAlign.Center,
                                        )
                                    }
                                } else {
                                    EmptyState(if (archived) Icons.Default.Archive else Icons.Default.Forum, emptyTitle, emptyText, Modifier.padding(top = 48.dp)) {
                                        if (!data.hasAccounts) AppButton("Ajouter un compte", kind = ButtonKind.SECONDARY) { nav.push(Route.Login) }
                                    }
                                }
                            }
                        }
                        items(groups, key = { it.key }) { g ->
                            val lead = g.lead
                            ConversationRow(
                                lead, data.now,
                                isOwnLast = lead.lastMessage.senderAddress.lowercase() in data.selfAddresses,
                                selected = g.key in selected,
                                photoUri = mail.photoFor(lead.contact.address),
                                subjectCount = g.threads.size,
                                unreadCount = g.unreadCount, isPinned = g.isPinned, isStarred = g.isStarred, hasAttachments = g.hasAttachments,
                                isSpam = g.threads.any { it.isSpam },
                                onClick = { if (selected.isNotEmpty()) selected = selected.toggle(g.key) else openGroup(g) },
                                onLongClick = { selected = selected.toggle(g.key) },
                            )
                        }
                        item(key = "footer") {
                            if (loadingMore) Box(Modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), color = colors.primary) }
                            else Spacer(Modifier.height(88.dp))
                        }
                    }
                }
            }
            if (selected.isEmpty() && !archived) {
                Fab(Icons.Default.Edit, "Nouveau message", Modifier.align(Alignment.BottomEnd).padding(Spacing.lg)) { nav.push(Route.Compose()) }
            }
        }
    }

    if (archived) screen() else WithDrawer(mailboxId, drawerOpen, { drawerOpen = it }, permissions.missingVital, screen)

    subjectsOf?.let { g ->
        SubjectsSheet(
            g.lead.contact.name.ifEmpty { g.lead.contact.address }, g.threads, data.now, onPick = ::openThread, onClose = { subjectsOf = null },
            onDelete = { threads ->
                ui.confirmDestructive("Supprimer ${threads.size} conversation${if (threads.size > 1) "s" else ""} ?", "Les emails seront placés dans la corbeille, d’où vous pourrez les restaurer.", "Supprimer") {
                    scope.launch {
                        threads.forEach { mail.deleteThread(it.id) }
                        val removed = threads.map { it.id }.toSet()
                        val left = g.threads.filter { it.id !in removed }
                        subjectsOf = if (left.size > 1) g.copy(threads = left) else null
                    }
                }
            },
        )
    }
}

/** « Récupération de vos emails · 120 sur 512 » with a thin bar, above the list while it fills. */
@Composable
private fun SyncProgressBanner(done: Int, total: Int) {
    val ratio = if (total == 0) 0f else done.toFloat() / total
    Column(
        Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm).clip(RoundedCornerShape(Radius.md))
            .background(colors.primaryContainer).padding(horizontal = Spacing.md, vertical = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Récupération de vos emails", Modifier.weight(1f), style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
            Text("$done sur $total", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
        }
        Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(Radius.pill)).background(colors.surface)) {
            Box(Modifier.fillMaxWidth(ratio.coerceIn(0.02f, 1f)).height(4.dp).clip(RoundedCornerShape(Radius.pill)).background(colors.primary))
        }
    }
}

/** « 298 emails récupérés », a few seconds after a run that brought mail in. */
@Composable
private fun ArrivedBanner(arrival: work.flamme.wouahmail.mail.Arrival) {
    var visible by remember(arrival.at) { mutableStateOf(System.currentTimeMillis() - arrival.at < ARRIVED_SHOWN_MS) }
    LaunchedEffect(arrival.at) {
        val left = ARRIVED_SHOWN_MS - (System.currentTimeMillis() - arrival.at)
        if (left > 0) kotlinx.coroutines.delay(left)
        visible = false
    }
    androidx.compose.animation.AnimatedVisibility(visible) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm).clip(RoundedCornerShape(Radius.md))
                .background(colors.primaryContainer).padding(horizontal = Spacing.md, vertical = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(Icons.Default.MarkEmailRead, null, tint = colors.primary, modifier = Modifier.size(18.dp))
            Text(
                "${arrival.count} email${if (arrival.count > 1) "s" else ""} récupéré${if (arrival.count > 1) "s" else ""}",
                style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer,
            )
        }
    }
}

private const val ARRIVED_SHOWN_MS = 5000L

/**
 * Top of the ⋮ menu: one row per account (and « Tous les comptes » when there are
 * several). Notifications keep coming for every account whichever is shown.
 */
@Composable
private fun AccountSwitcher(accounts: List<work.flamme.wouahmail.core.Account>, active: String?, onPick: (String?) -> Unit) {
    if (accounts.isEmpty()) return
    val current = active?.takeIf { id -> accounts.any { it.id == id } }
    Text("Comptes", Modifier.padding(start = Spacing.lg, end = Spacing.lg, top = Spacing.sm, bottom = Spacing.xs), style = Type.caption, color = colors.textSecondary)
    if (accounts.size > 1) {
        AccountRow("Tous les comptes", "${accounts.size} boîtes ensemble", null, selected = current == null) { onPick(null) }
    }
    accounts.forEach { a ->
        val name = a.displayName.ifBlank { a.emailAddress.substringBefore('@') }
        AccountRow(name, a.emailAddress, name, selected = current == a.id || (accounts.size == 1)) { onPick(a.id) }
    }
    Box(Modifier.fillMaxWidth().padding(vertical = Spacing.xs).height(1.dp).background(colors.border))
}

@Composable
private fun AccountRow(title: String, subtitle: String, avatarName: String?, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.widthIn(min = 260.dp).clickable(onClick = onClick).padding(horizontal = Spacing.lg, vertical = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (avatarName != null) work.flamme.wouahmail.ui.components.Avatar(avatarName, 32.dp, badgeRing = colors.surface)
        else Box(Modifier.size(32.dp).clip(CircleShape).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Inbox, null, tint = colors.onPrimaryContainer, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Text(subtitle, style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
        }
        if (selected) Icon(Icons.Default.Check, "Compte affiché", tint = colors.primary, modifier = Modifier.size(20.dp))
    }
}

