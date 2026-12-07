package work.flamme.wouahmail.mail

import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.repairMojibake

/** A folder the app synchronises. */
data class RemoteFolder(val remoteFolderId: String, val name: String, val role: FolderRole)

data class RemoteAttachment(val filename: String, val mimeType: String, val sizeBytes: Long, val remotePartId: String)

/** A server message in the app's terms. */
data class RemoteMessage(
    val remoteUid: Long,
    val folderRemoteId: String,
    val messageIdHeader: String?,
    val inReplyTo: String?,
    val referencesHeader: String?,
    val senderName: String,
    val senderAddress: String,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val subject: String,
    val bodyText: String,
    val bodyHtml: String?,
    val receivedAt: Long,
    val isRead: Boolean,
    val isStarred: Boolean,
    val hasAttachments: Boolean,
    val attachments: List<RemoteAttachment>,
    val listUnsubscribe: String?,
    val listUnsubscribePost: String?,
    val category: MailCategory?,
)

data class RemoteChange(
    val folderRemoteId: String,
    val remoteUid: Long,
    val isRead: Boolean? = null,
    val isStarred: Boolean? = null,
    val removed: Boolean = false,
)

private val ATTRIBUTE_ROLES = mapOf(
    "\\sent" to FolderRole.SENT, "\\junk" to FolderRole.SPAM, "\\archive" to FolderRole.ARCHIVE,
    "\\all" to FolderRole.ARCHIVE, "\\trash" to FolderRole.TRASH, "\\drafts" to FolderRole.DRAFTS,
)

private val NAME_ROLES = listOf(
    Regex("^(sent|sent items|sent mail|sent messages|envoy[ée]s|messages envoy[ée]s|[ée]l[ée]ments envoy[ée]s|outbox)$", RegexOption.IGNORE_CASE) to FolderRole.SENT,
    Regex("^(spam|junk|junk e-?mail|bulk mail|courrier ind[ée]sirable|ind[ée]sirables|pourriel)$", RegexOption.IGNORE_CASE) to FolderRole.SPAM,
    Regex("^(archive|archives|all mail|tous les messages)$", RegexOption.IGNORE_CASE) to FolderRole.ARCHIVE,
    Regex("^(trash|deleted|deleted items|deleted messages|corbeille|bin|[ée]l[ée]ments supprim[ée]s)$", RegexOption.IGNORE_CASE) to FolderRole.TRASH,
    Regex("^(drafts|brouillons?)$", RegexOption.IGNORE_CASE) to FolderRole.DRAFTS,
)

/** Role of a folder: INBOX, then SPECIAL-USE attributes, then usual names (any language). */
fun folderRole(folder: NativeFolder): FolderRole {
    if (folder.fullName.equals("INBOX", ignoreCase = true)) return FolderRole.INBOX
    folder.attributes.firstNotNullOfOrNull { ATTRIBUTE_ROLES[it.lowercase()] }?.let { return it }
    val leaf = folder.name.replace(Regex("^\\[.*?][/.]?"), "")
    return NAME_ROLES.firstOrNull { it.first.matches(leaf) }?.second ?: FolderRole.CUSTOM
}

/** The folder playing each role (SPECIAL-USE checked before names). */
fun folderRoles(folders: List<NativeFolder>): Map<FolderRole, String> {
    val byRole = LinkedHashMap<FolderRole, String>()
    for (f in folders.sortedByDescending { it.attributes.isNotEmpty() }) {
        val role = folderRole(f)
        if (role != FolderRole.CUSTOM && role !in byRole) byRole[role] = f.fullName
    }
    return byRole
}

fun nativeToRemote(m: NativeMessage, folderRemoteId: String, category: MailCategory?) = RemoteMessage(
    remoteUid = m.uid,
    folderRemoteId = folderRemoteId,
    messageIdHeader = m.messageId,
    inReplyTo = m.inReplyTo,
    referencesHeader = m.references,
    senderName = repairMojibake(m.fromName),
    senderAddress = m.fromAddress,
    to = m.to.map { EmailAddress(repairMojibake(it.name), it.address) },
    cc = m.cc.map { EmailAddress(repairMojibake(it.name), it.address) },
    subject = repairMojibake(m.subject),
    bodyText = m.text ?: "",
    bodyHtml = m.html,
    receivedAt = m.date,
    isRead = m.seen,
    isStarred = m.flagged,
    hasAttachments = m.attachments.isNotEmpty(),
    attachments = m.attachments.map { RemoteAttachment(repairMojibake(it.filename), it.mimeType, it.size, it.partPath) },
    listUnsubscribe = m.listUnsubscribe ?: "",
    listUnsubscribePost = m.listUnsubscribePost,
    category = category,
)

