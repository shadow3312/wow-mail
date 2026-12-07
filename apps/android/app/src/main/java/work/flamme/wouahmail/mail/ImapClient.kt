package work.flamme.wouahmail.mail

import com.sun.mail.iap.Argument
import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPMessage
import com.sun.mail.imap.IMAPStore
import com.sun.mail.imap.protocol.IMAPResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.MailCategory
import java.io.File
import java.util.Date
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import javax.activation.DataHandler
import javax.activation.FileDataSource
import javax.mail.Address
import javax.mail.AuthenticationFailedException
import javax.mail.FetchProfile
import javax.mail.Flags
import javax.mail.Folder
import javax.mail.Message
import javax.mail.MessagingException
import javax.mail.Multipart
import javax.mail.Part
import javax.mail.Session
import javax.mail.UIDFolder
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.internet.MimeUtility
import javax.mail.search.ComparisonTerm
import javax.mail.search.ReceivedDateTerm

enum class Security(val key: String) {
    SSL("ssl"), STARTTLS("starttls"), NONE("none");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: SSL
    }
}

data class ServerSettings(val host: String, val port: Int, val security: Security)

/** One server connection (IMAP or SMTP) with its login. */
data class ServerConfig(val host: String, val port: Int, val security: Security, val username: String, val password: String)

class MailError(val code: String, message: String, cause: Throwable? = null) : Exception(message, cause)

data class NativeFolder(val fullName: String, val name: String, val attributes: List<String>)
data class NativeAttachment(val filename: String, val mimeType: String, val size: Long, val partPath: String)

/** A message as read from the server (bodies decoded, attachments listed). */
data class NativeMessage(
    val uid: Long,
    val messageId: String?,
    val inReplyTo: String?,
    val references: String?,
    val fromName: String,
    val fromAddress: String,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val subject: String,
    val date: Long,
    val seen: Boolean,
    val flagged: Boolean,
    val text: String?,
    val html: String?,
    val attachments: List<NativeAttachment>,
    val listUnsubscribe: String?,
    val listUnsubscribePost: String?,
)

data class FetchResult(val uidValidity: Long, val messages: List<NativeMessage>)
data class FlagState(val uid: Long, val seen: Boolean, val flagged: Boolean)

/** A message to send, attachments as local files. */
data class OutgoingMail(
    val from: EmailAddress,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val bcc: List<EmailAddress>,
    val subject: String,
    val bodyText: String,
    val inReplyTo: String?,
    val references: String?,
    val messageId: String,
    val attachments: List<OutgoingFile> = emptyList(),
)

data class OutgoingFile(val path: String, val filename: String, val mimeType: String)

/**
 * IMAP + SMTP on JavaMail for Android (port of the `mailyo-imap` native
 * module). Stores are cached per account; one operation at a time per account.
 */
object ImapClient {
    private val stores = ConcurrentHashMap<String, IMAPStore>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    fun isGmail(config: ServerConfig) = config.host.lowercase().let { it == "imap.gmail.com" || it == "smtp.gmail.com" }

