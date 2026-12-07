package work.flamme.wouahmail.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.MailboxId
import work.flamme.wouahmail.mail.MailService
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/** Every screen of the app (port of the expo-router routes). */
sealed class Route {
    data object Welcome : Route()
    data object Onboarding : Route()
    data object Login : Route()
    data class ImapLogin(val presetId: String?) : Route()
    data class Tabs(val tab: ConversationTab = ConversationTab.DISCUSSIONS) : Route()
    data object Archived : Route()
    data class Mailbox(val id: MailboxId) : Route()
    data class Thread(val id: String, val name: String = "", val address: String = "") : Route()
    data class Compose(
        val accountId: String? = null,
        val to: String = "",
        val subject: String = "",
        val body: String = "",
        val forwardOf: String? = null,
        val draftId: String? = null,
    ) : Route()
    data object Search : Route()
    data object Trash : Route()
    data object Settings : Route()
    data class RuleEdit(val ruleId: String?, val prefillSender: String? = null) : Route()
    data object Subscriptions : Route()
    data class Contact(val address: String, val name: String = "") : Route()
    data class Files(val threadId: String? = null) : Route()
}

class Navigator(start: Route) {
    val stack = mutableStateListOf(start)
    val current get() = stack.last()
    fun push(route: Route) { stack.add(route) }
    fun back(): Boolean = if (stack.size > 1) { stack.removeAt(stack.lastIndex); true } else false
    fun replaceAll(route: Route) { stack.clear(); stack.add(route) }
    fun replace(route: Route) { stack[stack.lastIndex] = route }
}

data class AlertButton(val text: String, val destructive: Boolean = false, val cancel: Boolean = false, val onClick: () -> Unit = {})
data class AlertSpec(val title: String, val message: String?, val buttons: List<AlertButton>)

/** App-wide transient UI: alert dialogs and toasts. */
class UiState {
    val alert = mutableStateOf<AlertSpec?>(null)
    val toast = mutableStateOf<String?>(null)
    val undo = mutableStateOf<Pair<String, () -> Unit>?>(null)

    fun showAlert(title: String, message: String? = null, buttons: List<AlertButton> = listOf(AlertButton("OK"))) {
        alert.value = AlertSpec(title, message, buttons)
    }

    fun toast(text: String) { toast.value = text }
    fun confirmDestructive(title: String, message: String?, action: String, onConfirm: () -> Unit) =
        showAlert(title, message, listOf(AlertButton("Annuler", cancel = true), AlertButton(action, destructive = true, onClick = onConfirm)))
}

val LocalNav = staticCompositionLocalOf<Navigator> { error("no navigator") }
val LocalMail = staticCompositionLocalOf<MailService> { error("no mail service") }
val LocalUi = staticCompositionLocalOf<UiState> { error("no ui state") }

/**
 * Data loaded off the main thread, reloaded whenever stored mail changes
 * (MailService.version) or one of [keys] changes.
 */
/** Test hook: queries resolve before the first frame (screenshots). */
object SyncQueries { @Volatile var enabled = false }

@Composable
fun <T> rememberQuery(initial: T, vararg keys: Any?, load: suspend (MailService) -> T): State<T> {
    val mail = LocalMail.current
    val version by mail.version.collectAsState()
    // Screenshot tests load synchronously so the first frame already has data.
    val state = remember { mutableStateOf(if (SyncQueries.enabled) kotlinx.coroutines.runBlocking { runCatching { load(mail) }.getOrElse { initial } } else initial) }
    LaunchedEffect(version, *keys) {
        state.value = withContext(Dispatchers.IO) { runCatching { load(mail) }.getOrElse { state.value } }
    }
    return state
}

/** Last result of each cached query, kept while the app lives. */
private val queryCache = java.util.concurrent.ConcurrentHashMap<String, Any>()

/**
 * Like [rememberQuery], but the screen comes back with its last result at once
 * (back from a conversation): the list keeps its length and scroll position.
 */
