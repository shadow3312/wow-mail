package work.flamme.wouahmail

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Before
import androidx.compose.ui.test.assertIsFocused
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import work.flamme.wouahmail.contacts.PhoneContacts
import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.Folder
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.Thread
import work.flamme.wouahmail.core.ThemePreference
import work.flamme.wouahmail.mail.CredentialStore
import work.flamme.wouahmail.data.JdbcSql
import work.flamme.wouahmail.data.MailStore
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
import work.flamme.wouahmail.ui.theme.WouahTheme

/** The composer's recipient field, driven like a person would (type, tap a suggestion). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
class ComposeRecipientsTest {
    @get:Rule
    val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private lateinit var mail: MailService
    private val me = "camille@exemple.fr"

    @Before
    fun setUp() {
        SyncQueries.enabled = true
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val store = MailStore(JdbcSql())
        val now = System.currentTimeMillis()
        store.insertAccount(Account("acc", "imap", me, "Camille", createdAt = 0))
        store.upsertFolder(Folder("inbox", "acc", "INBOX", "INBOX", FolderRole.INBOX))
        listOf("Claire Martin" to "claire@exemple.fr", "Lucas Bernard" to "lucas@exemple.fr", "Sophie Lefèvre" to "sophie@exemple.fr")
            .forEachIndexed { i, (name, address) ->
                store.upsertThread(Thread("t$i", "acc", "", now, 0, false, false))
                store.upsertMessage(
                    Message(
                        id = "m$i", accountId = "acc", folderId = "inbox", remoteUid = i + 1L, messageIdHeader = "<m$i@x>", inReplyTo = null,
                        referencesHeader = null, threadId = "t$i", senderName = name, senderAddress = address, to = listOf(EmailAddress("Camille", me)),
                        cc = emptyList(), subject = "Sujet $i", bodyText = "Bonjour", bodyHtmlSanitized = null, receivedAt = now - i * 60_000L,
                        isRead = true, isStarred = false, hasAttachments = false, syncState = SyncState.SYNCED, category = MailCategory.PRIMARY,
                    ),
                )
                store.recomputeThreadAggregates("t$i")
            }
        store.setSetting("app.permissionsIntroDone", "true")
        mail = MailService(context, store, CredentialStore(context), Notifier(context), PhoneContacts(context))
        mail.loadState()
        rule.setContent {
            WouahTheme(ThemePreference.LIGHT) {
                CompositionLocalProvider(LocalNav provides Navigator(Route.Compose()), LocalMail provides mail, LocalUi provides UiState()) {
                    ComposeScreen(Route.Compose())
                }
            }
        }
    }

    @Test
    fun theFirstPickedPersonShowsAsAChip() {
        toField().performClick()
        toField().performTextInput("clai")
        rule.waitForIdle()
        rule.onNodeWithText("Claire Martin").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Retirer Claire Martin").assertExists()

        toField().performTextInput("luc")
        rule.waitForIdle()
        rule.onNodeWithText("Lucas Bernard").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Retirer Claire Martin").assertExists()
        rule.onNodeWithContentDescription("Retirer Lucas Bernard").assertExists()
    }

    @Test
    fun aWordBeingComposedByTheKeyboardDoesNotLoseTheFirstChip() {
        toField().performClick()
        rule.waitForIdle()
        val view = composeView()
        var ic: android.view.inputmethod.InputConnection? = null
        rule.runOnIdle { ic = view.onCreateInputConnection(android.view.inputmethod.EditorInfo()) }
        val keyboard = ic!!
        // Like Gboard / Samsung: the word stays « composing » while it is typed.
        rule.runOnIdle { keyboard.setComposingText("clai", 1) }
        rule.waitForIdle()
        rule.onNodeWithText("Lucas Bernard").assertDoesNotExist() // the list is filtered by the composing word
        rule.onNodeWithText("Claire Martin").performClick()
        rule.waitForIdle()
        // Then the keyboard closes its word on the (old) connection, as it does after a tap.
        rule.runOnIdle { keyboard.finishComposingText(); keyboard.commitText("clai ", 1) }
        rule.waitForIdle()
        snap("after-first-tap")
        rule.onNodeWithContentDescription("Retirer Claire Martin").assertExists()
        // The keyboard's leftover word does not come back: the field is empty and still focused.
        val field = rule.onAllNodes(hasSetTextAction())[0]
        assertEquals("", field.fetchSemanticsNode().config.getOrElseNullable(androidx.compose.ui.semantics.SemanticsProperties.EditableText) { null }?.text)
        field.assertIsFocused()
        // And the next person can be typed right away.
        rule.onNodeWithText("Lucas Bernard").performClick()
        rule.waitForIdle()
        rule.onNodeWithContentDescription("Retirer Claire Martin").assertExists()
        rule.onNodeWithContentDescription("Retirer Lucas Bernard").assertExists()
    }

    /** Draws the screen as it is now (captureToImage waits for the blinking cursor forever). */
    private fun snap(name: String) {
        rule.runOnIdle {
            val root = rule.activity.window.decorView
            val bmp = android.graphics.Bitmap.createBitmap(root.width, root.height, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bmp))
            java.io.File(System.getProperty("java.io.tmpdir"), "$name.png").outputStream().use { bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    private fun composeView(): android.view.View {
        var v: android.view.View? = null
        rule.runOnIdle {
            val activity = rule.activity
            fun find(x: android.view.View): android.view.View? = if (x.onCheckIsTextEditor()) x else (x as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it)) } }
            v = find(activity.window.decorView)
        }
        return v!!
    }

    /** The « À » field is the first editable text of the screen. */
    private fun toField() = rule.onAllNodes(hasSetTextAction())[0]
}
