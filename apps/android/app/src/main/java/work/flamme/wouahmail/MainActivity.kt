package work.flamme.wouahmail

import work.flamme.wouahmail.ui.components.clipScroll

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import work.flamme.wouahmail.core.RealtimeMode
import work.flamme.wouahmail.notify.EXTRA_THREAD_ID
import work.flamme.wouahmail.ui.AlertHost
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.Navigator
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.ToastHost
import work.flamme.wouahmail.ui.UiState
import work.flamme.wouahmail.ui.components.AppButton
import work.flamme.wouahmail.ui.components.ButtonKind
import work.flamme.wouahmail.ui.screens.ComposeScreen
import work.flamme.wouahmail.ui.screens.ContactScreen
import work.flamme.wouahmail.ui.screens.ConversationListScreen
import work.flamme.wouahmail.ui.screens.FilesScreen
import work.flamme.wouahmail.ui.screens.ImapLoginScreen
import work.flamme.wouahmail.ui.screens.LoginScreen
import work.flamme.wouahmail.ui.screens.OnboardingScreen
import work.flamme.wouahmail.ui.screens.RuleEditScreen
import work.flamme.wouahmail.ui.screens.SearchScreen
import work.flamme.wouahmail.ui.screens.SettingsScreen
import work.flamme.wouahmail.ui.screens.SubscriptionsScreen
import work.flamme.wouahmail.ui.screens.TabsScreen
import work.flamme.wouahmail.ui.screens.ThreadScreen
import work.flamme.wouahmail.ui.screens.TrashScreen
import work.flamme.wouahmail.ui.screens.WelcomeScreen
import work.flamme.wouahmail.ui.screens.mailboxTitle
import work.flamme.wouahmail.ui.theme.Spacing
import work.flamme.wouahmail.ui.theme.Type
import work.flamme.wouahmail.ui.theme.WouahTheme
import work.flamme.wouahmail.ui.theme.colors

class MainActivity : FragmentActivity() {
    private val mail get() = (application as WouahApp).mail
    private val ui = UiState()
    private lateinit var nav: Navigator
    private val locked = mutableStateOf(false)
    /** Report of the last crash: shown before anything else (and before any sync). */
    private val crashReport = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val settings = mail.settings.value
        nav = Navigator(if (!settings.permissionsIntroDone) Route.Welcome else Route.Tabs())
        locked.value = settings.biometricLock && biometricsAvailable()
        crashReport.value = CrashLog.peek()
        handleIntent(intent)

        // While the app is on screen: a sync on return, then every 30 s without
        // the real-time service (with it, IDLE already brings mail at once).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                // After a crash, nothing runs until the report screen is closed.
                snapshotFlow { crashReport.value }.first { it == null }
                mail.foregroundSince = System.currentTimeMillis()
                try {
                    while (true) {
                        if (mail.hasAccounts()) runCatching { mail.syncAll() }
                        delay(if (mail.settings.value.realtimeMode == RealtimeMode.IDLE) 5 * 60_000L else 30_000L)
                    }
                } finally {
                    mail.foregroundSince = null
                }
            }
        }

        setContent {
            val current by mail.settings.collectAsState()
            WouahTheme(current.theme) {
                CompositionLocalProvider(LocalNav provides nav, LocalMail provides mail, LocalUi provides ui) {
                    Box(Modifier.fillMaxSize().background(colors.background)) {
                        val report = crashReport.value
                        if (report != null) CrashReportScreen(report, onShare = { shareReport(report) }) { CrashLog.clear(); crashReport.value = null }
                        else if (locked.value) LockScreen { unlock() } else AppNavigation(nav)
                        ToastHost(ui, Modifier.align(Alignment.BottomCenter).padding(bottom = Spacing.xxl * 2))
                        AlertHost(ui)
                    }
                }
            }
        }
        if (locked.value) unlock()
    }

    fun shareReport(report: String) {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain")
            .putExtra(Intent.EXTRA_SUBJECT, "Rapport Wouah Mail")
            .putExtra(Intent.EXTRA_TEXT, report)
        runCatching { startActivity(Intent.createChooser(send, "Partager le rapport")) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    /** A tapped notification opens its conversation; a mailto: link opens the composer. */
    private fun handleIntent(intent: Intent?) {
        intent ?: return
        intent.getStringExtra(EXTRA_THREAD_ID)?.let { threadId ->
            intent.removeExtra(EXTRA_THREAD_ID)
            // Shown on another account: switch to the one that received the mail.
            val owner = runCatching { mail.getThread(threadId)?.accountId }.getOrNull()
            val active = mail.settings.value.activeAccountId
            if (owner != null && active != null && active != owner) mail.setActiveAccount(owner)
            if (nav.current !is Route.Tabs) nav.replaceAll(Route.Tabs())
            nav.push(Route.Thread(threadId))
            return
        }
        val data = intent.data
        if (data?.scheme.equals("mailto", ignoreCase = true)) {
            intent.data = null
            val raw = data.toString().substringAfter(':')
            val query = Uri.parse("mailto:?" + raw.substringAfter('?', ""))
            val to = listOfNotNull(Uri.decode(raw.substringBefore('?')).takeIf { it.isNotBlank() }, query.getQueryParameter("to")).joinToString(", ")
            nav.push(Route.Compose(to = to, subject = query.getQueryParameter("subject") ?: "", body = query.getQueryParameter("body") ?: ""))
        }
    }

    private fun biometricsAvailable() =
        BiometricManager.from(this).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS

    private fun unlock() {
        val prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { locked.value = false }
        })
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Déverrouillez Wouah Mail")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build(),
        )
    }
}

