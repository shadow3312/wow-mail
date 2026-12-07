package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import androidx.biometric.BiometricManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.BrightnessAuto
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Contrast
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.HideImage
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Sensors
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NotificationsNone
import androidx.compose.material.icons.filled.NotificationsOff
import androidx.compose.material.icons.filled.OfflinePin
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.SignalCellularAlt
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Unsubscribe
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import work.flamme.wouahmail.WouahApp
import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.NotificationContentMode
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.RealtimeMode
import work.flamme.wouahmail.core.RuleAction
import work.flamme.wouahmail.core.RuleMatchType
import work.flamme.wouahmail.core.SyncStatus
import work.flamme.wouahmail.core.ThemePreference
import work.flamme.wouahmail.core.formatFileSize
import work.flamme.wouahmail.ui.AlertButton
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.Sheet
import work.flamme.wouahmail.ui.rememberPermissions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.AvatarTintsDark
import work.flamme.wouahmail.ui.theme.AvatarTintsLight
import work.flamme.wouahmail.ui.theme.FontSize
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

enum class Tone { INDIGO, GREEN, ORANGE, ROSE, VIOLET, BLUE, OLIVE, GRAY }

data class Choice<T>(val value: T, val label: String, val description: String? = null, val icon: ImageVector? = null, val short: String = label)

private val CONTENT_MODES = listOf(
    Choice(NotificationContentMode.FULL, "Complet", "Expéditeur, objet et début du message", Icons.AutoMirrored.Filled.Notes),
    Choice(NotificationContentMode.SENDER, "Expéditeur seul", "Sans l’objet ni le texte", Icons.Filled.PersonOutline),
    Choice(NotificationContentMode.HIDDEN, "Masqué", "« Nouveau message » uniquement", Icons.Filled.VisibilityOff),
)
private val THEMES = listOf(
    Choice(ThemePreference.SYSTEM, "Système", "Suit le réglage du téléphone", Icons.Filled.BrightnessAuto),
    Choice(ThemePreference.LIGHT, "Clair", icon = Icons.Filled.LightMode),
    Choice(ThemePreference.DARK, "Sombre", icon = Icons.Filled.DarkMode),
)
private val AUTO_PREVIEW = listOf(Choice(0.0, "Jamais", short = "Jamais"), Choice(3.0, "Jusqu’à 3 Mo", short = "≤ 3 Mo"), Choice(10.0, "Jusqu’à 10 Mo", short = "≤ 10 Mo"))
private val CELLULAR_CONFIRM = listOf(Choice(0.0, "Ne jamais demander", short = "Jamais"), Choice(5.0, "Au-delà de 5 Mo", short = "> 5 Mo"), Choice(10.0, "Au-delà de 10 Mo", short = "> 10 Mo"))

private fun describeRule(rule: NotificationRule): String {
    val target = rule.matchValue.ifEmpty { "Tous les expéditeurs" }
    return when (rule.matchType) {
        RuleMatchType.SENDER -> "Expéditeur : $target"
        RuleMatchType.DOMAIN -> "Domaine : $target"
        RuleMatchType.SUBJECT -> "Objet contient : $target"
        RuleMatchType.VIP -> "VIP : $target"
        RuleMatchType.ALL -> target
    }
}

private fun providerLabel(provider: String) = when (provider) {
    "gmail" -> "Gmail"
    "imap" -> "IMAP"
    else -> provider.replaceFirstChar { it.uppercase() }
}