@Suppress("UNCHECKED_CAST")
@Composable
fun <T : Any> rememberCachedQuery(cacheKey: String, initial: T, vararg keys: Any?, load: suspend (MailService) -> T): State<T> {
    val mail = LocalMail.current
    val version by mail.version.collectAsState()
    val state = remember {
        val cached = queryCache[cacheKey] as T?
        mutableStateOf(cached ?: if (SyncQueries.enabled) kotlinx.coroutines.runBlocking { runCatching { load(mail) }.getOrElse { initial } } else initial)
    }
    // Another filter: show its cached result if any, otherwise keep the current
    // rows until the new ones are loaded (an empty frame would reset the scroll).
    remember(cacheKey) { (queryCache[cacheKey] as T?)?.let { state.value = it }; cacheKey }
    LaunchedEffect(version, cacheKey, *keys) {
        val fresh = withContext(Dispatchers.IO) { runCatching { load(mail) }.getOrNull() }
        if (fresh != null) { state.value = fresh; queryCache[cacheKey] = fresh }
    }
    return state
}

@Composable
fun AlertHost(ui: UiState) {
    val spec = ui.alert.value ?: return
    val dismiss = { ui.alert.value = null }
    val cancel = spec.buttons.firstOrNull { it.cancel }
    val confirm = spec.buttons.lastOrNull { !it.cancel } ?: spec.buttons.last()
    AlertDialog(
        onDismissRequest = { dismiss(); cancel?.onClick?.invoke() },
        containerColor = colors.surface,
        title = { Text(spec.title, style = Type.subtitle, color = colors.text) },
        text = spec.message?.let { { Text(it, style = Type.body, color = colors.textSecondary) } },
        confirmButton = {
            Row {
                spec.buttons.filter { it !== cancel && it !== confirm }.forEach { b ->
                    TextButton(onClick = { dismiss(); b.onClick() }) { Text(b.text, color = if (b.destructive) colors.danger else colors.primary) }
                }
                TextButton(onClick = { dismiss(); confirm.onClick() }) {
                    Text(confirm.text, color = if (confirm.destructive) colors.danger else colors.primary, style = Type.bodySemibold)
                }
            }
        },
        dismissButton = cancel?.let { c -> { TextButton(onClick = { dismiss(); c.onClick() }) { Text(c.text, color = colors.textSecondary) } } },
    )
}

/** Toast / undo snackbar at the bottom of the screen. */
@Composable
fun ToastHost(ui: UiState, modifier: Modifier = Modifier) {
    val text = ui.toast.value
    LaunchedEffect(text) { if (text != null) { delay(3000); ui.toast.value = null } }
    val undo = ui.undo.value
    LaunchedEffect(undo) { if (undo != null) { delay(5000); ui.undo.value = null } }
    val message = undo?.first ?: text ?: return
    Box(modifier.fillMaxWidth().padding(Spacing.lg), contentAlignment = Alignment.BottomCenter) {
        Row(
            Modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(colors.inverseSurface)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(message, color = colors.onInverseSurface, style = Type.body, modifier = Modifier.weight(1f))
            if (undo != null) {
                Text("Annuler", color = colors.inversePrimary, style = Type.bodySemibold,
                    modifier = Modifier.clickable { ui.undo.value = null; undo.second() }.padding(start = Spacing.md))
            }
        }
    }
}

data class MenuItem(val label: String, val destructive: Boolean = false, val alert: String? = null, val onClick: () -> Unit)

/** Overflow (⋮) menu. */
@Composable
fun PopupMenu(expanded: MutableState<Boolean>, items: List<MenuItem>, header: (@Composable (close: () -> Unit) -> Unit)? = null) {
    DropdownMenu(expanded = expanded.value, onDismissRequest = { expanded.value = false }, offset = DpOffset((-8).dp, 0.dp), containerColor = colors.surface) {
        header?.invoke { expanded.value = false }
        items.forEach { item ->
            Column(
                Modifier.widthIn(min = 200.dp).clickable { expanded.value = false; item.onClick() }.padding(horizontal = Spacing.lg, vertical = Spacing.md),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    Text(item.label, style = Type.body, color = if (item.destructive) colors.danger else colors.text)
                    if (item.alert != null) Box(Modifier.size(8.dp).clip(CircleShape).background(colors.danger))
                }
                if (item.alert != null) Text(item.alert, style = Type.caption, color = colors.danger)
            }
        }
        Spacer(Modifier.size(1.dp))
    }
}
