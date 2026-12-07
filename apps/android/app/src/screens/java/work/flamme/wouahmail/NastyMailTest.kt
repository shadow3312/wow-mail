package work.flamme.wouahmail

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.activity.result.ActivityResultRegistry
import androidx.activity.result.ActivityResultRegistryOwner
import androidx.activity.result.contract.ActivityResultContract
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.core.app.ActivityOptionsCompat
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import work.flamme.wouahmail.contacts.PhoneContacts
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.ThemePreference
import work.flamme.wouahmail.data.JdbcSql
import work.flamme.wouahmail.data.MailStore
import work.flamme.wouahmail.mail.CredentialStore
import work.flamme.wouahmail.mail.ImapAccountConfig
import work.flamme.wouahmail.mail.ImapProvider
import work.flamme.wouahmail.mail.MailService
import work.flamme.wouahmail.mail.Security
import work.flamme.wouahmail.mail.ServerSettings
import work.flamme.wouahmail.mail.SyncEngine
import work.flamme.wouahmail.notify.Notifier
import work.flamme.wouahmail.ui.LocalMail
import work.flamme.wouahmail.ui.LocalNav
import work.flamme.wouahmail.ui.LocalUi
import work.flamme.wouahmail.ui.Navigator
import work.flamme.wouahmail.ui.Route
import work.flamme.wouahmail.ui.SyncQueries
import work.flamme.wouahmail.ui.UiState
import work.flamme.wouahmail.ui.screens.TabsScreen
import work.flamme.wouahmail.ui.theme.WouahTheme
import work.flamme.wouahmail.ui.theme.colors
import work.flamme.wouahmail.core.Account

/**
 * Odd real-world mail (no sender, no subject, HTML only, old charsets,
 * invitations, forwarded mail…) synced from a real IMAP server, then shown.
 */
class NastyMailTest {
    @get:Rule
    val paparazzi = Paparazzi(deviceConfig = DeviceConfig.PIXEL_6, maxPercentDifference = 100.0, showSystemUi = false)

    private val me = "camille@exemple.fr"
    private lateinit var server: GreenMail
    private lateinit var mail: MailService
    private lateinit var store: MailStore

    private fun raw(text: String) = server.getUserManager().getUser(me).deliver(
        javax.mail.internet.MimeMessage(javax.mail.Session.getInstance(java.util.Properties()), text.trimIndent().replace("\n", "\r\n").byteInputStream(Charsets.ISO_8859_1)),
    )