/** Settings row: tinted icon tile, label and description, then a value, a switch or a chevron. */
@Composable
fun SettingRow(
    icon: ImageVector,
    label: String,
    tone: Tone = Tone.INDIGO,
    description: String? = null,
    detail: String? = null,
    detailColor: Color? = null,
    value: Boolean? = null,
    onValueChange: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
) {
    val tint = (if (colors.isDark) AvatarTintsDark else AvatarTintsLight)[tone.ordinal]
    val action = onClick ?: if (value != null && onValueChange != null) ({ onValueChange(!value) }) else null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).let { if (action != null) it.clickable(onClick = action) else it }
            .alpha(if (value != null && onValueChange == null) 0.55f else 1f)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md + 2.dp),
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(tint.bg), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint.fg, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(label, fontSize = FontSize.md, lineHeight = 21.sp, color = colors.text)
            if (description != null) Text(description, style = Type.caption.copy(lineHeight = 18.sp), color = colors.textSecondary)
        }
        if (detail != null) Text(detail, style = Type.caption, color = detailColor ?: colors.textSecondary, textAlign = TextAlign.End, modifier = Modifier.widthIn(max = 140.dp))
        if (value != null) {
            Switch(
                value, onCheckedChange = onValueChange, enabled = onValueChange != null,
                colors = SwitchDefaults.colors(checkedTrackColor = colors.primary, checkedThumbColor = colors.onPrimary, uncheckedTrackColor = colors.surfaceAlt, uncheckedBorderColor = colors.border),
            )
        } else if (onClick != null) {
            Icon(Icons.Filled.ChevronRight, null, tint = colors.textMuted, modifier = Modifier.size(20.dp))
        }
    }
}

/** A titled card of rows (iOS / One UI grouped settings). */
@Composable
fun SettingsGroup(title: String? = null, footer: String? = null, rows: List<@Composable () -> Unit>) {
    Column(Modifier.padding(horizontal = Spacing.lg).padding(top = Spacing.xl)) {
        if (title != null) Text(title.uppercase(), fontSize = 12.sp, letterSpacing = 0.8.sp, fontWeight = FontWeight.SemiBold, color = colors.textSecondary, modifier = Modifier.padding(horizontal = Spacing.xs).padding(bottom = Spacing.sm))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).border(0.5.dp, colors.separator, RoundedCornerShape(Radius.lg)).background(colors.card)) {
            rows.forEachIndexed { i, row ->
                if (i > 0) Box(Modifier.padding(start = Spacing.lg + 32.dp + Spacing.md + 2.dp).fillMaxWidth().heightIn(min = 0.5.dp, max = 0.5.dp).background(colors.separator))
                row()
            }
        }
        if (footer != null) Text(footer, style = Type.caption.copy(lineHeight = 18.sp), color = colors.textSecondary, modifier = Modifier.padding(horizontal = Spacing.xs).padding(top = Spacing.sm))
    }
}

/** Choice sheet with the current value ticked. */
@Composable
fun <T> ChoiceSheet(title: String, options: List<Choice<T>>, current: T, onPick: (T) -> Unit, onClose: () -> Unit) {
    Sheet(title = title, onClose = onClose) { dismiss ->
        Column {
            options.forEach { o ->
                val selected = o.value == current
                Row(
                    Modifier.fillMaxWidth().clickable { dismiss { onPick(o.value) } }.padding(horizontal = Spacing.xl, vertical = Spacing.md),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    if (o.icon != null) Icon(o.icon, null, tint = if (selected) colors.primary else colors.textSecondary, modifier = Modifier.size(22.dp))
                    Column(Modifier.weight(1f)) {
                        Text(o.label, style = if (selected) Type.bodySemibold else Type.body, color = colors.text)
                        if (o.description != null) Text(o.description, style = Type.caption, color = colors.textSecondary)
                    }
                    if (selected) Icon(Icons.Filled.Check, null, tint = colors.primary, modifier = Modifier.size(22.dp))
                }
            }
        }
    }
}

private class PendingChoice<T>(val title: String, val options: List<Choice<T>>, val current: T, val onPick: (T) -> Unit)

private data class SettingsData(val accounts: List<Account> = emptyList(), val rules: List<NotificationRule> = emptyList(), val cacheBytes: Long = 0)