private val FOLDER_NAMES = mapOf(FolderRole.INBOX to "Boîte de réception", FolderRole.SENT to "Envoyés", FolderRole.SPAM to "Spam")
private val SYNCED_ROLES = listOf(FolderRole.INBOX, FolderRole.SENT, FolderRole.SPAM)

/**
 * IMAP/SMTP provider of one account (Gmail with an app password, Yahoo,
 * iCloud, Orange…). Folders are recognised by their SPECIAL-USE flags.
 */
class ImapProvider(
    val emailAddress: String,
    private val loadConfig: () -> ImapAccountConfig?,
    /** IMAP UIDs are per folder: the folder holding a stored message. */
    private val lookupFolder: (Long) -> String?,
) {
    private var roles: Map<FolderRole, String>? = null

    private fun config() = loadConfig() ?: throw MailError("NO_CREDENTIALS", "Identifiants introuvables : reconnectez le compte.")
    val imap get() = config().imapServer
    val smtp get() = config().smtpServer
    val isGmail get() = ImapClient.isGmail(imap)

    suspend fun folderRoles(): Map<FolderRole, String> {
        roles?.let { return it }
        val found = folderRoles(ImapClient.listFolders(imap)).toMutableMap()
        found.putIfAbsent(FolderRole.INBOX, "INBOX")
        roles = found
        return found
    }

    suspend fun listFolders(): List<RemoteFolder> {
        val r = folderRoles()
        return SYNCED_ROLES.mapNotNull { role -> r[role]?.let { RemoteFolder(it, FOLDER_NAMES[role] ?: role.key, role) } }
    }

    /** Category of each message: Gmail's own tabs, else our own rules (bulk mail, social sites, notifications). */
    private suspend fun categorize(folder: String, role: FolderRole, messages: List<NativeMessage>): Map<Long, MailCategory?> {
        if (role != FolderRole.INBOX && role != FolderRole.SPAM) return messages.associate { it.uid to null }
        val gmail = if (isGmail) runCatching { ImapClient.gmailCategories(imap, folder, messages.map { it.uid }) }.getOrNull() else null
        return messages.associate { m -> m.uid to (gmail?.get(m.uid) ?: guessCategory(m)) }
    }

    /**
     * UIDs of the mail to bring in, oldest first, with the folder's UIDVALIDITY.
     * A changed UIDVALIDITY means the server renumbered the folder: start over.
     */
    /** UIDVALIDITY and UIDs of the `limit` newest mails of the folder. */
    suspend fun listNewestUids(folder: RemoteFolder, limit: Int): Pair<Long, List<Long>> =
        ImapClient.listNewestUids(imap, folder.remoteFolderId, limit)

    /** One batch of mail, described and categorised, oldest first. */
    suspend fun fetchByUids(folder: RemoteFolder, uids: List<Long>): List<RemoteMessage> {
        val messages = ImapClient.fetchByUids(imap, folder.remoteFolderId, uids)
        val categories = categorize(folder.remoteFolderId, folder.role, messages)
        return messages.map { nativeToRemote(it, folder.remoteFolderId, categories[it.uid]) }.sortedBy { it.remoteUid }
    }

    suspend fun fetchOlder(folder: RemoteFolder, beforeUid: Long, limit: Int): List<RemoteMessage> {
        val older = ImapClient.fetchOlder(imap, folder.remoteFolderId, beforeUid, limit)
        val categories = categorize(folder.remoteFolderId, folder.role, older)
        return older.map { nativeToRemote(it, folder.remoteFolderId, categories[it.uid]) }
    }

    private suspend fun <T> withMessage(uid: Long, action: suspend (ServerConfig, String) -> T): T =
        action(imap, lookupFolder(uid) ?: "INBOX")

    suspend fun setRead(uid: Long, read: Boolean) = withMessage(uid) { c, f -> ImapClient.setFlag(c, f, uid, flagged = false, value = read) }
    suspend fun star(uid: Long, starred: Boolean) = withMessage(uid) { c, f -> ImapClient.setFlag(c, f, uid, flagged = true, value = starred) }

    private suspend fun moveTo(uid: Long, role: FolderRole) {
        val target = folderRoles()[role] ?: throw MailError("NO_FOLDER", "Ce serveur n’a pas de dossier « ${role.key} ».")
        withMessage(uid) { c, f -> if (f == target) true else ImapClient.moveMessage(c, f, uid, target) }
    }

    suspend fun archive(uid: Long) = moveTo(uid, FolderRole.ARCHIVE)
    suspend fun unarchive(uid: Long) = moveTo(uid, FolderRole.INBOX)
    suspend fun moveToTrash(uid: Long) = moveTo(uid, FolderRole.TRASH)
    suspend fun setSpam(uid: Long, spam: Boolean) = moveTo(uid, if (spam) FolderRole.SPAM else FolderRole.INBOX)
    suspend fun hasArchiveFolder() = folderRoles().containsKey(FolderRole.ARCHIVE)

    /** Read / starred state on the server; a UID the server no longer has was deleted or moved. */
    suspend fun fetchChanges(folders: List<Pair<String, List<Long>>>): List<RemoteChange> {
        val changes = ArrayList<RemoteChange>()
        for ((folder, uids) in folders) {
            if (uids.isEmpty()) continue
            val server = ImapClient.fetchFlags(imap, folder, uids.min()).associateBy { it.uid }
            for (uid in uids) {
                val entry = server[uid]
                changes.add(if (entry != null) RemoteChange(folder, uid, entry.seen, entry.flagged) else RemoteChange(folder, uid, removed = true))
            }
        }
        return changes
    }

    suspend fun listTrash(limit: Int): List<RemoteMessage> {
        val trash = folderRoles()[FolderRole.TRASH] ?: return emptyList()
        return ImapClient.fetchMessages(imap, trash, -1, limit).messages.map { nativeToRemote(it, trash, null) }.sortedByDescending { it.receivedAt }
    }

    /** Moved back to the inbox: it gets a new UID there, the next sync fetches it. */
    suspend fun restoreFromTrash(message: RemoteMessage) {
        ImapClient.moveMessage(imap, message.folderRemoteId, message.remoteUid, folderRoles()[FolderRole.INBOX] ?: "INBOX")
    }

    suspend fun emptyTrash(): Int {
        val trash = folderRoles()[FolderRole.TRASH] ?: throw MailError("NO_FOLDER", "Corbeille introuvable sur ce serveur.")
        return ImapClient.emptyFolder(imap, trash)
    }

    suspend fun downloadAttachment(uid: Long, partPath: String, target: java.io.File) =
        withMessage(uid) { c, f -> ImapClient.downloadAttachment(c, f, uid, partPath, target) }

    suspend fun fetchUnsubscribeHeaders(uid: Long): Pair<String?, String?> {
        val h = withMessage(uid) { c, f -> ImapClient.fetchHeaders(c, f, uid, listOf("List-Unsubscribe", "List-Unsubscribe-Post")) }
        return h["List-Unsubscribe"] to h["List-Unsubscribe-Post"]
    }

    suspend fun send(mail: OutgoingMail) {
        val sent = runCatching { folderRoles()[FolderRole.SENT] }.getOrNull()
        ImapClient.send(smtp, imap, sent, mail)
    }
}