@Composable
private fun CrashReportScreen(report: String, onShare: () -> Unit, onClose: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colors.background).systemBarsPadding().padding(Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        Text("Wouah Mail s’est fermé", style = Type.title, color = colors.text)
        Text(
            "L’application a rencontré une erreur. Envoyez ce rapport pour aider à corriger le problème : il contient l’erreur et les dernières étapes, sans vos mails ni votre mot de passe.",
            style = Type.body, color = colors.textSecondary,
        )
        Box(Modifier.weight(1f).fillMaxWidth().background(colors.surfaceAlt).padding(Spacing.md)) {
            Text(report, style = Type.caption, color = colors.text, modifier = Modifier.clipScroll().verticalScroll(rememberScrollState()))
        }
        AppButton("Partager le rapport", Modifier.fillMaxWidth(), onClick = onShare)
        AppButton("Continuer", Modifier.fillMaxWidth(), kind = ButtonKind.SECONDARY, onClick = onClose)
    }
}

@Composable
private fun LockScreen(onUnlock: () -> Unit) {
    Column(
        Modifier.fillMaxSize().background(colors.background).padding(horizontal = Spacing.xl),
        verticalArrangement = Arrangement.spacedBy(Spacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Wouah Mail verrouillé", style = Type.title, color = colors.text)
        Text("Déverrouillez avec votre empreinte ou votre visage pour accéder à vos messages.", style = Type.body, color = colors.textSecondary, textAlign = TextAlign.Center)
        AppButton("Déverrouiller", onClick = onUnlock)
    }
}

/** The stack of screens; each keeps its saved state (scroll…) while below the top. */
@Composable
private fun AppNavigation(nav: Navigator) {
    val holder = rememberSaveableStateHolder()
    val activity = androidx.activity.compose.LocalActivity.current
    BackHandler { if (!nav.back()) activity?.finish() }
    val route = nav.current
    holder.SaveableStateProvider("${nav.stack.lastIndex}:$route") {
        when (route) {
            Route.Welcome -> WelcomeScreen()
            Route.Onboarding -> OnboardingScreen()
            Route.Login -> LoginScreen()
            is Route.ImapLogin -> ImapLoginScreen(route.presetId)
            is Route.Tabs -> TabsScreen(route.tab)
            Route.Archived -> ConversationListScreen(archived = true, title = "Archivées")
            is Route.Mailbox -> ConversationListScreen(mailboxId = route.id, title = mailboxTitle(route.id))
            is Route.Thread -> ThreadScreen(route.id, route.name, route.address)
            is Route.Compose -> ComposeScreen(route)
            Route.Search -> SearchScreen()
            Route.Trash -> TrashScreen()
            Route.Settings -> SettingsScreen()
            is Route.RuleEdit -> RuleEditScreen(route.ruleId, route.prefillSender)
            Route.Subscriptions -> SubscriptionsScreen()
            is Route.Contact -> ContactScreen(route.address, route.name)
            is Route.Files -> FilesScreen(route.threadId)
        }
    }
}