@Composable
fun SettingsScreen() {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val ui = LocalUi.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by mail.settings.collectAsStateCompat()
    var cacheReset by remember { mutableLongStateOf(0) }
    val data by rememberQuery(SettingsData(), cacheReset) { m -> SettingsData(m.listAccounts(), m.listRules(), m.attachmentCacheSize() + m.avatars.sizeBytes()) }
    var choice by remember { mutableStateOf<PendingChoice<*>?>(null) }
    var signingOut by remember { mutableStateOf<String?>(null) }
    var rulesVersion by remember { mutableLongStateOf(0) }
    val rules by rememberQuery(emptyList<NotificationRule>(), rulesVersion) { m -> m.listRules() }
    val permissions = rememberPermissions(settings.realtimeMode == RealtimeMode.IDLE)
    val biometrics = remember {
        runCatching { BiometricManager.from(context).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS }.getOrDefault(false)
    }
    val update = { transform: (work.flamme.wouahmail.core.AppSettings) -> work.flamme.wouahmail.core.AppSettings ->
        scope.launch {
            withContext(Dispatchers.IO) { mail.updateSettings(transform) }
            WouahApp.instance.applyBackgroundMode()
        }
        Unit
    }
    fun <T> choose(title: String, options: List<Choice<T>>, current: T, onPick: (T) -> Unit) { choice = PendingChoice(title, options, current, onPick) }

    val confirmSignOut = { account: Account ->
        ui.showAlert(
            "Se déconnecter",
            "Déconnecter ${account.emailAddress} ? Le mot de passe est effacé et ses mails sont supprimés de ce téléphone (ils restent sur le serveur).",
            listOf(
                AlertButton("Annuler", cancel = true),
                AlertButton("Se déconnecter", destructive = true) {
                    scope.launch {
                        signingOut = account.emailAddress
                        val ok = runCatching { withTimeoutOrNull(8000) { mail.signOutAccount(account.id) } }.isSuccess
                        WouahApp.instance.applyBackgroundMode()
                        signingOut = null
                        if (!ok) ui.toast("La déconnexion a échoué, réessayez.")
                        else nav.replaceAll(Route.Tabs())
                    }
                },
            ),
        )
    }
    val primary = data.accounts.firstOrNull()
    val realtimeOn = settings.realtimeMode == RealtimeMode.IDLE

    Box(Modifier.fillMaxSize().background(colors.groupedBackground)) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            AppBar("Paramètres", onBack = { nav.back() }, background = colors.groupedBackground)
            Column(Modifier.clipScroll().verticalScroll(rememberScrollState()).padding(bottom = Spacing.xxl)) {
                // Profile card: the main account.
                Row(
                    Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.sm).fillMaxWidth().clip(RoundedCornerShape(Radius.lg))
                        .border(0.5.dp, colors.separator, RoundedCornerShape(Radius.lg)).background(colors.card).clickable { nav.push(Route.Login) }.padding(Spacing.lg),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                ) {
                    Avatar(primary?.displayName?.ifEmpty { null } ?: primary?.emailAddress ?: "Wouah Mail", 56.dp, mail.photoFor(primary?.emailAddress))
                    Column(Modifier.weight(1f)) {
                        Text(primary?.let { it.displayName.ifEmpty { it.emailAddress } } ?: "Aucun compte", style = Type.bodySemibold.copy(fontSize = 17.sp), color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            when { primary == null -> "Touchez pour ajouter un compte"; data.accounts.size > 1 -> "${primary.emailAddress} · +${data.accounts.size - 1} compte(s)"; else -> primary.emailAddress },
                            style = Type.caption, color = colors.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Icon(Icons.Filled.ChevronRight, null, tint = colors.textMuted, modifier = Modifier.size(22.dp))
                }

                SettingsGroup("Comptes", rows = data.accounts.map { a ->
                    @Composable {
                        Row(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            Avatar(a.emailAddress, 40.dp, mail.photoFor(a.emailAddress))
                            Column(Modifier.weight(1f)) {
                                Text(a.emailAddress, style = Type.bodySemibold, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${providerLabel(a.provider)} · ${if (a.syncStatus == SyncStatus.ERROR) "erreur de synchronisation" else "synchronisé"}", style = Type.caption, color = if (a.syncStatus == SyncStatus.ERROR) colors.danger else colors.textSecondary)
                            }
                            Icon(Icons.AutoMirrored.Filled.Logout, "Se déconnecter", tint = colors.danger, modifier = Modifier.clip(RoundedCornerShape(Radius.pill)).clickable { confirmSignOut(a) }.padding(Spacing.sm).size(22.dp))
                        }
                    }
                } + listOf<@Composable () -> Unit>({ SettingRow(Icons.Filled.PersonAddAlt, "Ajouter un compte", description = "Gmail, Yahoo, Orange, iCloud ou IMAP") { nav.push(Route.Login) } }))

                SettingsGroup(
                    "Autorisations",
                    footer = if (permissions.missingVital) "Une autorisation essentielle manque : des mails peuvent arriver en retard ou sans notification."
                    else "Wouah Mail a tout ce qu’il faut pour vous prévenir à l’arrivée d’un mail.",
                    rows = permissions.states.map { s ->
                        @Composable {
                            SettingRow(
                                s.icon, s.label, tone = if (s.granted) Tone.GREEN else if (s.vital) Tone.ROSE else Tone.GRAY, description = s.description,
                                detail = if (s.granted) "Accordée" else "Non accordée",
                                detailColor = if (s.granted) colors.success else if (s.vital) colors.danger else null,
                                onClick = if (s.granted) null else ({ permissions.request(s.id) }),
                            )
                        }
                    },
                )

                SettingsGroup("Affichage", rows = listOf(
                    { SettingRow(Icons.Filled.Contrast, "Thème", Tone.VIOLET, detail = THEMES.first { it.value == settings.theme }.label) { choose("Thème", THEMES, settings.theme) { v -> update { it.copy(theme = v) } } } },
                    { SettingRow(Icons.Filled.Inventory2, "Discussions archivées", Tone.GRAY) { nav.push(Route.Archived) } },
                    { SettingRow(Icons.Outlined.DeleteOutline, "Corbeille", Tone.ROSE, description = "Restaurer un mail supprimé") { nav.push(Route.Trash) } },
                ))

                SettingsGroup(
                    "Notifications",
                    footer = if (!realtimeOn) "Désactivées · les mails sont relevés environ toutes les 15 min, quand Android le permet"
                    else "Le mail sonne dès son arrivée (connexion permanente, petite notification fixe)",
                    rows = listOf(
                        { SettingRow(Icons.Filled.Bolt, "Notifications instantanées", Tone.ORANGE, value = realtimeOn, onValueChange = { on -> update { it.copy(realtimeMode = if (on) RealtimeMode.IDLE else RealtimeMode.OFF) } }) },
                        { SettingRow(Icons.Filled.NotificationsNone, "Contenu affiché", detail = CONTENT_MODES.first { it.value == settings.contentMode }.label) { choose("Contenu des notifications", CONTENT_MODES, settings.contentMode) { v -> update { it.copy(contentMode = v) } } } },
                        { SettingRow(Icons.AutoMirrored.Filled.VolumeUp, "Tester la notification", Tone.BLUE) { mail.notifier.presentTest("default") } },
                        { RealtimeStatusRow(realtimeOn, data.accounts.size, canNotify = mail.notifier.canNotify()) },
                        { SettingRow(Icons.Filled.Tune, "Réception en arrière-plan", Tone.GRAY) { nav.push(Route.Onboarding) } },
                    ),
                )

                SettingsGroup("Sonneries par expéditeur", rows = rules.map { r ->
                    @Composable {
                        SettingRow(
                            if (r.action == RuleAction.NOTIFY) Icons.Filled.MusicNote else Icons.Filled.NotificationsOff, describeRule(r),
                            tone = if (r.action == RuleAction.NOTIFY) Tone.GREEN else Tone.GRAY,
                            description = if (r.action == RuleAction.NOTIFY) "Sonnerie dédiée" else "Silencieux",
                            value = r.enabled, onValueChange = { on -> mail.setRuleEnabled(r.id, on); rulesVersion++ },
                            onClick = { nav.push(Route.RuleEdit(r.id)) },
                        )
                    }
                } + listOf<@Composable () -> Unit>({ SettingRow(Icons.Filled.Add, "Nouvelle règle", Tone.GREEN, description = "Une sonnerie pour un expéditeur ou un domaine") { nav.push(Route.RuleEdit(null)) } }))

                SettingsGroup(
                    "Newsletters et spam",
                    footer = "Les mails classés spam par votre messagerie portent un badge et se retrouvent sous le filtre « Spam ».",
                    rows = listOf({ SettingRow(Icons.Filled.Unsubscribe, "Abonnements", Tone.OLIVE, description = "Se désabonner en un appui") { nav.push(Route.Subscriptions) } }),
                )

                SettingsGroup("Pièces jointes et stockage", rows = listOf(
                    { SettingRow(Icons.Filled.Image, "Aperçu des images", Tone.BLUE, detail = AUTO_PREVIEW.firstOrNull { it.value == settings.autoPreviewMaxMb }?.short ?: "${settings.autoPreviewMaxMb} Mo") {
                        choose("Aperçu automatique des images", AUTO_PREVIEW, settings.autoPreviewMaxMb) { v -> update { it.copy(autoPreviewMaxMb = v) } }
                    } },
                    { SettingRow(Icons.Filled.SignalCellularAlt, "Alerte données mobiles", Tone.GREEN, detail = CELLULAR_CONFIRM.firstOrNull { it.value == settings.cellularConfirmMb }?.short ?: "${settings.cellularConfirmMb} Mo") {
                        choose("Confirmer en données mobiles", CELLULAR_CONFIRM, settings.cellularConfirmMb) { v -> update { it.copy(cellularConfirmMb = v) } }
                    } },
                    { SettingRow(Icons.Filled.OfflinePin, "Favoris hors ligne", description = "Télécharge les pièces jointes des mails étoilés", value = settings.offlineStarredAttachments, onValueChange = { on ->
                        update { it.copy(offlineStarredAttachments = on) }
                        if (on) WouahApp.instance.scope.launch { runCatching { mail.downloadStarredAttachments() }; cacheReset++ }
                    }) },
                    { SettingRow(Icons.Filled.CleaningServices, "Vider le cache", Tone.ORANGE, detail = formatFileSize(data.cacheBytes)) {
                        ui.confirmDestructive("Vider le cache ?", "Les fichiers seront retéléchargés si besoin.", "Vider") {
                            scope.launch { withContext(Dispatchers.IO) { mail.clearAttachmentCache(); mail.avatars.clear() }; cacheReset++ }
                        }
                    } },
                ))

                SettingsGroup("Confidentialité et sécurité", rows = listOf(
                    { SettingRow(Icons.Filled.Face, "Logos et photos publiques", Tone.BLUE, description = "Gravatar, logos des marques et des sites des expéditeurs", value = settings.publicAvatars, onValueChange = { on ->
                        update { it.copy(publicAvatars = on) }
                        if (!on) scope.launch(Dispatchers.IO) { mail.avatars.clear() }
                    }) },
                    { SettingRow(Icons.Filled.HideImage, "Bloquer les images distantes", Tone.VIOLET, description = "Évite les pixels espions", value = settings.blockRemoteImages, onValueChange = { on -> update { it.copy(blockRemoteImages = on) } }) },
                    { SettingRow(
                        Icons.Filled.Fingerprint, "Verrouillage biométrique", Tone.ROSE,
                        description = if (biometrics) "Empreinte ou visage à l’ouverture" else "Aucune biométrie configurée sur cet appareil",
                        value = settings.biometricLock, onValueChange = if (biometrics) ({ on -> update { it.copy(biometricLock = on) } }) else null,
                    ) },
                ))

                Column(Modifier.fillMaxWidth().padding(top = Spacing.xxl, start = Spacing.xl, end = Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Wouah Mail", style = Type.bodySemibold, color = colors.textSecondary)
                    val version = remember { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "2.0.0" }
                    Text("Version $version · Vos mails restent chez votre fournisseur, sans serveur intermédiaire.", style = Type.caption, color = colors.textMuted, textAlign = TextAlign.Center)
                }
            }
        }
        signingOut?.let { address ->
            Box(Modifier.fillMaxSize().background(colors.scrim).clickable(enabled = true) {}, contentAlignment = Alignment.Center) {
                Column(Modifier.clip(RoundedCornerShape(Radius.lg)).background(colors.surface).padding(Spacing.xl), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    CircularProgressIndicator(color = colors.primary)
                    Text("Déconnexion…", style = Type.bodySemibold, color = colors.text)
                    Text(address, style = Type.caption, color = colors.textSecondary, maxLines = 1)
                }
            }
        }
    }
    @Suppress("UNCHECKED_CAST")
    (choice as PendingChoice<Any?>?)?.let { c -> ChoiceSheet(c.title, c.options, c.current, c.onPick) { choice = null } }
}

@Composable
private fun <T> kotlinx.coroutines.flow.StateFlow<T>.collectAsStateCompat() = this.collectAsState()

/** « Temps réel : connecté depuis 14:02 », with the details and the journal on tap. */
@Composable
private fun RealtimeStatusRow(enabled: Boolean, accounts: Int, canNotify: Boolean) {
    val ui = work.flamme.wouahmail.ui.LocalUi.current
    val context = LocalContext.current
    // Refreshed every few seconds while the settings are open.
    var tick by remember { mutableLongStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(Unit) { while (true) { kotlinx.coroutines.delay(3000); tick++ } }
    val status = work.flamme.wouahmail.mail.PushStatus
    val clock = java.text.SimpleDateFormat("HH:mm", java.util.Locale.FRANCE)
    fun at(t: Long?) = t?.let { clock.format(java.util.Date(it)) } ?: "jamais"
    @Suppress("UNUSED_EXPRESSION") tick
    val connected = status.connectedSince.size
    val (detail, problem) = when {
        !canNotify -> "Notifications bloquées" to true
        !enabled -> "Désactivé" to false
        !status.serviceRunning -> "Service arrêté" to true
        connected == 0 -> "Connexion en cours…" to true
        connected < accounts -> "$connected compte(s) sur $accounts" to true
        else -> "Connecté depuis ${at(status.connectedSince.values.minOrNull())}" to false
    }
    SettingRow(Icons.Filled.Sensors, "État du temps réel", if (problem) Tone.ROSE else Tone.GREEN, detail = detail) {
        val lines = buildList {
            add(if (canNotify) "Notifications autorisées par Android." else "Android bloque les notifications de Wouah Mail : autorisez-les dans les réglages du téléphone.")
            add(if (status.serviceRunning) "Service temps réel actif." else "Service temps réel arrêté.")
            add("Comptes à l’écoute : $connected sur $accounts.")
            add("Dernier mail annoncé : ${at(status.lastAnnouncedAt)}.")
            add("Dernière notification : ${at(status.lastNotificationAt)}.")
            add("Un mail que vous vous envoyez à vous-même ne sonne pas.")
        }
        ui.showAlert("Temps réel", lines.joinToString("\n"), listOf(
            work.flamme.wouahmail.ui.AlertButton("Fermer", cancel = true),
            work.flamme.wouahmail.ui.AlertButton("Partager le journal") {
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                    .putExtra(android.content.Intent.EXTRA_SUBJECT, "Journal Wouah Mail")
                    .putExtra(android.content.Intent.EXTRA_TEXT, (lines + listOf("", "--- Journal ---", work.flamme.wouahmail.CrashLog.journal())).joinToString("\n"))
                runCatching { context.startActivity(android.content.Intent.createChooser(send, "Partager le journal").addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
            },
        ))
    }
}

