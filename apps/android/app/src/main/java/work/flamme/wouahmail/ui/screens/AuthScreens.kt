package work.flamme.wouahmail.ui.screens

import work.flamme.wouahmail.ui.components.clipScroll

import work.flamme.wouahmail.core.GmailHelp
import work.flamme.wouahmail.core.fullText

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import work.flamme.wouahmail.ui.components.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import work.flamme.wouahmail.WouahApp
import work.flamme.wouahmail.core.RealtimeMode
import work.flamme.wouahmail.mail.COMING_SOON_SERVICES
import work.flamme.wouahmail.mail.ImapAccountConfig
import work.flamme.wouahmail.mail.MAIL_SERVICES
import work.flamme.wouahmail.mail.MailError
import work.flamme.wouahmail.mail.MailServicePreset
import work.flamme.wouahmail.mail.Security
import work.flamme.wouahmail.mail.ServerSettings
import work.flamme.wouahmail.mail.discoverSettings
import work.flamme.wouahmail.mail.isMicrosoftAddress
import work.flamme.wouahmail.mail.presetById
import work.flamme.wouahmail.mail.presetForAddress
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.PermissionList
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.components.AppBar
import work.flamme.wouahmail.ui.components.AppButton
import work.flamme.wouahmail.ui.components.Avatar
import work.flamme.wouahmail.ui.components.Card
import work.flamme.wouahmail.ui.components.Divider
import work.flamme.wouahmail.ui.components.Field
import work.flamme.wouahmail.ui.components.Notice
import work.flamme.wouahmail.ui.components.ServiceLogo
import work.flamme.wouahmail.ui.components.TextInput
import work.flamme.wouahmail.ui.openLink
import work.flamme.wouahmail.ui.rememberPermissions
import work.flamme.wouahmail.ui.rememberQuery
import work.flamme.wouahmail.ui.theme.Radius
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.colors

/** First launch: why notifications and an unrestricted battery matter, asked before the inbox. */
@Composable
fun WelcomeScreen() {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val settings by mail.settings.collectAsState()
    val p = rememberPermissions(settings.realtimeMode == RealtimeMode.IDLE)
    Column(Modifier.fillMaxSize().background(colors.groupedBackground).windowInsetsPadding(WindowInsets.systemBars)) {
        Column(Modifier.weight(1f).clipScroll().verticalScroll(rememberScrollState()).padding(Spacing.xl).padding(top = Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Box(Modifier.align(Alignment.CenterHorizontally).size(80.dp).clip(RoundedCornerShape(26.dp)).background(colors.primaryContainer), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.MarkEmailUnread, null, tint = colors.primary, modifier = Modifier.size(40.dp))
            }
            Text("Bienvenue sur Wouah Mail", Modifier.fillMaxWidth(), fontSize = 26.sp, lineHeight = 32.sp, letterSpacing = (-0.5).sp, fontWeight = FontWeight.Bold, color = colors.text, textAlign = TextAlign.Center)
            Text("Vos mails arrivent comme des messages. Pour qu’ils sonnent dès leur arrivée, Wouah Mail a besoin de quelques autorisations.",
                Modifier.fillMaxWidth().padding(bottom = Spacing.sm), style = Type.body.copy(lineHeight = 22.sp), color = colors.textSecondary, textAlign = TextAlign.Center)
            PermissionList(p.states, p.request)
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(Radius.lg)).background(colors.card).border(1.dp, colors.separator, RoundedCornerShape(Radius.lg)).padding(Spacing.md),
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Icon(Icons.Outlined.Lock, null, tint = colors.textSecondary, modifier = Modifier.size(18.dp))
                Text("Vos mails restent chez votre messagerie : Wouah Mail s’y connecte directement depuis ce téléphone, sans serveur intermédiaire.", style = Type.caption, color = colors.textSecondary)
            }
        }
        Column(Modifier.padding(horizontal = Spacing.xl, vertical = Spacing.md), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            AppButton(if (p.missingVital) "Continuer quand même" else "Continuer", Modifier.fillMaxWidth()) {
                mail.updateSettings { it.copy(permissionsIntroDone = true) }
                mail.notifier.configure()
                (context.applicationContext as WouahApp).applyBackgroundMode()
                nav.replaceAll(Route.Tabs())
            }
            if (p.missingVital) Text("Vous pourrez les accorder plus tard dans Paramètres › Autorisations.", style = Type.caption, color = colors.textMuted, textAlign = TextAlign.Center)
        }
    }
}

