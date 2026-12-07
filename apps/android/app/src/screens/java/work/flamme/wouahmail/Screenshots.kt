package work.flamme.wouahmail

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.core.app.ActivityOptionsCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.NightMode
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import work.flamme.wouahmail.contacts.PhoneContacts
import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.DownloadState
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.Folder
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.RuleAction
import work.flamme.wouahmail.core.RuleMatchType
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.Thread
import work.flamme.wouahmail.core.ThemePreference
import work.flamme.wouahmail.core.VibrationMode
import work.flamme.wouahmail.data.JdbcSql
import work.flamme.wouahmail.data.MailStore
import work.flamme.wouahmail.mail.CredentialStore
import work.flamme.wouahmail.mail.MailService
import work.flamme.wouahmail.notify.Notifier
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.Navigator
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.SyncQueries
import work.flamme.wouahmail.ui.UiState
import work.flamme.wouahmail.ui.screens.ComposeScreen
import work.flamme.wouahmail.ui.screens.SearchScreen
import work.flamme.wouahmail.ui.screens.ImapLoginScreen
import work.flamme.wouahmail.ui.screens.LoginScreen
import work.flamme.wouahmail.ui.screens.SettingsScreen
import work.flamme.wouahmail.ui.screens.TabsScreen
import work.flamme.wouahmail.ui.screens.ThreadScreen
import work.flamme.wouahmail.ui.screens.WelcomeScreen
import work.flamme.wouahmail.ui.theme.WouahTheme
import work.flamme.wouahmail.ui.theme.colors

/**
 * Screenshots of the main screens with made-up mail (no network):
 * `gradle -Pscreens :app:recordPaparazziDebug`, images in app/src/test/snapshots.
 */