private val SOCIAL_DOMAINS = listOf(
    "facebook", "facebookmail", "linkedin", "instagram", "twitter", "x.com", "tiktok", "pinterest",
    "snapchat", "youtube", "reddit", "whatsapp", "telegram", "discord", "tumblr", "threads.net", "mastodon",
)
private val NOTIFICATION_HINTS = Regex(
    "(facture|invoice|reçu|receipt|commande|order|livraison|delivery|expédi|shipped|code|verification|vérification|" +
        "confirm|mot de passe|password|sécurité|security|alerte|alert|rappel|reminder|rendez-vous|appointment|paiement|payment)",
    RegexOption.IGNORE_CASE,
)
private val AUTOMATED_LOCAL = Regex("^(no[._-]?reply|noreply|do[._-]?not[._-]?reply|notifications?|alerts?|info|news|newsletter|mailer|bounce|support|service|team|hello)([._+-].*)?$")

/**
 * Category for servers without Gmail's tabs: social sites, automated
 * notifications, bulk mail (List-Unsubscribe or mailing list), else personal.
 */
fun guessCategory(m: NativeMessage): MailCategory {
    val from = m.fromAddress.lowercase()
    val domain = from.substringAfter('@')
    val local = from.substringBefore('@')
    if (SOCIAL_DOMAINS.any { domain.contains(it) }) return MailCategory.SOCIAL
    val automated = AUTOMATED_LOCAL.matches(local)
    if (!m.listUnsubscribe.isNullOrBlank()) {
        return if (automated && NOTIFICATION_HINTS.containsMatchIn(m.subject)) MailCategory.UPDATES else MailCategory.PROMOTIONS
    }
    if (automated) return MailCategory.UPDATES
    return MailCategory.PRIMARY
}
