package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Unsubscribe
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import work.flamme.wouahmail.mail.Subscription
import work.flamme.wouahmail.mail.TrashedConversation
import work.flamme.wouahmail.mail.UnsubscribeResult
import work.flamme.wouahmail.ui.AlertButton
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.BarAction
import work.flamme.wouahmail.ui.components.Divider
import work.flamme.wouahmail.ui.components.EmptyState
import work.flamme.wouahmail.ui.components.formatThreadTime
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

private fun trashDate(ms: Long): String {
    val sameYear = Calendar.getInstance().apply { timeInMillis = ms }.get(Calendar.YEAR) == Calendar.getInstance().get(Calendar.YEAR)
    return SimpleDateFormat(if (sameYear) "d MMM" else "d MMM yyyy", Locale.FRENCH).format(ms)
}

/**
 * « Corbeille »: mail deleted from Wouah Mail (or elsewhere) is still in the
 * server's trash for about 30 days. Read live from the server and grouped
 * back into conversations; one tap restores the whole conversation.
 */
@Composable
fun TrashScreen() {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<TrashedConversation>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf<String?>(null) }
    var restored by remember { mutableIntStateOf(0) }
    var reloadKey by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloadKey) {
        error = null
        items = null
        items = runCatching { withContext(Dispatchers.IO) { mail.listTrashConversations() } }.getOrElse { error = it.message ?: it.toString(); emptyList() }
    }
    val list = items
    val multipleAccounts = list.orEmpty().map { it.accountId }.toSet().size > 1
    val emptyTrash = {
        val addresses = list.orEmpty().map { it.accountAddress }.distinct()
        ui.showAlert(
            "Vider la corbeille ?",
            "Les mails de la corbeille de ${addresses.joinToString(", ")} seront supprimés définitivement. Cette action est irréversible.",
            listOf(
                AlertButton("Annuler", cancel = true),
                AlertButton("Vider", destructive = true) {
                    scope.launch {
                        busy = "empty"
                        runCatching { withContext(Dispatchers.IO) { mail.emptyTrash() } }.onFailure { error = it.message }
                        busy = null
                        reloadKey++
                    }
                },
            ),
        )
    }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        AppBar(
            "Corbeille",
            subtitle = list?.takeIf { it.isNotEmpty() }?.let { val s = if (it.size > 1) "s" else ""; "${it.size} conversation$s supprimée$s" },
            onBack = { nav.back() },
            actions = buildList {
                if (!list.isNullOrEmpty()) add(BarAction(Icons.Filled.DeleteSweep, "Vider la corbeille") { emptyTrash() })
                add(BarAction(Icons.Filled.Refresh, "Actualiser") { reloadKey++ })
            },
        )
        Row(
            Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm).fillMaxWidth().clip(RoundedCornerShape(Radius.md)).background(colors.surfaceAlt).padding(Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Icon(Icons.Outlined.Info, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
            val s = if (restored > 1) "s" else ""
            Text(
                if (restored > 0) "$restored conversation$s restaurée$s : de retour dans la liste."
                else "Les mails supprimés restent environ 30 jours dans la corbeille de votre messagerie, puis sont effacés.",
                style = Type.caption, color = colors.textSecondary, modifier = Modifier.weight(1f),
            )
        }
        error?.let { Text(it, style = Type.caption, color = colors.danger, modifier = Modifier.padding(horizontal = Spacing.lg)) }
        when {
            list == null || busy == "empty" -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.primary) }
            list.isEmpty() -> EmptyState(Icons.Outlined.DeleteOutline, "La corbeille est vide", "Les mails que vous supprimez apparaissent ici et peuvent être restaurés.", Modifier.fillMaxSize())
            else -> LazyColumn(Modifier.clipScroll().weight(1f)) {
                itemsIndexed(list, key = { _, it -> it.key }) { _, item ->
                    val count = item.items.size
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Avatar(item.displayName, 46.dp, mail.photoFor(item.senderAddress), badge = if (count > 1) count else 0)
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(item.displayName, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                                Text(trashDate(item.receivedAt), style = Type.caption, color = colors.textSecondary)
                            }
                            Text(item.subject.ifEmpty { "Sans objet" }, style = Type.body, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                (if (multipleAccounts) "${item.accountAddress} · " else "") + (if (count > 1) "$count messages · " else "") + item.preview,
                                style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.chip).clickable(enabled = busy == null) {
                                scope.launch {
                                    busy = item.key
                                    runCatching { withContext(Dispatchers.IO) { mail.restoreTrashConversation(item) } }
                                        .onSuccess {
                                            items = items?.filter { it.key != item.key }
                                            restored++
                                            // The restored mail comes back with the next sync.
                                            launch { runCatching { mail.syncAll() } }
                                        }
                                        .onFailure { error = it.message ?: it.toString() }
                                    busy = null
                                }
                            }.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (busy == item.key) CircularProgressIndicator(Modifier.size(18.dp), color = colors.primary, strokeWidth = 2.dp)
                            else {
                                Icon(Icons.Filled.RestoreFromTrash, null, tint = colors.primary, modifier = Modifier.size(18.dp))
                                Text("Restaurer", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.primary)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Newsletters and promotional senders (they carry a List-Unsubscribe header),
 * most frequent first, each with a one-tap « Se désabonner ».
 */
@Composable
fun SubscriptionsScreen() {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var list by remember { mutableStateOf<List<Subscription>?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    val now = remember(reloadKey) { System.currentTimeMillis() }
    LaunchedEffect(reloadKey) { list = runCatching { mail.listSubscriptions() }.getOrDefault(emptyList()) }

    val unsubscribe = { s: Subscription ->
        scope.launch {
            busy = s.sender.address
            try {
                when (val result = mail.unsubscribe(s.sender)) {
                    is UnsubscribeResult.Failed -> { ui.showAlert("Désabonnement impossible", "Cet expéditeur ne propose pas de désabonnement."); return@launch }
                    is UnsubscribeResult.Open -> openLink(context, result.url)
                    is UnsubscribeResult.Done -> Unit
                }
                ui.showAlert(
                    "Désabonné", "Archiver aussi les mails de ${s.sender.name.ifEmpty { s.sender.address }} ?",
                    listOf(AlertButton("Garder", cancel = true), AlertButton("Archiver") { mail.archiveSender(s.sender.address) }),
                )
                reloadKey++
            } finally { busy = null }
        }
        Unit
    }
    val items = list.orEmpty()
    val active = items.count { !it.unsubscribed }
    Column(Modifier.fillMaxSize().background(colors.background).statusBarsPadding().navigationBarsPadding()) {
        AppBar(
            "Abonnements",
            subtitle = if (items.isNotEmpty()) "$active actif${if (active > 1) "s" else ""} · ${items.size} expéditeur${if (items.size > 1) "s" else ""}" else null,
            onBack = { nav.back() },
        )
        when {
            list == null -> Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                CircularProgressIndicator(color = colors.primary)
                Text("Recherche des newsletters…", style = Type.caption, color = colors.textSecondary)
            }
            items.isEmpty() -> EmptyState(Icons.Filled.Unsubscribe, "Aucun abonnement détecté", "Les newsletters apparaîtront ici dès qu’elles arrivent.", Modifier.fillMaxSize())
            else -> LazyColumn(Modifier.clipScroll().weight(1f)) {
                item {
                    Text(
                        "Newsletters et envois publicitaires détectés dans vos mails. Le désabonnement se fait en un appui quand l’expéditeur le permet.",
                        style = Type.caption, color = colors.textSecondary, modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    )
                }
                itemsIndexed(items, key = { _, it -> it.sender.address }) { index, s ->
                    if (index > 0) Divider(inset = Spacing.lg + 44.dp + Spacing.md)
                    Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        Avatar(s.sender.name.ifEmpty { s.sender.address }, 44.dp, mail.photoFor(s.sender.address))
                        Column(Modifier.weight(1f)) {
                            Text(s.sender.name.ifEmpty { s.sender.address }, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("${s.sender.count} mail${if (s.sender.count > 1) "s" else ""} · dernier : ${formatThreadTime(s.sender.lastAt, now)}", style = Type.caption, color = colors.textSecondary, maxLines = 1)
                        }
                        when {
                            s.unsubscribed -> Row(
                                Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.surfaceAlt).padding(horizontal = Spacing.md, vertical = Spacing.sm),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.Filled.Check, null, tint = colors.success, modifier = Modifier.size(16.dp))
                                Text("Désabonné", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.success)
                            }
                            busy == s.sender.address -> CircularProgressIndicator(Modifier.size(22.dp), color = colors.primary, strokeWidth = 2.dp)
                            else -> Text(
                                "Se désabonner", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.danger,
                                modifier = Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.dangerContainer).clickable { unsubscribe(s) }.padding(horizontal = Spacing.md, vertical = Spacing.sm),
                            )
                        }
                    }
                }
            }
        }
    }
}
