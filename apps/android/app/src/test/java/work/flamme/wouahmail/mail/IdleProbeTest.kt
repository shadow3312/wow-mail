package work.flamme.wouahmail.mail

import com.icegreen.greenmail.util.GreenMail
import com.icegreen.greenmail.util.ServerSetup
import com.sun.mail.imap.IMAPFolder
import org.junit.Test
import java.util.Properties
import javax.mail.Folder
import javax.mail.Session
import javax.mail.event.MessageCountAdapter
import javax.mail.event.MessageCountEvent

/** The real-time connection: IDLE outlives the socket read timeout and reports new mail. */
class IdleProbeTest {
    @Test
    fun idleSurvivesLongSilencesAndAnnouncesMail() {
        val server = GreenMail(ServerSetup(0, "127.0.0.1", ServerSetup.PROTOCOL_IMAP)).apply { start() }
        server.setUser("a@x.fr", "a@x.fr", "pw")
        val props = Properties().apply { put("mail.imap.timeout", "2000") }
        val store = Session.getInstance(props).getStore("imap")
        store.connect("127.0.0.1", server.imap.port, "a@x.fr", "pw")
        val inbox = store.getFolder("INBOX") as IMAPFolder
        inbox.open(Folder.READ_ONLY)
        var events = 0
        inbox.addMessageCountListener(object : MessageCountAdapter() { override fun messagesAdded(e: MessageCountEvent) { events++ } })
        val t = Thread {
            val start = System.currentTimeMillis()
            try { while (inbox.isOpen) inbox.idle(false); println("PROBE idle loop ended, open=${inbox.isOpen} after ${System.currentTimeMillis() - start} ms") }
            catch (e: Exception) { println("PROBE idle threw after ${System.currentTimeMillis() - start} ms: $e") }
        }
        t.start()
        Thread.sleep(5000)
        val m = javax.mail.internet.MimeMessage(Session.getInstance(Properties())).apply { setFrom("b@x.fr"); setRecipients(javax.mail.Message.RecipientType.TO, "a@x.fr"); subject = "test"; setText("corps"); saveChanges() }
        server.userManager.getUser("a@x.fr").deliver(m)
        Thread.sleep(3000)
        val alive = t.isAlive; val open = inbox.isOpen
        server.stop()
        org.junit.Assert.assertEquals("one new mail announced after 5 s of silence (read timeout 2 s)", 1, events)
        org.junit.Assert.assertTrue(alive && open)
    }
}