    @Before
    fun setUp() {
        SyncQueries.enabled = true
        server = GreenMail(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP)).apply { start() }
        server.setUser(me, me, "secret")
        val date = "Date: " + java.text.SimpleDateFormat("EEE, d MMM yyyy HH:mm:ss Z", java.util.Locale.US).format(java.util.Date())
        // 1. No From, no subject, no date.
        raw("To: $me\nMessage-ID: <a1@x>\nContent-Type: text/plain\n\nRien du tout")
        // 2. HTML only, quoted-printable, latin-1.
        raw("From: =?ISO-8859-1?Q?Ren=E9e_D=E9j=E0?= <renee@exemple.fr>\nTo: $me\nSubject: =?ISO-8859-1?Q?Caf=E9_cr=E8me?=\n$date\nMessage-ID: <a2@x>\nMIME-Version: 1.0\nContent-Type: text/html; charset=ISO-8859-1\nContent-Transfer-Encoding: quoted-printable\n\n<html><body><table><tr><td>Caf=E9 <b>cr=E8me</b> =E0 volont=E9</td></tr></table><img src=3D\"https://tracker.exemple.fr/p.gif\"></body></html>")
        // 3. Calendar invite + inline image + forwarded message.
        raw("""
            From: "Agenda" <agenda@exemple.fr>
            To: undisclosed-recipients:;
            Subject: Invitation: Réunion 🎉 ${"très ".repeat(40)}longue
            $date
            Message-ID: <a3@x>
            MIME-Version: 1.0
            Content-Type: multipart/mixed; boundary="B1"

            --B1
            Content-Type: multipart/related; boundary="B2"

            --B2
            Content-Type: text/html; charset=UTF-8

            <p>Voir <img src="cid:logo"></p>
            --B2
            Content-Type: image/png
            Content-ID: <logo>
            Content-Transfer-Encoding: base64

            iVBORw0KGgo=
            --B2--
            --B1
            Content-Type: text/calendar; method=REQUEST; charset=UTF-8

            BEGIN:VCALENDAR
            END:VCALENDAR
            --B1
            Content-Type: message/rfc822

            From: x@y.fr
            Subject: Transféré

            corps
            --B1--
        """)
        // 4. Only a name in From, base64 text, reply chain without parent.
        raw("From: Juste Un Nom\nTo: $me\nSubject: Re: Re: Fwd:\n$date\nMessage-ID: <a4@x>\nIn-Reply-To: <inconnu@x>\nReferences: <inconnu@x>\nContent-Type: text/plain; charset=UTF-8\nContent-Transfer-Encoding: base64\n\nQm9uam91ciDDoCB0b3VzICEKCj4gQW5jaWVuIG1lc3NhZ2UKPiBjaXTDqQ==")
        // 5. Unknown charset, broken encoded word, empty body.
        raw("From: =?utf-8?B?cGFzIGZpbmk?= <bizarre@exemple.fr>\nTo: $me\nSubject: =?x-unknown?Q?Bizarre?=\n$date\nMessage-ID: <a5@x>\nContent-Type: text/plain; charset=x-inconnu\n\n")
        // 6. Mail from myself.
        raw("From: Camille <$me>\nTo: ami@exemple.fr\nSubject: Note perso\n$date\nMessage-ID: <a6@x>\nContent-Type: text/plain; charset=UTF-8\n\nPense-bête")
        // 7. Newsletter, huge HTML.
        raw("From: News <newsletter@shop.fr>\nTo: $me\nSubject: Promo\n$date\nMessage-ID: <a7@x>\nList-Unsubscribe: <https://shop.fr/u>\nContent-Type: text/html; charset=UTF-8\n\n<html><body>" + "<div style=\"color:red\"><a href=\"https://shop.fr/p\">Produit</a> <span>prix</span></div>".repeat(4000) + "</body></html>")

        store = MailStore(JdbcSql())
        val account = Account("acc", "imap", me, "Camille", createdAt = 0)
        store.insertAccount(account)
        store.setSetting("app.permissionsIntroDone", "true")
        val config = ImapAccountConfig(ServerSettings("127.0.0.1", server.imap.port, Security.NONE), ServerSettings("127.0.0.1", 25, Security.NONE), me, "secret")
        val provider = ImapProvider(me, { config }, { "INBOX" })
        val result = runBlocking { SyncEngine(store, provider).syncAccount(account) }
        println("nasty sync: ${result.fetchedCount} fetched")
        val ctx = paparazzi.context
        mail = MailService(ctx, store, CredentialStore(ctx), Notifier(ctx), PhoneContacts(ctx))
        mail.loadState()
    }

    @After
    fun tearDown() { server.stop() }

    private object NoResults : ActivityResultRegistryOwner {
        override val activityResultRegistry = object : ActivityResultRegistry() {
            override fun <I, O> onLaunch(requestCode: Int, contract: ActivityResultContract<I, O>, input: I, options: ActivityOptionsCompat?) = Unit
        }
    }

    private fun shot(content: @Composable () -> Unit) = paparazzi.snapshot {
        WouahTheme(ThemePreference.LIGHT) {
            CompositionLocalProvider(LocalActivityResultRegistryOwner provides NoResults, LocalNav provides Navigator(Route.Tabs()), LocalMail provides mail, LocalUi provides UiState()) {
                Box(Modifier.fillMaxSize().background(colors.background)) { content() }
            }
        }
    }

    @Test fun nastyDiscussions() = shot { TabsScreen(ConversationTab.DISCUSSIONS) }
    @Test fun nastyActus() = shot { TabsScreen(ConversationTab.ACTUS) }
    // Conversations show HTML in a WebView, which the screenshot renderer cannot draw.
}
