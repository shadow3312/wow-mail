package work.flamme.wouahmail.mail

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.data.JdbcSql
import work.flamme.wouahmail.data.MailStore
import java.util.Date
import java.util.Properties
import javax.mail.Message
import javax.mail.Session
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource
import javax.activation.DataHandler

/** The sync against a real IMAP server: batches, progress, no attachment download. */
class ImapSyncTest {
    private val me = "camille@exemple.fr"
    private lateinit var server: GreenMail
    private lateinit var store: MailStore
    private lateinit var provider: ImapProvider
    private val account = Account("acc", "imap", me, "Camille", createdAt = 0)

    @Before
    fun setUp() {
        server = GreenMail(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP)).apply { start() }
        server.setUser(me, me, "secret")
        val port = server.imap.port
        val config = ImapAccountConfig(ServerSettings("127.0.0.1", port, Security.NONE), ServerSettings("127.0.0.1", 25, Security.NONE), me, "secret")
        store = MailStore(JdbcSql())
        store.insertAccount(account)
        provider = ImapProvider(me, { config }, { "INBOX" })
    }

    @After
    fun tearDown() { server.stop() }

    private fun deliver(index: Int, attachmentBytes: Int = 0) {
        val session = Session.getInstance(Properties())
        val m = MimeMessage(session)
        m.setFrom(InternetAddress("ami$index@exemple.fr", "Ami $index"))
        m.setRecipient(Message.RecipientType.TO, InternetAddress(me))
        m.subject = "Sujet $index"
        m.sentDate = Date()
        val alternative = MimeMultipart("alternative").apply {
            addBodyPart(MimeBodyPart().apply { setText("Bonjour numéro $index", "UTF-8") })
            addBodyPart(MimeBodyPart().apply { setContent("<p>Bonjour <b>numéro $index</b></p>", "text/html; charset=UTF-8") })
        }
        if (attachmentBytes > 0) {
            val mixed = MimeMultipart("mixed")
            mixed.addBodyPart(MimeBodyPart().apply { setContent(alternative) })
            mixed.addBodyPart(MimeBodyPart().apply {
                dataHandler = DataHandler(ByteArrayDataSource(ByteArray(attachmentBytes) { (it % 251).toByte() }, "video/mp4"))
                fileName = "video-$index.mp4"
            })
            m.setContent(mixed)
        } else {
            m.setContent(alternative)
        }
        m.saveChanges()
        server.getUserManager().getUser(me).deliver(m)
    }

    @Test
    fun firstSyncComesInBatchesAndSkipsAttachments(): Unit = runBlocking {
        repeat(65) { deliver(it, attachmentBytes = if (it % 10 == 0) 4_000_000 else 0) }
        val ratios = ArrayList<Float>()
        val counts = ArrayList<String>()
        var batches = 0
        val engine = SyncEngine(store, provider, onProgress = { ratios += it.ratio; counts += "${it.done}/${it.total}" }, onBatchStored = { batches++ })
        val started = System.currentTimeMillis()
        val result = engine.syncAccount(account)
        val elapsed = System.currentTimeMillis() - started
        println("first sync: ${result.fetchedCount} mails, $batches batches, ${elapsed} ms, progress=$counts")

        assertEquals(65, result.fetchedCount)
        assertEquals(3, batches) // 10 first, then 50, then 5
        assertEquals(listOf("0/65", "10/65", "60/65", "65/65", "65/65"), counts)
        assertTrue("progress must move during the fetch", ratios.count { it > 0f && it < 1f } >= 2)
        assertTrue(result.added.isEmpty())

        val inbox = store.listFolders("acc").first { it.remoteFolderId == "INBOX" }
        val withVideo = store.findMessageByRemoteUid("acc", inbox.id, 1)!!
        assertEquals("Bonjour numéro 0", withVideo.bodyText.trim())
        assertTrue(withVideo.bodyHtmlSanitized!!.contains("numéro 0"))
        val attachments = store.listAttachmentsByMessage(withVideo.id)
        assertEquals(listOf("video-0.mp4"), attachments.map { it.filename })
        assertTrue(attachments.single().sizeBytes > 2_000_000)

        // Next sync: only the new mail, announced as new.
        deliver(100); deliver(101)
        val next = SyncEngine(store, provider).syncAccount(store.getAccount("acc")!!)
        assertEquals(2, next.fetchedCount)
        assertEquals(setOf("Sujet 100", "Sujet 101"), next.added.map { it.subject }.toSet())
        val again = SyncEngine(store, provider).syncAccount(store.getAccount("acc")!!)
        assertEquals(0, again.fetchedCount)
    }

    @Test
    fun missingHistoryIsBroughtBackWithoutRinging(): Unit = runBlocking {
        repeat(40) { deliver(it) }
        SyncEngine(store, provider).syncAccount(account)
        val inbox = store.listFolders("acc").first { it.remoteFolderId == "INBOX" }
        // An older install only kept the last days: the 25 oldest are not on the phone.
        (1L..25L).forEach { uid -> store.deleteMessage(store.findMessageByRemoteUid("acc", inbox.id, uid)!!.id) }
        deliver(100)
        val next = SyncEngine(store, provider).syncAccount(store.getAccount("acc")!!)
        assertEquals(26, next.fetchedCount)
        assertEquals(listOf("Sujet 100"), next.added.map { it.subject })
        assertEquals(41, store.folderRemoteUids(inbox.id).size)
    }

    @Test
    fun newMailComesFirstAndHistoryInSlices(): Unit = runBlocking {
        repeat(200) { deliver(it) }
        SyncEngine(store, provider).syncAccount(account)
        val inbox = store.listFolders("acc").first { it.remoteFolderId == "INBOX" }
        (1L..180L).forEach { uid -> store.deleteMessage(store.findMessageByRemoteUid("acc", inbox.id, uid)!!.id) }
        deliver(500)
        val next = SyncEngine(store, provider).syncAccount(store.getAccount("acc")!!)
        assertEquals(1 + BACKFILL_PER_RUN, next.fetchedCount)
        assertEquals(listOf("Sujet 500"), next.added.map { it.subject })
        // The next sync brings the rest of the history, silently.
        val rest = SyncEngine(store, provider).syncAccount(store.getAccount("acc")!!)
        assertEquals(180 - BACKFILL_PER_RUN, rest.fetchedCount)
        assertTrue(rest.added.isEmpty())
    }

    @Test
    fun olderMailIsFoundAcrossUidGaps(): Unit = runBlocking {
        repeat(20) { deliver(it) }
        // Mail deleted on the server leaves holes in the UIDs (5 to 15 gone).
        val session = Session.getInstance(Properties())
        val imap = session.getStore("imap").apply { connect("127.0.0.1", server.imap.port, me, "secret") }
        val folder = imap.getFolder("INBOX") as javax.mail.UIDFolder
        (folder as javax.mail.Folder).open(javax.mail.Folder.READ_WRITE)
        folder.getMessagesByUID(5, 15).forEach { it.setFlag(javax.mail.Flags.Flag.DELETED, true) }
        folder.close(true); imap.close()

        val older = provider.fetchOlder(RemoteFolder("INBOX", "INBOX", work.flamme.wouahmail.core.FolderRole.INBOX), 16, 3)
        assertEquals(listOf(4L, 3L, 2L), older.map { it.remoteUid })
    }

    @Test
    fun droppedConnectionsAreRecognised() {
        val dropped = javax.mail.MessagingException("* BYE", com.sun.mail.iap.ConnectionException("* BYE Jakarta Mail Exception: java.net.SocketException: Software caused connection abort"))
        assertTrue(isConnectionLost(dropped))
        assertTrue(isConnectionLost(MailError("CONNECT", "x", javax.mail.MessagingException("x", java.net.SocketException("abort")))))
        assertTrue(!isConnectionLost(javax.mail.AuthenticationFailedException("refusé")))
    }

    @Test
    fun bodiesInOldEncodingsAreDecoded(): Unit = runBlocking {
        val user = server.getUserManager().getUser(me)
        fun raw(text: String) = user.deliver(MimeMessage(Session.getInstance(Properties()), text.trimIndent().replace("\n", "\r\n").byteInputStream(Charsets.UTF_8)))
        raw("From: a@x.fr\nTo: $me\nSubject: qp\nMessage-ID: <q1@x>\nContent-Type: text/html; charset=ISO-8859-1\nContent-Transfer-Encoding: quoted-printable\n\n<p>Caf=E9 cr=E8me</p>")
        raw("From: b@x.fr\nTo: $me\nSubject: b64\nMessage-ID: <q2@x>\nContent-Type: text/plain; charset=UTF-8\nContent-Transfer-Encoding: base64\n\nQm9uam91ciDDoCB0b3VzICE=")
        raw("From: c@x.fr\nTo: $me\nSubject: alt\nMessage-ID: <q3@x>\nContent-Type: multipart/alternative; boundary=ZZ\n\n--ZZ\nContent-Type: text/plain; charset=UTF-8\n\nTexte été\n--ZZ\nContent-Type: text/html; charset=UTF-8\n\n<b>HTML été</b>\n--ZZ--")
        SyncEngine(store, provider).syncAccount(account)
        val inbox = store.listFolders("acc").first { it.remoteFolderId == "INBOX" }
        val qp = store.findMessageByRemoteUid("acc", inbox.id, 1)!!
        assertTrue(qp.bodyHtmlSanitized!!, qp.bodyHtmlSanitized!!.contains("Café crème"))
        assertEquals("Bonjour à tous !", store.findMessageByRemoteUid("acc", inbox.id, 2)!!.bodyText.trim())
        val alt = store.findMessageByRemoteUid("acc", inbox.id, 3)!!
        assertEquals("Texte été", alt.bodyText.trim())
        assertTrue(alt.bodyHtmlSanitized!!.contains("HTML été"))
    }

    @Test
    fun attachmentDownloadStreamsToFile(): Unit = runBlocking {
        deliver(1, attachmentBytes = 3_000_000)
        SyncEngine(store, provider).syncAccount(account)
        val inbox = store.listFolders("acc").first { it.remoteFolderId == "INBOX" }
        val message = store.findMessageByRemoteUid("acc", inbox.id, 1)!!
        val a = store.listAttachmentsByMessage(message.id).single()
        val target = java.io.File.createTempFile("att", ".mp4")
        provider.downloadAttachment(1, a.remotePartId!!, target)
        assertEquals(3_000_000L, target.length())
        target.delete()
    }
}