/** « Réception en arrière-plan »: live state of what Wouah Mail needs to ring on time. */
@Composable
fun OnboardingScreen() {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val settings by mail.settings.collectAsState()
    val p = rememberPermissions(settings.realtimeMode == RealtimeMode.IDLE)
    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.systemBars)) {
        AppBar("Réception en arrière-plan", onBack = { nav.back() })
        Column(Modifier.fillMaxSize().background(colors.groupedBackground).clipScroll().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text("Wouah Mail se connecte directement à votre boîte. Pour qu’un mail sonne dès son arrivée, Android doit laisser l’application travailler en arrière-plan.",
                Modifier.padding(horizontal = Spacing.xs), style = Type.body.copy(lineHeight = 22.sp), color = colors.textSecondary)
            PermissionList(p.states, p.request)
            Text("Les notifications instantanées se règlent dans Paramètres › Notifications.", Modifier.fillMaxWidth(), style = Type.caption, color = colors.textMuted, textAlign = TextAlign.Center)
        }
    }
}

@Composable
private fun SectionLabel(text: String) = Text(text, Modifier.padding(start = Spacing.xs, top = Spacing.sm), style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.textSecondary)

/** « Ajouter un compte »: every service is IMAP, Gmail first (app password, no Google sign-in). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LoginScreen() {
    val nav = LocalNav.current
    val mail = LocalMail.current
    val accounts by rememberQuery(emptyList()) { it.listAccounts() }
    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.systemBars)) {
        AppBar("Ajouter un compte", onBack = if (nav.stack.size > 1) ({ nav.back() }) else null)
        Column(Modifier.fillMaxSize().clipScroll().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
            Text("Choisissez votre messagerie. Vos identifiants restent sur ce téléphone, dans son stockage sécurisé.", Modifier.padding(horizontal = Spacing.xs), style = Type.body, color = colors.textSecondary)
            SectionLabel("GOOGLE")
            Card {
                Row(Modifier.fillMaxWidth().padding(Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                    ServiceLogo("gmail", 0xFFEA4335, "G")
                    Column(Modifier.weight(1f)) {
                        Text("Gmail", style = Type.bodySemibold, color = colors.text)
                        Text("Avec un mot de passe d’application, guide pas à pas", style = Type.caption, color = colors.textMuted)
                    }
                    AppButton("Connecter") { nav.push(Route.ImapLogin("gmail")) }
                }
            }
            SectionLabel("AUTRES MESSAGERIES")
            val services = MAIL_SERVICES.filter { it.id != "gmail" }.map { Triple(it.id, it.name, it.color to it.monogram) } + Triple("other", "Autre adresse", 0xFF607D8BL to "@")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm), verticalArrangement = Arrangement.spacedBy(Spacing.sm), maxItemsInEachRow = 2) {
                services.forEach { (id, name, look) ->
                    Column(
                        Modifier.weight(1f).clip(RoundedCornerShape(Radius.lg)).background(colors.surface).border(1.dp, colors.border, RoundedCornerShape(Radius.lg))
                            .clickable { nav.push(Route.ImapLogin(if (id == "other") null else id)) }.padding(Spacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        ServiceLogo(id, look.first, look.second, 40.dp, wide = true)
                        Text(name, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.text, maxLines = 1)
                    }
                }
            }
            SectionLabel("BIENTÔT DISPONIBLE")
            Card {
                COMING_SOON_SERVICES.forEachIndexed { i, s ->
                    if (i > 0) Divider()
                    Row(Modifier.fillMaxWidth().padding(Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                        ServiceLogo(s.id, s.color, s.monogram, muted = true)
                        Column(Modifier.weight(1f)) {
                            Text(s.name, style = Type.bodySemibold, color = colors.textMuted)
                            Text("Connexion Microsoft en préparation", style = Type.caption, color = colors.textMuted)
                        }
                        Text("Bientôt", Modifier.clip(RoundedCornerShape(Radius.pill)).background(colors.primaryContainer).padding(horizontal = Spacing.sm, vertical = 3.dp),
                            style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                    }
                }
            }
            if (accounts.isNotEmpty()) {
                SectionLabel("COMPTES CONNECTÉS")
                Card {
                    accounts.forEachIndexed { i, a ->
                        if (i > 0) Divider()
                        Row(Modifier.fillMaxWidth().padding(Spacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.md)) {
                            Avatar(a.emailAddress, 36.dp, mail.photoFor(a.emailAddress))
                            Column(Modifier.weight(1f)) {
                                Text(a.emailAddress, style = Type.bodyMedium, color = colors.text, maxLines = 1)
                                Text(if (a.provider == "gmail") "Gmail (IMAP)" else "IMAP", style = Type.caption, color = colors.textMuted)
                            }
                            Icon(Icons.Default.CheckCircle, null, tint = colors.primary, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
            Box(Modifier.windowInsetsPadding(WindowInsets.navigationBars))
        }
    }
}

/**
 * Add an IMAP account: address + password (an app password for Gmail, Yahoo,
 * iCloud, Fastmail…). Servers come from the service, the autoconfig database
 * or the advanced settings; the login is tested before the account is created.
 */