class Screenshots {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 1.0, showSystemUi = false)

    private lateinit var mail: MailService
    private val now = System.currentTimeMillis()
    private val minute = 60_000L
    private val hour = 60 * minute
    private val day = 24 * hour

    @Before
    fun setUp() {
        SyncQueries.enabled = true
        val context = paparazzi.context
        val store = MailStore(JdbcSql())
        seed(store)
        mail = MailService(context, store, CredentialStore(context), Notifier(context), PhoneContacts(context))
        mail.loadState()
    }

    private fun msg(
        id: String, thread: String, fromName: String, from: String, at: Long, subject: String, body: String,
        read: Boolean = true, starred: Boolean = false, attachments: Boolean = false, category: MailCategory? = MailCategory.PRIMARY,
        to: List<EmailAddress> = listOf(EmailAddress("Camille Durand", ME)), cc: List<EmailAddress> = emptyList(),
        inReplyTo: String? = null, folder: String = "inbox",
    ) = Message(
        id = id, accountId = "acc", folderId = folder, remoteUid = at / 1000, messageIdHeader = "<$id@exemple.fr>", inReplyTo = inReplyTo?.let { "<$it@exemple.fr>" },
        referencesHeader = null, threadId = thread, senderName = fromName, senderAddress = from, to = to, cc = cc, subject = subject,
        bodyText = body, bodyHtmlSanitized = null, receivedAt = at, isRead = read, isStarred = starred, hasAttachments = attachments,
        syncState = SyncState.SYNCED, category = category,
    )

    private fun seed(store: MailStore) {
        store.insertAccount(Account("acc", "gmail", ME, "Camille Durand", createdAt = now - 40 * day))
        store.upsertFolder(Folder("inbox", "acc", "INBOX", "Boîte de réception", FolderRole.INBOX))
        store.upsertFolder(Folder("sent", "acc", "[Gmail]/Sent Mail", "Envoyés", FolderRole.SENT))
        val messages = listOf(
            // Conversation with Claire: a real back and forth.
            msg("c1", "t-claire", "Claire Martin", "claire.martin@exemple.fr", now - day - 3 * hour, "Week-end à Lyon", "Salut Camille !\n\nOn part toujours samedi matin ? J'ai trouvé un petit hôtel près de la place Bellecour.", category = MailCategory.PRIMARY),
            msg("c2", "t-claire", "Camille Durand", ME, now - day - 2 * hour, "Re: Week-end à Lyon", "Oui, départ 8 h ! Tu peux réserver, je te rembourse.", to = listOf(EmailAddress("Claire Martin", "claire.martin@exemple.fr")), inReplyTo = "c1", folder = "sent"),
            msg("c3", "t-claire", "Claire Martin", "claire.martin@exemple.fr", now - 40 * minute, "Re: Week-end à Lyon", "C'est réservé ✅ Je t'envoie la confirmation en pièce jointe.\n\nPense à prendre ton appareil photo, il paraît que la vue depuis Fourvière est *magnifique*.", read = false, attachments = true, inReplyTo = "c2", cc = listOf(EmailAddress("Lucas Bernard", "lucas@exemple.fr"))),
            msg("c4", "t-claire", "Claire Martin", "claire.martin@exemple.fr", now - 35 * minute, "Re: Week-end à Lyon", "Et le programme est ici : https://www.exemple.fr/lyon", read = false, inReplyTo = "c3"),
            // Others.
            msg("l1", "t-lucas", "Lucas Bernard", "lucas@exemple.fr", now - 3 * hour, "Dossier projet", "Voici la dernière version du dossier, dis-moi ce que tu en penses.", read = false, attachments = true),
            msg("s1", "t-sophie", "Sophie Lefèvre", "sophie.lefevre@exemple.fr", now - 6 * hour, "Anniversaire de Paul", "Tu viens samedi ? On organise une surprise à 19 h.", starred = true),
            msg("m1", "t-maman", "Maman", "maman@exemple.fr", now - 2 * day, "Dimanche", "Tu passes déjeuner dimanche ? Je fais une tarte aux pommes."),
            msg("b1", "t-banque", "Banque Exemple", "contact@banque-exemple.fr", now - 4 * day, "Votre relevé est disponible", "Votre relevé de compte du mois est disponible dans votre espace client.", category = MailCategory.UPDATES),
            msg("n1", "t-news", "Hebdo Cuisine", "newsletter@hebdo-cuisine.fr", now - 5 * hour, "5 recettes de saison", "Cette semaine : velouté de potimarron, tarte fine aux poireaux…", read = false, category = MailCategory.PROMOTIONS),
            msg("n2", "t-social", "Réseau Pro", "notifications@reseau-pro.fr", now - 9 * hour, "Vous avez 3 nouvelles invitations", "Julie, Marc et Inès souhaitent rejoindre votre réseau.", category = MailCategory.SOCIAL),
            // A group conversation.
            msg("g1", "t-groupe", "Inès Moreau", "ines@exemple.fr", now - 7 * hour, "Covoiturage lundi", "Qui conduit lundi ? Je peux prendre 3 personnes.", to = listOf(EmailAddress("Camille Durand", ME), EmailAddress("Lucas Bernard", "lucas@exemple.fr"), EmailAddress("Claire Martin", "claire.martin@exemple.fr")), read = false),
        )
        messages.map { it.threadId }.distinct().forEach { store.upsertThread(Thread(it, "acc", "", now, 0, false, false)) }
        messages.forEach(store::upsertMessage)
        store.replaceMessageAttachments("c3", listOf(Attachment("a1", "c3", "Confirmation-hotel.pdf", "application/pdf", 182_000, "2", null, DownloadState.REMOTE)))
        store.replaceMessageAttachments("l1", listOf(Attachment("a2", "l1", "Dossier-projet-v3.docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", 1_240_000, "2", null, DownloadState.REMOTE)))
        messages.map { it.threadId }.distinct().forEach(store::recomputeThreadAggregates)
        store.upsertRule(NotificationRule("r1", null, RuleMatchType.SENDER, "maman@exemple.fr", RuleAction.NOTIFY, "chime", VibrationMode.LONG, true, now))
        store.setSetting("app.permissionsIntroDone", "true")
    }

    private fun shot(dark: Boolean = false, start: Route = Route.Tabs(), content: @Composable () -> Unit) {
        if (dark) paparazzi.unsafeUpdateConfig(DeviceConfig.PIXEL_6.copy(nightMode = NightMode.NIGHT))
        paparazzi.snapshot {
            WouahTheme(if (dark) ThemePreference.DARK else ThemePreference.LIGHT) {
                CompositionLocalProvider(LocalActivityResultRegistryOwner provides NoResults, LocalNav provides Navigator(start), LocalMail provides mail, LocalUi provides UiState()) {
                    Box(Modifier.fillMaxSize().background(colors.background)) { content() }
                }
            }
        }
    }

    @Test fun discussions() = shot { TabsScreen(ConversationTab.DISCUSSIONS) }
    @Test fun discussionsDark() = shot(dark = true) { TabsScreen(ConversationTab.DISCUSSIONS) }
    @Test fun actus() = shot { TabsScreen(ConversationTab.ACTUS) }
    @Test fun conversation() = shot { ThreadScreen("t-claire", "Claire Martin", "claire.martin@exemple.fr") }
    @Test fun conversationDark() = shot(dark = true) { ThreadScreen("t-claire", "Claire Martin", "claire.martin@exemple.fr") }
    @Test fun compose() = shot { ComposeScreen(Route.Compose(to = "claire.martin@exemple.fr", subject = "Photos du week-end", body = "Coucou Claire,\n\nVoici les photos de Lyon !")) }
    @Test fun searchPeople() = shot { SearchScreen("mar") }
    @Test fun settings() = shot { SettingsScreen() }
    @Test fun welcome() = shot { WelcomeScreen() }
    @Test fun login() = shot { LoginScreen() }
    @Test fun gmailGuide() = shot { ImapLoginScreen("gmail") }

    private object NoResults : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) = Unit
        }
    }

    private companion object {
        const val ME = "camille.durand@gmail.com"
    }
}