    private suspend fun <T> io(block: suspend () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: MailError) {
            throw e
        } catch (e: AuthenticationFailedException) {
            throw MailError("AUTH", "Identifiant ou mot de passe refusé par le serveur", e)
        } catch (e: MessagingException) {
            throw MailError("IMAP", e.message ?: "Erreur du serveur de messagerie", e)
        }
    }

    private fun key(c: ServerConfig) = "${c.username.lowercase()}@${c.host.lowercase()}:${c.port}"

    private fun imapProperties(c: ServerConfig) = Properties().apply {
        val protocol = if (c.security == Security.SSL) "imaps" else "imap"
        put("mail.store.protocol", protocol)
        put("mail.$protocol.host", c.host)
        put("mail.$protocol.port", c.port.toString())
        put("mail.$protocol.connectiontimeout", "20000")
        put("mail.$protocol.timeout", "60000")
        put("mail.$protocol.writetimeout", "60000")
        put("mail.$protocol.partialfetch", "true") // attachments stream by 1 MB chunks, never whole in memory
        put("mail.$protocol.fetchsize", "1048576")
        if (c.security == Security.SSL) put("mail.imaps.ssl.checkserveridentity", "true")
        if (c.security == Security.STARTTLS) {
            put("mail.imap.starttls.enable", "true")
            put("mail.imap.starttls.required", "true")
            put("mail.imap.ssl.checkserveridentity", "true")
        }
    }

    private fun smtpSession(c: ServerConfig): Session = Session.getInstance(
        Properties().apply {
            put("mail.smtp.host", c.host)
            put("mail.smtp.port", c.port.toString())
            put("mail.smtp.auth", "true")
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "60000")
            put("mail.smtp.writetimeout", "120000")
            when (c.security) {
                Security.SSL -> { put("mail.smtp.ssl.enable", "true"); put("mail.smtp.ssl.checkserveridentity", "true") }
                Security.STARTTLS -> {
                    put("mail.smtp.starttls.enable", "true"); put("mail.smtp.starttls.required", "true")
                    put("mail.smtp.ssl.checkserveridentity", "true")
                }
                Security.NONE -> {}
            }
        },
    )

    /** A fresh connection for the real-time service (never shared with the app). */
    fun openStore(c: ServerConfig): IMAPStore {
        val session = Session.getInstance(imapProperties(c))
        val store = session.getStore(if (c.security == Security.SSL) "imaps" else "imap") as IMAPStore
        store.connect(c.host, c.port, c.username, c.password)
        return store
    }

    private suspend fun <T> withStore(c: ServerConfig, block: (IMAPStore) -> T): T {
        val k = key(c)
        return locks.getOrPut(k) { Mutex() }.withLock {
            var store = stores[k]
            if (store == null || !store.isConnected) {
                runCatching { store?.close() }
                val created = try {
                    openStore(c)
                } catch (e: AuthenticationFailedException) {
                    throw MailError("AUTH", "Identifiant ou mot de passe refusé par le serveur", e)
                } catch (e: MessagingException) {
                    throw MailError("CONNECT", "Connexion au serveur impossible (${e.message})", e)
                }
                stores[k] = created
                store = created
            }
            block(store!!)
        }
    }

    private suspend fun <T> withFolder(c: ServerConfig, name: String, mode: Int = Folder.READ_ONLY, block: (IMAPFolder) -> T): T =
        try {
            withFolderOnce(c, name, mode, block)
        } catch (e: Exception) {
            // A connection the network dropped (wifi to 4G, phone asleep) still says it
            // is connected: the first command fails. Forget it, try once on a fresh one.
            if (!isConnectionLost(e)) throw e
            work.flamme.wouahmail.CrashLog.note("connexion perdue, reconnexion")
            drop(c)
            withFolderOnce(c, name, mode, block)
        }

    private suspend fun <T> withFolderOnce(c: ServerConfig, name: String, mode: Int, block: (IMAPFolder) -> T): T =
        withStore(c) { store ->
            val folder = store.getFolder(name) as IMAPFolder
            folder.open(mode)
            try { block(folder) } finally { runCatching { folder.close(false) } }
        }

    /** Close and forget the cached connection of this account. */
    private fun drop(c: ServerConfig) {
        stores.remove(key(c))?.let { runCatching { it.close() } }
    }

    /** Log in to IMAP and SMTP; AUTH / CONNECT errors carry a readable message. */
    suspend fun testConnection(imap: ServerConfig, smtp: ServerConfig) = io {
        withStore(imap) { it.getFolder("INBOX").exists() }
        val transport = smtpSession(smtp).getTransport("smtp")
        try {
            transport.connect(smtp.host, smtp.port, smtp.username, smtp.password)
        } catch (e: AuthenticationFailedException) {
            throw MailError("AUTH", "SMTP : identifiant ou mot de passe refusé", e)
        } catch (e: MessagingException) {
            throw MailError("CONNECT", "SMTP : connexion impossible (${e.message})", e)
        } finally {
            runCatching { transport.close() }
        }
        true
    }

    suspend fun listFolders(imap: ServerConfig): List<NativeFolder> = io {
        withStore(imap) { store ->
            store.defaultFolder.list("*").filterIsInstance<IMAPFolder>()
                .filter { (it.type and Folder.HOLDS_MESSAGES) != 0 }
                .map { NativeFolder(it.fullName, it.name, it.attributes.toList()) }
        }
    }

    /** New mail: initial sync (lastUid < 0) = newest `limit`; otherwise UIDs above lastUid, oldest first. */
    suspend fun fetchMessages(imap: ServerConfig, folderName: String, lastUid: Long, limit: Int): FetchResult = io {
        withFolder(imap, folderName) { folder ->
            val messages: Array<Message> = if (lastUid < 0) {
                val count = folder.messageCount
                if (count == 0) emptyArray() else folder.getMessages(maxOf(1, count - limit + 1), count)
            } else {
                folder.getMessagesByUID(lastUid + 1, UIDFolder.LASTUID)
                    .filter { folder.getUID(it) > lastUid }.take(limit).toTypedArray()
            }
            FetchResult(folder.uidValidity, describe(folder, messages))
        }
    }

    /**
     * UIDs to fetch, oldest first: initial sync (lastUid < 0) = the newest `limit`
     * received since `sinceMs` (all of them when null); otherwise every UID above lastUid.
     * Only UIDs travel here; the mails come by batches with [fetchByUids].
     */
    /** UIDVALIDITY and the UIDs of the `limit` newest mails of the folder (UIDs only: cheap). */
    suspend fun listNewestUids(imap: ServerConfig, folderName: String, limit: Int): Pair<Long, List<Long>> = io {
        withFolder(imap, folderName) { folder ->
            val n = folder.messageCount
            if (n <= 0) return@withFolder folder.uidValidity to emptyList()
            val messages = folder.getMessages(maxOf(1, n - limit + 1), n)
            folder.fetch(messages, FetchProfile().apply { add(UIDFolder.FetchProfileItem.UID) })
            folder.uidValidity to messages.filterNotNull().map { folder.getUID(it) }.filter { it > 0 }.sorted()
        }
    }

    /** Full description (bodies, attachment list) of the given UIDs, in one folder session. */
    suspend fun fetchByUids(imap: ServerConfig, folderName: String, uids: List<Long>): List<NativeMessage> = io {
        if (uids.isEmpty()) return@io emptyList()
        withFolder(imap, folderName) { folder ->
            describe(folder, folder.getMessagesByUID(uids.toLongArray()).filterNotNull().toTypedArray())
        }
    }

    /** Up to `limit` messages just below `beforeUid` (infinite scroll), newest first. */
    suspend fun fetchOlder(imap: ServerConfig, folderName: String, beforeUid: Long, limit: Int): List<NativeMessage> = io {
        withFolder(imap, folderName) { folder ->
            if (beforeUid <= 1) return@withFolder emptyList()
            // UIDs have gaps (Gmail labels…): list them all below the cursor, keep the newest.
            val older = folder.getMessagesByUID(1, beforeUid - 1).filterNotNull().toTypedArray()
            if (older.isEmpty()) return@withFolder emptyList()
            folder.fetch(older, FetchProfile().apply { add(UIDFolder.FetchProfileItem.UID) })
            val candidates = older.sortedByDescending { folder.getUID(it) }.take(limit)
            describe(folder, candidates.toTypedArray())
        }
    }

    /** Read / starred state of every message from `minUid` on (changes made elsewhere). */
    suspend fun fetchFlags(imap: ServerConfig, folderName: String, minUid: Long): List<FlagState> = io {
        withFolder(imap, folderName) { folder ->
            val messages = folder.getMessagesByUID(maxOf(1L, minUid), UIDFolder.LASTUID).filterNotNull().toTypedArray()
            if (messages.isEmpty()) return@withFolder emptyList()
            folder.fetch(messages, FetchProfile().apply { add(FetchProfile.Item.FLAGS); add(UIDFolder.FetchProfileItem.UID) })
            messages.map { FlagState(folder.getUID(it), it.isSet(Flags.Flag.SEEN), it.isSet(Flags.Flag.FLAGGED)) }
        }
    }

    /**
     * Gmail's own inbox tabs over IMAP: `UID SEARCH UID a:b X-GM-RAW "category:x"`
     * for each category. Returns uid → category (primary when in none).
     */
    suspend fun gmailCategories(imap: ServerConfig, folderName: String, uids: List<Long>): Map<Long, MailCategory> = io {
        if (uids.isEmpty() || !isGmail(imap)) return@io emptyMap()
        withFolder(imap, folderName) { folder ->
            val range = "${uids.min()}:${uids.max()}"
            val wanted = uids.toSet()
            val result = HashMap<Long, MailCategory>()
            for (category in listOf(MailCategory.SOCIAL, MailCategory.PROMOTIONS, MailCategory.UPDATES, MailCategory.FORUMS)) {
                val found = folder.doCommand { protocol ->
                    val args = Argument().apply { writeAtom("UID"); writeAtom(range); writeAtom("X-GM-RAW"); writeString("category:${category.key}") }
                    val responses = protocol.command("UID SEARCH", args)
                    val list = ArrayList<Long>()
                    for (r in responses) {
                        val ir = r as? IMAPResponse ?: continue
                        if (!ir.keyEquals("SEARCH")) continue
                        while (true) {
                            val n = ir.readLong()
                            if (n < 0) break
                            list.add(n)
                        }
                    }
                    list
                } as List<*>
                found.filterIsInstance<Long>().filter { it in wanted }.forEach { result.putIfAbsent(it, category) }
            }
            uids.forEach { result.putIfAbsent(it, MailCategory.PRIMARY) }
            result
        }
    }

    suspend fun setFlag(imap: ServerConfig, folderName: String, uid: Long, flagged: Boolean, value: Boolean) = io {
        withFolder(imap, folderName, Folder.READ_WRITE) { folder ->
            val message = folder.getMessageByUID(uid) ?: return@withFolder false
            message.setFlag(if (flagged) Flags.Flag.FLAGGED else Flags.Flag.SEEN, value)
            true
        }
    }

    /** Move a message (MOVE when supported, else COPY + delete). */
    suspend fun moveMessage(imap: ServerConfig, fromFolder: String, uid: Long, toFolder: String) = io {
        withFolder(imap, fromFolder, Folder.READ_WRITE) { folder ->
            val message = folder.getMessageByUID(uid) ?: return@withFolder false
            val target = folder.store.getFolder(toFolder)
            if (!target.exists()) throw MailError("NO_FOLDER", "Dossier introuvable : $toFolder")
            try {
                folder.moveMessages(arrayOf(message), target)
            } catch (e: MessagingException) {
                folder.copyMessages(arrayOf(message), target)
                message.setFlag(Flags.Flag.DELETED, true)
                folder.expunge(arrayOf(message))
            }
            true
        }
    }

    /** Delete for good every message of a folder (« Vider la corbeille »). */
    suspend fun emptyFolder(imap: ServerConfig, folderName: String): Int = io {
        withFolder(imap, folderName, Folder.READ_WRITE) { folder ->
            val messages = folder.messages
            if (messages.isNotEmpty()) {
                folder.setFlags(messages, Flags(Flags.Flag.DELETED), true)
                folder.expunge()
            }
            messages.size
        }
    }

    /** Raw bytes of one attachment, addressed by its MIME part path, written to `target`. */
    suspend fun downloadAttachment(imap: ServerConfig, folderName: String, uid: Long, partPath: String, target: File) = io {
        withFolder(imap, folderName) { folder ->
            val message = folder.getMessageByUID(uid) ?: throw MailError("NOT_FOUND", "Message introuvable sur le serveur")
            val part = findPart(message, partPath) ?: throw MailError("NOT_FOUND", "Pièce jointe introuvable")
            target.parentFile?.mkdirs()
            part.inputStream.use { input -> target.outputStream().use { input.copyTo(it) } }
            target
        }
    }

    suspend fun fetchHeaders(imap: ServerConfig, folderName: String, uid: Long, names: List<String>): Map<String, String?> = io {
        withFolder(imap, folderName) { folder ->
            val message = folder.getMessageByUID(uid) ?: return@withFolder emptyMap()
            names.associateWith { message.getHeader(it)?.firstOrNull() }
        }
    }

    /**
     * Send through SMTP, then store a copy in the Sent folder (not for Gmail,
     * which files sent mail by itself).
     */
    suspend fun send(smtp: ServerConfig, imap: ServerConfig, sentFolder: String?, mail: OutgoingMail) = io {
        val session = smtpSession(smtp)
        val message = object : MimeMessage(session) {
            override fun updateMessageID() = setHeader("Message-ID", mail.messageId)
        }
        message.setFrom(InternetAddress(mail.from.address, mail.from.name.ifEmpty { null }, "UTF-8"))
        fun addresses(list: List<EmailAddress>): Array<Address> =
            list.map { InternetAddress(it.address, it.name.ifEmpty { null }.takeIf { n -> n != it.address }, "UTF-8") }.toTypedArray()
        message.setRecipients(Message.RecipientType.TO, addresses(mail.to))
        if (mail.cc.isNotEmpty()) message.setRecipients(Message.RecipientType.CC, addresses(mail.cc))
        if (mail.bcc.isNotEmpty()) message.setRecipients(Message.RecipientType.BCC, addresses(mail.bcc))
        message.setSubject(mail.subject, "UTF-8")
        message.sentDate = Date()
        mail.inReplyTo?.let { message.setHeader("In-Reply-To", it) }
        mail.references?.let { message.setHeader("References", MimeUtility.fold(12, it)) }
        message.setHeader("X-Mailer", "Wouah Mail")
        if (mail.attachments.isEmpty()) {
            message.setText(mail.bodyText, "UTF-8")
        } else {
            val multipart = MimeMultipart("mixed")
            multipart.addBodyPart(MimeBodyPart().apply { setText(mail.bodyText, "UTF-8") })
            for (file in mail.attachments) {
                multipart.addBodyPart(MimeBodyPart().apply {
                    dataHandler = DataHandler(FileDataSource(File(file.path)))
                    fileName = MimeUtility.encodeText(file.filename, "UTF-8", null)
                    setHeader("Content-Type", "${file.mimeType}; name=\"${MimeUtility.encodeText(file.filename, "UTF-8", null)}\"")
                    disposition = Part.ATTACHMENT
                })
            }
            message.setContent(multipart)
        }
        message.saveChanges()
        val envelope = addresses(mail.to + mail.cc + mail.bcc)
        val transport = session.getTransport("smtp")
        try {
            transport.connect(smtp.host, smtp.port, smtp.username, smtp.password)
            transport.sendMessage(message, envelope)
        } catch (e: AuthenticationFailedException) {
            throw MailError("AUTH", "SMTP : identifiant ou mot de passe refusé", e)
        } catch (e: MessagingException) {
            throw MailError("SEND", "Envoi impossible : ${e.message}", e)
        } finally {
            runCatching { transport.close() }
        }
        if (!isGmail(imap) && !sentFolder.isNullOrEmpty()) {
            runCatching {
                withFolder(imap, sentFolder, Folder.READ_WRITE) { folder ->
                    message.setFlag(Flags.Flag.SEEN, true)
                    folder.appendMessages(arrayOf(message))
                }
            }
        }
        true
    }

    suspend fun disconnect(imap: ServerConfig) = io {
        stores.remove(key(imap))?.let { runCatching { it.close() } }
        true
    }

    // ------------------------------------------------------------------ parsing

    private fun describe(folder: IMAPFolder, messages: Array<Message>): List<NativeMessage> {
        if (messages.isEmpty()) return emptyList()
        // 1 round trip: envelope, flags, structure (BODYSTRUCTURE) and the threading headers.
        folder.fetch(messages, FetchProfile().apply {
            add(FetchProfile.Item.ENVELOPE); add(FetchProfile.Item.FLAGS); add(FetchProfile.Item.CONTENT_INFO)
            add(UIDFolder.FetchProfileItem.UID)
            listOf("References", "In-Reply-To", "Message-ID", "List-Unsubscribe", "List-Unsubscribe-Post").forEach(::add)
        })
        // The text bodies of the whole batch, grouped by MIME section: one command per
        // section shape (« part 1.2 of these 50 mails ») instead of one per mail.
        val plans = messages.mapNotNull { m -> runCatching { (m as IMAPMessage) to planBodies(m) }.getOrNull() }
        val prefetched = runCatching { prefetchBodies(folder, plans) }.getOrElse { emptyMap() }
        return plans.mapNotNull { (m, plan) -> runCatching { describeOne(folder, m, plan, prefetched) }.getOrNull() }
    }

    /** A text body to read: its MIME section, transfer encoding and charset. */
    private class TextPart(val section: String, val part: Part, val html: Boolean) {
        val encoding: String? = runCatching { (part as? MimeBodyPart)?.encoding ?: (part as? MimeMessage)?.encoding }.getOrNull()
        val charset: String? = runCatching { javax.mail.internet.ContentType(part.contentType).getParameter("charset") }.getOrNull()
    }

    private class BodyPlan {
        var text: TextPart? = null
        var html: TextPart? = null
        val attachments = ArrayList<NativeAttachment>()
    }

    /**
     * Walk the structure (from BODYSTRUCTURE, nothing downloaded): first
     * text/plain and text/html bodies; every other leaf is an attachment.
     */
    private fun planBodies(message: IMAPMessage): BodyPlan {
        val plan = BodyPlan()
        fun walk(part: Part, path: String) {
            if (runCatching { part.isMimeType("multipart/*") }.getOrDefault(false)) {
                val content = runCatching { part.content }.getOrNull()
                if (content is Multipart) {
                    for (i in 0 until content.count) walk(content.getBodyPart(i), if (path.isEmpty()) "${i + 1}" else "$path.${i + 1}")
                    return
                }
            }
            val disposition = runCatching { part.disposition }.getOrNull()
            val filename = runCatching { part.fileName }.getOrNull()?.let { runCatching { MimeUtility.decodeText(it) }.getOrDefault(it) }
            val isAttachment = Part.ATTACHMENT.equals(disposition, true) || !filename.isNullOrEmpty()
            if (!isAttachment && runCatching { part.isMimeType("text/*") }.getOrDefault(false)) {
                // A single-part message is section 1 of itself.
                val section = path.ifEmpty { "1" }
                if (plan.text == null && part.isMimeType("text/plain")) plan.text = TextPart(section, part, html = false)
                else if (plan.html == null && part.isMimeType("text/html")) plan.html = TextPart(section, part, html = true)
                return
            }
            val mime = runCatching { part.contentType.substringBefore(';').trim().lowercase() }.getOrDefault("application/octet-stream")
            val size = runCatching { part.size }.getOrDefault(-1)
            plan.attachments.add(NativeAttachment(filename ?: "Pièce jointe", mime, if (size > 0) (size * 3L / 4L) else 0L, path.ifEmpty { "1" }))
        }
        walk(message, "")
        return plan
    }

    /** uid → section → raw bytes, fetched with one `UID FETCH set (BODY.PEEK[section])` per section. */
    private fun prefetchBodies(folder: IMAPFolder, plans: List<Pair<IMAPMessage, BodyPlan>>): Map<Long, Map<String, ByteArray>> {
        val wanted = HashMap<String, MutableList<Long>>()
        for ((m, plan) in plans) {
            val uid = folder.getUID(m)
            listOfNotNull(plan.text, plan.html).forEach { wanted.getOrPut(it.section) { ArrayList() }.add(uid) }
        }
        val result = HashMap<Long, MutableMap<String, ByteArray>>()
        for ((section, uids) in wanted) {
            val set = uids.sorted().joinToString(",")
            val responses = folder.doCommand { protocol -> protocol.command("UID FETCH $set (UID BODY.PEEK[$section])", null) } as Array<*>
            for (r in responses) {
                val fetch = r as? com.sun.mail.imap.protocol.FetchResponse ?: continue
                val uid = fetch.getItem(com.sun.mail.imap.protocol.UID::class.java)?.uid ?: continue
                val body = fetch.getItem(com.sun.mail.imap.protocol.BODY::class.java) ?: continue
                val bytes = body.byteArrayInputStream?.readBytes() ?: continue
                result.getOrPut(uid) { HashMap() }[section] = bytes
            }
        }
        return result
    }

    /** Decoded text of a body: from the prefetched bytes, else read on its own (one round trip). */
    private fun readText(uid: Long, text: TextPart?, prefetched: Map<Long, Map<String, ByteArray>>): String? {
        text ?: return null
        val raw = prefetched[uid]?.get(text.section)
        if (raw != null) {
            runCatching {
                val decoded = (if (text.encoding.isNullOrBlank()) raw.inputStream() else MimeUtility.decode(raw.inputStream(), text.encoding)).readBytes()
                val charset = runCatching { java.nio.charset.Charset.forName(MimeUtility.javaCharset(text.charset ?: "UTF-8")) }.getOrDefault(Charsets.UTF_8)
                return String(decoded, charset)
            }
        }
        return runCatching { text.part.content as? String }.getOrNull()
    }

    private fun describeOne(folder: IMAPFolder, message: IMAPMessage, plan: BodyPlan, prefetched: Map<Long, Map<String, ByteArray>>): NativeMessage {
        val uid = folder.getUID(message)
        val from = message.from?.firstOrNull() as? InternetAddress
        return NativeMessage(
            uid = uid,
            messageId = message.getHeader("Message-ID")?.firstOrNull(),
            inReplyTo = message.getHeader("In-Reply-To")?.firstOrNull(),
            references = message.getHeader("References")?.firstOrNull()?.let { MimeUtility.unfold(it) },
            fromName = from?.personal ?: "",
            fromAddress = from?.address ?: "",
            to = addressList(message.getRecipients(Message.RecipientType.TO)),
            cc = addressList(message.getRecipients(Message.RecipientType.CC)),
            subject = message.subject ?: "",
            date = (message.receivedDate ?: message.sentDate)?.time ?: 0L,
            seen = message.isSet(Flags.Flag.SEEN),
            flagged = message.isSet(Flags.Flag.FLAGGED),
            text = readText(uid, plan.text, prefetched),
            html = readText(uid, plan.html, prefetched),
            attachments = plan.attachments,
            listUnsubscribe = message.getHeader("List-Unsubscribe")?.firstOrNull()?.let { MimeUtility.unfold(it) },
            listUnsubscribePost = message.getHeader("List-Unsubscribe-Post")?.firstOrNull(),
        )
    }

    private fun addressList(list: Array<Address>?): List<EmailAddress> =
        list.orEmpty().filterIsInstance<InternetAddress>().map { EmailAddress(it.personal ?: "", it.address ?: "") }

    private fun findPart(message: Message, path: String): Part? {
        var current: Part = message
        for (segment in path.split('.')) {
            val index = segment.toIntOrNull() ?: return null
            val content = current.content
            current = if (content is Multipart) {
                if (index < 1 || index > content.count) return null
                content.getBodyPart(index - 1)
            } else return if (index == 1) current else null
        }
        return current
    }
}

/** The network went away under the connection (not a server refusal). */
fun isConnectionLost(error: Throwable): Boolean {
    var e: Throwable? = error
    var depth = 0
    while (e != null && depth++ < 8) {
        if (e is java.net.SocketException || e is java.net.SocketTimeoutException || e is java.net.UnknownHostException ||
            e is javax.net.ssl.SSLException || e is java.io.EOFException ||
            e is com.sun.mail.iap.ConnectionException || e is javax.mail.StoreClosedException || e is javax.mail.FolderClosedException
        ) return true
        val next = if (e is javax.mail.MessagingException) e.nextException ?: e.cause else e.cause
        if (next === e) break
        e = next
    }
    return false
}