@Composable
fun ImapLoginScreen(serviceId: String?) {
    val mail = LocalMail.current
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val chosen = presetById(serviceId)
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var advanced by remember { mutableStateOf(false) }
    var imap by remember { mutableStateOf(chosen?.imap) }
    var smtp by remember { mutableStateOf(chosen?.smtp) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val preset: MailServicePreset? = presetForAddress(email) ?: chosen
    val microsoft = isMicrosoftAddress(email)
    // Gmail and Google Workspace (found through autoconfig): the guided app-password steps.
    val gmail = preset?.id == "gmail" || imap?.host.equals("imap.gmail.com", ignoreCase = true)
    val title = chosen?.name ?: "Autre adresse"

    fun lookUp() = scope.launch {
        if (!email.contains('@') || (chosen != null && chosen.domains.isEmpty())) return@launch
        val found = runCatching { discoverSettings(email) }.getOrNull() ?: return@launch
        if (found.preset != null || chosen == null) { imap = found.imap; smtp = found.smtp }
    }

    fun connect() = scope.launch {
        error = null
        // The usual Google password must not leave the phone: it would be refused anyway.
        if (gmail && GmailHelp.looksLikeAccountPassword(password)) { error = GmailHelp.checkBeforeConnect(password); return@launch }
        busy = true
        try {
            var i = imap; var s = smtp
            if (i == null || s == null) { val f = discoverSettings(email); i = f.imap; s = f.smtp; imap = i; smtp = s }
            // Google shows app passwords as « abcd efgh ijkl mnop ».
            val secret = if (gmail || preset?.appPasswordRequired == true) GmailHelp.normalise(password) else password
            work.flamme.wouahmail.CrashLog.note("connexion ${preset?.id ?: "imap"} : ${i.host}:${i.port}")
            mail.connectImapAccount(email.trim(), null, ImapAccountConfig(i, s, email.trim(), secret, preset?.id))
            work.flamme.wouahmail.CrashLog.note("connexion réussie, démarrage du temps réel")
            (context.applicationContext as WouahApp).applyBackgroundMode()
            nav.replaceAll(Route.Tabs())
            launch { mail.syncAll() }
        } catch (e: Throwable) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            if (e !is Exception) work.flamme.wouahmail.CrashLog.recordNonFatal(context, "Connexion", e)
            val text = e.message ?: e.toString()
            val code = (e as? MailError)?.code ?: ""
            error = if (gmail) GmailHelp.explain(e.fullText(), password)
            else if ((code == "AUTH" || Regex("refusé|AUTH", RegexOption.IGNORE_CASE).containsMatchIn(text)) && preset?.appPasswordRequired == true)
                "$text. ${preset.name} demande un mot de passe d’application, pas votre mot de passe habituel." else text
            if (code == "CONNECT" || Regex("CONNECT|connexion", RegexOption.IGNORE_CASE).containsMatchIn(text)) advanced = true
        } finally { busy = false }
    }

    Column(Modifier.fillMaxSize().background(colors.background).windowInsetsPadding(WindowInsets.systemBars).imePadding()) {
        AppBar(title, subtitle = "Connexion IMAP", onBack = { nav.back() })
        Column(Modifier.weight(1f).clipScroll().verticalScroll(rememberScrollState()).padding(Spacing.lg), verticalArrangement = Arrangement.spacedBy(Spacing.lg)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                ServiceLogo(preset?.id ?: "other", preset?.color ?: 0xFF607D8B, preset?.monogram ?: "@", 56.dp, wide = true)
                Text(preset?.name ?: title, style = Type.subtitle, color = colors.text)
            }
            if (gmail) GmailSteps(email, { email = it }, { lookUp() }, password, { password = it })
            if (!gmail) Field("Adresse email") {
                TextInput(email, { email = it }, Modifier.fillMaxWidth().onFocusChanged { if (!it.isFocused) lookUp() },
                    placeholder = chosen?.domains?.firstOrNull()?.let { "nom@$it" } ?: "nom@exemple.fr",
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Email, autoCorrectEnabled = false))
            }
            if (microsoft) Notice(Icons.Default.Schedule, "Les adresses Outlook, Hotmail et Live arrivent bientôt avec la connexion Microsoft.")
            if (!gmail) Field(if (preset?.appPasswordRequired == true) "Mot de passe d’application" else "Mot de passe") {
                TextInput(password, { password = it }, Modifier.fillMaxWidth(), placeholder = "••••••••",
                    keyboard = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
                    visual = if (showPassword) VisualTransformation.None else PasswordVisualTransformation()) {
                    Icon(if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (showPassword) "Masquer le mot de passe" else "Afficher le mot de passe",
                        tint = colors.textMuted, modifier = Modifier.size(22.dp).clickable { showPassword = !showPassword })
                }
            }
            if (gmail) Unit
            else if (preset?.appPasswordRequired == true) {
                Notice(Icons.Default.Key, "", colors.primaryContainer, colors.primary) {
                    Text("${preset.name} n’accepte pas votre mot de passe habituel dans les applications.", style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.onPrimaryContainer)
                    Text("Créez un mot de passe d’application : ${preset.hint}.", style = Type.caption, color = colors.onPrimaryContainer)
                    preset.appPasswordUrl?.let { url ->
                        Text("Créer un mot de passe d’application ›", Modifier.clickable { openLink(context, url) }, style = Type.caption, fontWeight = FontWeight.SemiBold, color = colors.link)
                    }
                }
            } else if (preset?.appPasswordRequired != true && preset?.hint != null) {
                Notice(Icons.Outlined.Info, preset.hint)
            }
            Row(Modifier.clickable { advanced = !advanced }.padding(vertical = Spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                Text("Réglages avancés", style = Type.bodySemibold, color = colors.primary)
                Icon(if (advanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore, null, tint = colors.primary)
            }
            if (advanced) {
                Card {
                    ServerEditor("Réception (IMAP)", imap, 993) { imap = it }
                    Divider()
                    ServerEditor("Envoi (SMTP)", smtp, 465) { smtp = it }
                }
            }
            error?.let { Notice(Icons.Outlined.ErrorOutline, it, colors.dangerContainer, colors.danger) }
        }
        Box(Modifier.fillMaxWidth().padding(Spacing.lg)) {
            AppButton(if (busy) "Vérification…" else "Se connecter", Modifier.fillMaxWidth(), enabled = email.contains('@') && password.isNotEmpty() && !busy && !microsoft, loading = busy) { connect() }
        }
    }
}

@Composable
private fun ServerEditor(title: String, value: ServerSettings?, defaultPort: Int, onChange: (ServerSettings) -> Unit) {
    val current = value ?: ServerSettings("", defaultPort, Security.SSL)
    Column(Modifier.padding(Spacing.md), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Text(title, style = Type.bodySemibold, color = colors.text)
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            TextInput(current.host, { onChange(current.copy(host = it.trim())) }, Modifier.weight(1f), placeholder = "serveur.exemple.fr", background = colors.background,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrectEnabled = false))
            TextInput(current.port.toString(), { onChange(current.copy(port = it.filter(Char::isDigit).toIntOrNull() ?: 0)) }, Modifier.width(86.dp), background = colors.background,
                keyboard = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
            listOf(Security.SSL to "SSL/TLS", Security.STARTTLS to "STARTTLS").forEach { (sec, label) ->
                val sel = current.security == sec
                Text(label, Modifier.clip(RoundedCornerShape(Radius.pill)).background(if (sel) colors.primaryContainer else colors.surfaceAlt).clickable { onChange(current.copy(security = sec)) }
                    .padding(horizontal = Spacing.md, vertical = 6.dp), style = Type.caption, fontWeight = FontWeight.SemiBold, color = if (sel) colors.onPrimaryContainer else colors.textSecondary)
            }
        }
    }
}
