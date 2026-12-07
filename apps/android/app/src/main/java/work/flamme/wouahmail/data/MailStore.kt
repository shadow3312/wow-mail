package work.flamme.wouahmail.data

import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.ConversationFilter
import work.flamme.wouahmail.core.ConversationTab
import work.flamme.wouahmail.core.DownloadState
import work.flamme.wouahmail.core.Draft
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.Folder
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.LastMessage
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.NameRow
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.RuleAction
import work.flamme.wouahmail.core.RuleMatchType
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.SyncStatus
import work.flamme.wouahmail.core.Thread
import work.flamme.wouahmail.core.ThreadSummary
import work.flamme.wouahmail.core.VibrationMode
import work.flamme.wouahmail.core.buildFtsQuery
import work.flamme.wouahmail.core.repairMojibake

/** Options of the conversation list (same semantics as the React Native app). */
data class ListOptions(
    val accountId: String? = null,
    val includeArchived: Boolean = false,
    val archivedOnly: Boolean = false,
    val tab: ConversationTab? = null,
    val category: MailCategory? = null,
    val filter: ConversationFilter? = null,
    val folderRole: FolderRole? = null,
    val starredOnly: Boolean = false,
    val limit: Int = -1,
    val offset: Int = 0,
)

data class ConversationCounts(val all: Int, val unread: Int, val attachments: Int, val spam: Int)
data class Correspondence(val received: Int, val sent: Int, val firstAt: Long?, val lastAt: Long?)
data class Correspondent(val name: String, val address: String, var count: Int, var lastAt: Long)
data class MailingSender(
    val address: String, val name: String, val count: Int, val lastAt: Long,
    val messageId: String, val accountId: String, val listUnsubscribe: String, val listUnsubscribePost: String?,
)
data class SentPlaceholder(
    val id: String, val threadId: String, val messageIdHeader: String?, val senderAddress: String,
    val subject: String, val bodyText: String, val receivedAt: Long,
)
data class PendingOperation(
    val id: String, val accountId: String, val messageId: String?, val type: String,
    val payload: String, val createdAt: Long, val retryCount: Int, val status: String, val lastError: String?,
)

/**
 * Every repository of the app on one SQL connection. Port of
 * `apps/mail/src/data/repositories/` (SQL kept as close as possible).
 */
class MailStore(val sql: Sql) {

    // ------------------------------------------------------------------ accounts

    private fun mapAccount(r: Row) = Account(
        id = r.str("id"), provider = r.str("provider"), emailAddress = r.str("email_address"),
        displayName = r.str("display_name"), syncEnabled = r.bool("sync_enabled"),
        lastSyncAt = r.longOrNull("last_sync_at"),
        syncStatus = runCatching { SyncStatus.valueOf(r.str("sync_status")) }.getOrDefault(SyncStatus.IDLE),
        createdAt = r.long("created_at"),
    )

    fun insertAccount(a: Account) {
        sql.run(
            "INSERT OR REPLACE INTO accounts (id, provider, email_address, display_name, sync_enabled, last_sync_at, sync_status, created_at) VALUES (?,?,?,?,?,?,?,?)",
            a.id, a.provider, a.emailAddress, a.displayName, a.syncEnabled, a.lastSyncAt, a.syncStatus, a.createdAt,
        )
    }

    fun getAccount(id: String) = sql.first("SELECT * FROM accounts WHERE id = ?", id)?.let(::mapAccount)
    fun listAccounts() = sql.query("SELECT * FROM accounts ORDER BY created_at ASC").map(::mapAccount)

    fun updateAccountSyncStatus(id: String, status: SyncStatus, lastSyncAt: Long?) {
        sql.run("UPDATE accounts SET sync_status = ?, last_sync_at = ? WHERE id = ?", status, lastSyncAt, id)
    }

    fun setAccountDisplayName(id: String, name: String) {
        sql.run("UPDATE accounts SET display_name = ? WHERE id = ?", name, id)
    }

    /** Remove an account and everything stored for it. */
    fun deleteAccount(id: String) = sql.transaction {
        sql.run("DELETE FROM attachments WHERE message_id IN (SELECT id FROM messages WHERE account_id = ?)", id)
        sql.run("DELETE FROM messages WHERE account_id = ?", id)
        sql.run("DELETE FROM threads WHERE account_id = ?", id)
        sql.run("DELETE FROM folders WHERE account_id = ?", id)
        sql.run("DELETE FROM drafts WHERE account_id = ?", id)
        sql.run("DELETE FROM pending_operations WHERE account_id = ?", id)
        sql.run("DELETE FROM notification_rules WHERE account_id = ?", id)
        sql.run("DELETE FROM accounts WHERE id = ?", id)
    }

    // ------------------------------------------------------------------- folders

    private fun mapFolder(r: Row) = Folder(
        id = r.str("id"), accountId = r.str("account_id"), remoteFolderId = r.str("remote_folder_id"),
        name = r.str("name"), role = FolderRole.of(r.str("role")),
        lastUidValidity = r.longOrNull("last_uid_validity"), lastSyncedUid = r.longOrNull("last_synced_uid"),
    )

    fun upsertFolder(f: Folder) {
        val changed = sql.run(
            "UPDATE folders SET account_id = ?, remote_folder_id = ?, name = ?, role = ?, last_uid_validity = ?, last_synced_uid = ? WHERE id = ?",
            f.accountId, f.remoteFolderId, f.name, f.role.key, f.lastUidValidity, f.lastSyncedUid, f.id,
        )
        if (changed == 0) {
            sql.run(
                "INSERT OR IGNORE INTO folders (id, account_id, remote_folder_id, name, role, last_uid_validity, last_synced_uid) VALUES (?,?,?,?,?,?,?)",
                f.id, f.accountId, f.remoteFolderId, f.name, f.role.key, f.lastUidValidity, f.lastSyncedUid,
            )
        }
    }

    fun listFolders(accountId: String) = sql.query("SELECT * FROM folders WHERE account_id = ? ORDER BY name", accountId).map(::mapFolder)
    fun getFolder(id: String) = sql.first("SELECT * FROM folders WHERE id = ?", id)?.let(::mapFolder)
    fun getFolderByRole(accountId: String, role: FolderRole) =
        sql.first("SELECT * FROM folders WHERE account_id = ? AND role = ? LIMIT 1", accountId, role.key)?.let(::mapFolder)

    fun updateFolderSyncCursor(id: String, uidValidity: Long?, lastSyncedUid: Long?) {
        sql.run("UPDATE folders SET last_uid_validity = ?, last_synced_uid = ? WHERE id = ?", uidValidity, lastSyncedUid, id)
    }

    // ------------------------------------------------------------------ messages

    private fun mapMessage(r: Row) = Message(
        id = r.str("id"), accountId = r.str("account_id"), folderId = r.str("folder_id"),
        remoteUid = r.longOrNull("remote_uid"), messageIdHeader = r.strOrNull("message_id_header"),
        inReplyTo = r.strOrNull("in_reply_to"), referencesHeader = r.strOrNull("references_header"),
        threadId = r.str("thread_id"), senderName = repairMojibake(r.str("sender_name")),
        senderAddress = r.str("sender_address"), to = AddressJson.decode(r.strOrNull("to_json")),
        cc = AddressJson.decode(r.strOrNull("cc_json")), subject = repairMojibake(r.str("subject")),
        bodyText = r.str("body_text"), bodyHtmlSanitized = r.strOrNull("body_html_sanitized"),
        receivedAt = r.long("received_at"), isRead = r.bool("is_read"), isStarred = r.bool("is_starred"),
        hasAttachments = r.bool("has_attachments"),
        syncState = runCatching { SyncState.valueOf(r.str("sync_state")) }.getOrDefault(SyncState.SYNCED),
        category = MailCategory.of(r.strOrNull("category")),
        listUnsubscribe = r.strOrNull("list_unsubscribe"), listUnsubscribePost = r.strOrNull("list_unsubscribe_post"),
    )

    /**
     * Insert or update; an update keeps the stored category and unsubscribe
     * headers when the new copy has none (the same mail seen in Sent).
     */
    fun upsertMessage(m: Message) {
        val changed = sql.run(
            """UPDATE messages SET account_id = ?, folder_id = ?, remote_uid = ?, message_id_header = ?, in_reply_to = ?,
               references_header = ?, thread_id = ?, sender_name = ?, sender_address = ?, to_json = ?, cc_json = ?,
               subject = ?, body_text = ?, body_html_sanitized = ?, received_at = ?, is_read = ?, is_starred = ?,
               has_attachments = ?, sync_state = ?, category = COALESCE(?, category),
               list_unsubscribe = COALESCE(?, list_unsubscribe), list_unsubscribe_post = COALESCE(?, list_unsubscribe_post)
               WHERE id = ?""",
            m.accountId, m.folderId, m.remoteUid, m.messageIdHeader, m.inReplyTo, m.referencesHeader, m.threadId,
            m.senderName, m.senderAddress, AddressJson.encode(m.to), AddressJson.encode(m.cc), m.subject, m.bodyText,
            m.bodyHtmlSanitized, m.receivedAt, m.isRead, m.isStarred, m.hasAttachments, m.syncState,
            m.category?.key, m.listUnsubscribe, m.listUnsubscribePost, m.id,
        )
        if (changed == 0) {
            sql.run(
                """INSERT INTO messages (id, account_id, folder_id, remote_uid, message_id_header, in_reply_to, references_header,
                   thread_id, sender_name, sender_address, to_json, cc_json, subject, body_text, body_html_sanitized, received_at,
                   is_read, is_starred, has_attachments, sync_state, category, list_unsubscribe, list_unsubscribe_post)
                   VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)""",
                m.id, m.accountId, m.folderId, m.remoteUid, m.messageIdHeader, m.inReplyTo, m.referencesHeader, m.threadId,
                m.senderName, m.senderAddress, AddressJson.encode(m.to), AddressJson.encode(m.cc), m.subject, m.bodyText,
                m.bodyHtmlSanitized, m.receivedAt, m.isRead, m.isStarred, m.hasAttachments, m.syncState,
                m.category?.key, m.listUnsubscribe, m.listUnsubscribePost,
            )
        }
    }

    fun getMessage(id: String) = sql.first("SELECT * FROM messages WHERE id = ?", id)?.let(::mapMessage)
    fun listMessagesByThread(threadId: String) =
        sql.query("SELECT * FROM messages WHERE thread_id = ? ORDER BY received_at ASC, id ASC", threadId).map(::mapMessage)

    fun findMessageByRemoteUid(accountId: String, folderId: String, uid: Long) =
        sql.first("SELECT * FROM messages WHERE account_id = ? AND folder_id = ? AND remote_uid = ?", accountId, folderId, uid)?.let(::mapMessage)

    fun getOldestRemoteUid(folderId: String): Long? =
        sql.first("SELECT MIN(remote_uid) AS uid FROM messages WHERE folder_id = ? AND remote_uid IS NOT NULL", folderId)?.longOrNull("uid")

    /** Every server UID already stored for this folder. */
    fun folderRemoteUids(folderId: String): Set<Long> =
        sql.query("SELECT remote_uid FROM messages WHERE folder_id = ? AND remote_uid IS NOT NULL", folderId).map { it.long("remote_uid") }.toHashSet()

    fun listRecentFolderUids(folderId: String, limit: Int): List<Long> =
        sql.query("SELECT remote_uid FROM messages WHERE folder_id = ? AND remote_uid IS NOT NULL ORDER BY remote_uid DESC LIMIT $limit", folderId)
            .map { it.long("remote_uid") }

    fun setMessageRead(id: String, read: Boolean) { sql.run("UPDATE messages SET is_read = ? WHERE id = ?", read, id) }
    fun setMessageStarred(id: String, starred: Boolean) { sql.run("UPDATE messages SET is_starred = ? WHERE id = ?", starred, id) }
    fun setMessageSyncState(id: String, state: SyncState) { sql.run("UPDATE messages SET sync_state = ? WHERE id = ?", state, id) }
    fun setMessageRemoteUid(id: String, uid: Long?) { sql.run("UPDATE OR IGNORE messages SET remote_uid = ? WHERE id = ?", uid, id) }
    fun moveMessageToFolder(id: String, folderId: String) { sql.run("UPDATE OR IGNORE messages SET folder_id = ? WHERE id = ?", folderId, id) }
    fun setMessageThreadId(id: String, threadId: String) { sql.run("UPDATE messages SET thread_id = ? WHERE id = ?", threadId, id) }
    fun setMessageCategory(id: String, category: MailCategory?) { sql.run("UPDATE messages SET category = ? WHERE id = ?", category?.key, id) }

    fun deleteMessage(id: String) = sql.transaction {
        sql.run("DELETE FROM attachments WHERE message_id = ?", id)
        sql.run("DELETE FROM messages WHERE id = ?", id)
    }

    fun deleteMessagesInFolder(folderId: String) = sql.transaction {
        sql.run("DELETE FROM attachments WHERE message_id IN (SELECT id FROM messages WHERE folder_id = ?)", folderId)
        sql.run("DELETE FROM messages WHERE folder_id = ?", folderId)
    }

    /** Spam never counts towards the unread badge. */
    fun countUnread(accountId: String? = null): Int = sql.first(
        """SELECT COUNT(*) AS c FROM messages m WHERE m.is_read = 0 AND (? IS NULL OR m.account_id = ?)
           AND NOT EXISTS (SELECT 1 FROM folders f WHERE f.id = m.folder_id AND f.role = 'spam')""",
        accountId, accountId,
    )?.int("c") ?: 0

    /** Raw stored Message-ID header → thread id. */
    fun threadIdsByMessageIdHeader(accountId: String): Map<String, String> =
        sql.query("SELECT message_id_header, thread_id FROM messages WHERE account_id = ? AND message_id_header IS NOT NULL", accountId)
            .associate { it.str("message_id_header") to it.str("thread_id") }

    fun getCorrespondence(address: String): Correspondence {
        val needle = address.lowercase()
        val pattern = "%\"address\":\"${needle.replace(Regex("[%_]"), "")}\"%"
        val r = sql.first(
            """SELECT SUM(CASE WHEN lower(sender_address) = ? THEN 1 ELSE 0 END) AS received,
                      SUM(CASE WHEN lower(sender_address) <> ? THEN 1 ELSE 0 END) AS sent,
                      MIN(received_at) AS first_at, MAX(received_at) AS last_at
               FROM messages WHERE lower(sender_address) = ? OR lower(to_json) LIKE ? OR lower(cc_json) LIKE ?""",
            needle, needle, needle, pattern, pattern,
        )
        return Correspondence(r?.int("received") ?: 0, r?.int("sent") ?: 0, r?.longOrNull("first_at"), r?.longOrNull("last_at"))
    }

    /** Everyone mail was exchanged with, most recent first (JSON parsed in Kotlin: no JSON1 on old Android). */
    /** Everyone mail was exchanged with (senders, recipients, copies), latest first; one account or all. */
    fun listCorrespondents(selfAddresses: List<String>, limit: Int = 500, accountId: String? = null): List<Correspondent> {
        val self = selfAddresses.map { it.lowercase() }.toSet()
        val byAddress = LinkedHashMap<String, Correspondent>()
        fun add(nameRaw: String, addressRaw: String, at: Long) {
            val address = addressRaw.trim()
            val key = address.lowercase()
            if (!key.contains('@') || key in self) return
            val name = repairMojibake(nameRaw.trim())
            val current = byAddress[key]
            if (current == null) {
                byAddress[key] = Correspondent(if (name == address) "" else name, address, 1, at)
                return
            }
            current.count++
            if (at > current.lastAt) current.lastAt = at
            if (current.name.isEmpty() && name.isNotEmpty() && name != address) byAddress[key] = current.copy(name = name)
        }
        for (r in sql.query("SELECT sender_name, sender_address, to_json, cc_json, received_at FROM messages WHERE (? IS NULL OR account_id = ?)", accountId, accountId)) {
            val at = r.long("received_at")
            add(r.str("sender_name"), r.str("sender_address"), at)
            (AddressJson.decode(r.strOrNull("to_json")) + AddressJson.decode(r.strOrNull("cc_json"))).forEach { add(it.name, it.address, at) }
        }
        return byAddress.values.sortedByDescending { it.lastAt }.take(limit)
    }

    fun setUnsubscribeHeaders(id: String, listUnsubscribe: String?, post: String?) {
        sql.run("UPDATE messages SET list_unsubscribe = ?, list_unsubscribe_post = ? WHERE id = ?", listUnsubscribe ?: "", post, id)
    }

    fun listMailingSenders(): List<MailingSender> {
        val latest = """(SELECT x.%s FROM messages x WHERE lower(x.sender_address) = lower(m.sender_address)
               AND x.list_unsubscribe IS NOT NULL AND x.list_unsubscribe <> '' ORDER BY x.received_at DESC LIMIT 1)"""
        return sql.query(
            """SELECT lower(m.sender_address) AS address, MAX(m.sender_name) AS name, COUNT(*) AS count,
                      MAX(m.received_at) AS last_at, ${latest.format("id")} AS message_id, MAX(m.account_id) AS account_id,
                      ${latest.format("list_unsubscribe")} AS unsub, ${latest.format("list_unsubscribe_post")} AS unsub_post
               FROM messages m GROUP BY lower(m.sender_address) HAVING unsub IS NOT NULL ORDER BY count DESC, last_at DESC""",
        ).map {
            MailingSender(
                it.str("address"), repairMojibake(it.str("name")), it.int("count"), it.long("last_at"),
                it.str("message_id"), it.str("account_id"), it.str("unsub"), it.strOrNull("unsub_post"),
            )
        }
    }

    fun listMessagesMissingUnsubscribe(limit: Int = 200): List<Message> = sql.query(
        """SELECT * FROM messages WHERE list_unsubscribe IS NULL AND remote_uid IS NOT NULL
           AND lower(sender_address) NOT IN (SELECT lower(email_address) FROM accounts)
           ORDER BY received_at DESC LIMIT $limit""",
    ).map(::mapMessage)

    data class ThreadingRow(val id: String, val threadId: String, val messageIdHeader: String?, val inReplyTo: String?, val referencesHeader: String?, val subject: String)

    fun listThreadingRows(accountId: String) = sql.query(
        "SELECT id, thread_id, message_id_header, in_reply_to, references_header, subject FROM messages WHERE account_id = ? ORDER BY received_at ASC, id ASC",
        accountId,
    ).map { ThreadingRow(it.str("id"), it.str("thread_id"), it.strOrNull("message_id_header"), it.strOrNull("in_reply_to"), it.strOrNull("references_header"), it.str("subject")) }

    fun searchMessages(query: String, accountId: String? = null, limit: Int = 200): List<Message> {
        val match = buildFtsQuery(query) ?: return emptyList()
        val account = if (accountId != null) " AND m.account_id = ?" else ""
        val args = listOfNotNull(match, accountId).toTypedArray()
        return sql.query(
            """SELECT m.* FROM messages_fts f JOIN messages m ON m.rowid = f.docid
               WHERE messages_fts MATCH ?$account ORDER BY m.received_at DESC, m.id DESC LIMIT $limit""",
            *args,
        ).map(::mapMessage)
    }

    fun listNameRows(): List<NameRow> =
        sql.query("SELECT sender_name, sender_address, to_json, cc_json FROM messages ORDER BY received_at ASC").map {
            NameRow(repairMojibake(it.str("sender_name")), it.str("sender_address"), AddressJson.decode(it.strOrNull("to_json")), AddressJson.decode(it.strOrNull("cc_json")))
        }

    /** Thread of a mail by Message-ID, else the latest thread with that sender. */
    fun findThreadIdForMail(accountId: String?, messageIdHeader: String?, from: String?): String? {
        val account = if (accountId != null) " AND account_id = ?" else ""
        if (!messageIdHeader.isNullOrBlank()) {
            val id = messageIdHeader.trim()
            val bare = id.removePrefix("<").removeSuffix(">")
            val args = listOfNotNull(id, bare, "<$bare>", accountId).toTypedArray()
            sql.first("SELECT thread_id FROM messages WHERE message_id_header IN (?, ?, ?)$account LIMIT 1", *args)?.let { return it.str("thread_id") }
        }
        if (!from.isNullOrBlank()) {
            val args = listOfNotNull(from.trim().lowercase(), accountId).toTypedArray()
            sql.first("SELECT thread_id FROM messages WHERE lower(sender_address) = ?$account ORDER BY received_at DESC LIMIT 1", *args)
                ?.let { return it.str("thread_id") }
        }
        return null
    }

    fun listSentPlaceholders(accountId: String, address: String, around: Long? = null, windowMs: Long = 0): List<SentPlaceholder> {
        val range = if (around != null) " AND received_at BETWEEN ${around - windowMs} AND ${around + windowMs}" else ""
        return sql.query(
            "SELECT id, thread_id, message_id_header, sender_address, subject, body_text, received_at FROM messages WHERE account_id = ? AND remote_uid IS NULL AND lower(sender_address) = ?$range",
            accountId, address.lowercase(),
        ).map { SentPlaceholder(it.str("id"), it.str("thread_id"), it.strOrNull("message_id_header"), it.str("sender_address"), it.str("subject"), it.str("body_text"), it.long("received_at")) }
    }

    /** Server copies of mail sent from an address since a date (sent-echo cleanup). */
    fun listSyncedFrom(accountId: String, address: String, since: Long): List<Message> = sql.query(
        "SELECT * FROM messages WHERE account_id = ? AND remote_uid IS NOT NULL AND lower(sender_address) = ? AND received_at >= ?",
        accountId, address.lowercase(), since,
    ).map(::mapMessage)

    // ------------------------------------------------------------------- threads

    private fun mapThread(r: Row) = Thread(
        id = r.str("id"), accountId = r.str("account_id"), normalizedSubject = repairMojibake(r.str("normalized_subject")),
        lastMessageAt = r.long("last_message_at"), unreadCount = r.int("unread_count"),
        isPinned = r.bool("is_pinned"), isArchived = r.bool("is_archived"),
    )

    fun upsertThread(t: Thread) {
        val changed = sql.run(
            "UPDATE threads SET account_id = ?, normalized_subject = ?, last_message_at = ?, unread_count = ?, is_pinned = ?, is_archived = ? WHERE id = ?",
            t.accountId, t.normalizedSubject, t.lastMessageAt, t.unreadCount, t.isPinned, t.isArchived, t.id,
        )
        if (changed == 0) {
            sql.run(
                "INSERT INTO threads (id, account_id, normalized_subject, last_message_at, unread_count, is_pinned, is_archived) VALUES (?,?,?,?,?,?,?)",
                t.id, t.accountId, t.normalizedSubject, t.lastMessageAt, t.unreadCount, t.isPinned, t.isArchived,
            )
        }
    }

    fun getThread(id: String) = sql.first("SELECT * FROM threads WHERE id = ?", id)?.let(::mapThread)

    private val threadCategory = """COALESCE((SELECT m.category FROM messages m
        WHERE m.thread_id = t.id AND m.category IS NOT NULL ORDER BY m.received_at DESC LIMIT 1), 'primary')"""
    private val fromOther = """lower(m.sender_address) <> COALESCE(
        (SELECT lower(a.email_address) FROM accounts a WHERE a.id = t.account_id), '')"""
    private val isSpam = """EXISTS (SELECT 1 FROM messages m JOIN folders f ON f.id = m.folder_id
        WHERE m.thread_id = t.id AND f.role = 'spam')"""
    private val hasAttachments = "EXISTS (SELECT 1 FROM messages m WHERE m.thread_id = t.id AND m.has_attachments = 1)"
    private val isStarred = "EXISTS (SELECT 1 FROM messages m WHERE m.thread_id = t.id AND m.is_starred = 1)"

    private fun tabCategories(tab: ConversationTab): List<String> = when (tab) {
        ConversationTab.DISCUSSIONS -> listOf("primary")
        ConversationTab.ACTUS -> listOf("updates", "promotions", "social")
        ConversationTab.GROUPES -> listOf("forums")
        ConversationTab.FAVORIS -> emptyList()
    }

    private fun conditions(o: ListOptions, includeFilter: Boolean): Pair<List<String>, List<Any?>> {
        val c = ArrayList<String>()
        val p = ArrayList<Any?>()
        o.accountId?.let { c.add("t.account_id = ?"); p.add(it) }
        when {
            o.archivedOnly -> c.add("t.is_archived = 1")
            !o.includeArchived -> c.add("t.is_archived = 0")
        }
        if (o.tab == ConversationTab.FAVORIS) c.add(isStarred)
        else if (o.tab != null) {
            val cats = tabCategories(o.tab)
            c.add("($threadCategory IN (${cats.joinToString(", ") { "?" }}) OR $isSpam)")
            p.addAll(cats)
        }
        o.category?.let { c.add("$threadCategory = ?"); p.add(it.key) }
        o.folderRole?.let {
            c.add("EXISTS (SELECT 1 FROM messages m JOIN folders f ON f.id = m.folder_id WHERE m.thread_id = t.id AND f.role = ?)")
            p.add(it.key)
        }
        if (o.starredOnly) c.add(isStarred)
        if (includeFilter) when (o.filter) {
            ConversationFilter.UNREAD -> c.add("t.unread_count > 0")
            ConversationFilter.ATTACHMENTS -> c.add(hasAttachments)
            ConversationFilter.SPAM -> c.add(isSpam)
            else -> {}
        }
        return c to p
    }

    fun isThreadSpam(threadId: String): Boolean =
        sql.first("SELECT ${isSpam.replace("t.id", "?")} AS spam", threadId)?.bool("spam") ?: false

    fun countThreadSummaries(o: ListOptions = ListOptions()): ConversationCounts {
        val (c, p) = conditions(o, false)
        val where = if (c.isEmpty()) "" else "WHERE ${c.joinToString(" AND ")}"
        val r = sql.first(
            """SELECT COUNT(*) AS all_count,
                 COALESCE(SUM(CASE WHEN t.unread_count > 0 THEN 1 ELSE 0 END), 0) AS unread,
                 COALESCE(SUM(CASE WHEN $hasAttachments THEN 1 ELSE 0 END), 0) AS attachments,
                 COALESCE(SUM(CASE WHEN $isSpam THEN 1 ELSE 0 END), 0) AS spam
               FROM threads t $where""",
            *p.toTypedArray(),
        )
        return ConversationCounts(r?.int("all_count") ?: 0, r?.int("unread") ?: 0, r?.int("attachments") ?: 0, r?.int("spam") ?: 0)
    }

    fun countByCategory(o: ListOptions = ListOptions()): Map<MailCategory, Int> {
        val (c, p) = conditions(o.copy(category = null), false)
        val all = c + "NOT $isSpam"
        return sql.query(
            "SELECT $threadCategory AS category, COUNT(*) AS count FROM threads t WHERE ${all.joinToString(" AND ")} GROUP BY 1",
            *p.toTypedArray(),
        ).mapNotNull { r -> MailCategory.of(r.str("category"))?.let { it to r.int("count") } }.toMap()
    }

    fun listThreadSummaries(o: ListOptions = ListOptions()): List<ThreadSummary> {
        val (c, p) = conditions(o, true)
        val where = if (c.isEmpty()) "" else "WHERE ${c.joinToString(" AND ")}"
        val last = "FROM messages m WHERE m.thread_id = t.id ORDER BY m.received_at DESC, m.id DESC LIMIT 1"
        val other = "FROM messages m WHERE m.thread_id = t.id AND $fromOther ORDER BY m.received_at DESC, m.id DESC LIMIT 1"
        val rows = sql.query(
            """SELECT t.*,
                 (SELECT COUNT(*) FROM messages m WHERE m.thread_id = t.id) AS message_count,
                 (SELECT MAX(m.has_attachments) FROM messages m WHERE m.thread_id = t.id) AS has_att,
                 $isStarred AS starred, $isSpam AS spam,
                 (SELECT m.sender_name $last) AS last_sender_name,
                 (SELECT m.sender_address $last) AS last_sender_address,
                 (SELECT m.subject $last) AS last_subject,
                 (SELECT substr(m.body_text, 1, 400) $last) AS last_body_text,
                 (SELECT m.received_at $last) AS last_received_at,
                 (SELECT m.sender_name $other) AS other_sender_name,
                 (SELECT m.sender_address $other) AS other_sender_address,
                 (SELECT m.to_json $last) AS last_to_json
               FROM threads t $where
               ORDER BY t.is_pinned DESC, t.last_message_at DESC, t.id DESC
               LIMIT ${o.limit} OFFSET ${o.offset}""",
            *p.toTypedArray(),
        )
        return rows.map { r ->
            val otherAddress = r.strOrNull("other_sender_address")
            val contact = if (!otherAddress.isNullOrEmpty()) EmailAddress(repairMojibake(r.str("other_sender_name")), otherAddress)
            else AddressJson.decode(r.strOrNull("last_to_json")).firstOrNull()
                ?: EmailAddress(r.str("last_sender_name"), r.str("last_sender_address"))
            ThreadSummary(
                thread = mapThread(r),
                lastMessage = LastMessage(
                    senderName = repairMojibake(r.str("last_sender_name")),
                    senderAddress = r.str("last_sender_address"),
                    subject = repairMojibake(r.str("last_subject")),
                    bodyText = r.str("last_body_text"),
                    receivedAt = r.longOrNull("last_received_at") ?: r.long("last_message_at"),
                ),
                messageCount = r.int("message_count"),
                hasAttachments = r.bool("has_att"),
                isStarred = r.bool("starred"),
                contact = contact,
                isSpam = r.bool("spam"),
            )
        }
    }

    fun setThreadPinned(id: String, pinned: Boolean) { sql.run("UPDATE threads SET is_pinned = ? WHERE id = ?", pinned, id) }
    fun setThreadArchived(id: String, archived: Boolean) { sql.run("UPDATE threads SET is_archived = ? WHERE id = ?", archived, id) }

    fun deleteEmptyThreads(accountId: String) {
        sql.run("DELETE FROM threads WHERE account_id = ? AND NOT EXISTS (SELECT 1 FROM messages m WHERE m.thread_id = threads.id)", accountId)
    }

    fun recomputeThreadAggregates(threadId: String) {
        sql.run(
            """UPDATE threads SET unread_count = (SELECT COUNT(*) FROM messages WHERE thread_id = ? AND is_read = 0),
               last_message_at = COALESCE((SELECT MAX(received_at) FROM messages WHERE thread_id = ?), 0) WHERE id = ?""",
            threadId, threadId, threadId,
        )
    }

    // --------------------------------------------------------------- attachments

    private fun mapAttachment(r: Row) = Attachment(
        id = r.str("id"), messageId = r.str("message_id"), filename = r.str("filename"), mimeType = r.str("mime_type"),
        sizeBytes = r.long("size_bytes"), remotePartId = r.strOrNull("remote_part_id"), localPath = r.strOrNull("local_path"),
        downloadState = runCatching { DownloadState.valueOf(r.str("download_state")) }.getOrDefault(DownloadState.REMOTE),
    )

    /** Replace a message's attachment list, keeping files already downloaded. */
    fun replaceMessageAttachments(messageId: String, attachments: List<Attachment>) = sql.transaction {
        val existing = listAttachmentsByMessage(messageId).associateBy { it.id }
        sql.run("DELETE FROM attachments WHERE message_id = ?", messageId)
        for (a in attachments) {
            val kept = existing[a.id]?.takeIf { it.downloadState == DownloadState.DOWNLOADED && it.localPath != null }
            sql.run(
                "INSERT OR REPLACE INTO attachments (id, message_id, filename, mime_type, size_bytes, remote_part_id, local_path, download_state) VALUES (?,?,?,?,?,?,?,?)",
                a.id, messageId, a.filename, a.mimeType, a.sizeBytes, a.remotePartId,
                kept?.localPath ?: a.localPath, kept?.downloadState ?: a.downloadState,
            )
        }
    }

    fun listAttachmentsByMessage(messageId: String) =
        sql.query("SELECT * FROM attachments WHERE message_id = ? ORDER BY rowid", messageId).map(::mapAttachment)

    fun listAttachmentsByThread(threadId: String) = sql.query(
        "SELECT a.* FROM attachments a JOIN messages m ON m.id = a.message_id WHERE m.thread_id = ? ORDER BY m.received_at ASC, a.rowid ASC",
        threadId,
    ).map(::mapAttachment)

    fun getAttachment(id: String) = sql.first("SELECT * FROM attachments WHERE id = ?", id)?.let(::mapAttachment)

    fun setAttachmentDownloaded(id: String, path: String) {
        sql.run("UPDATE attachments SET local_path = ?, download_state = 'DOWNLOADED' WHERE id = ?", path, id)
    }

    fun setAttachmentState(id: String, state: DownloadState) { sql.run("UPDATE attachments SET download_state = ? WHERE id = ?", state, id) }

    fun clearDownloadedAttachmentPaths() {
        sql.run("UPDATE attachments SET local_path = NULL, download_state = 'REMOTE' WHERE download_state = 'DOWNLOADED'")
    }

    fun listStarredRemoteAttachments() = sql.query(
        "SELECT a.* FROM attachments a JOIN messages m ON m.id = a.message_id WHERE m.is_starred = 1 AND a.download_state <> 'DOWNLOADED'",
    ).map(::mapAttachment)

    fun searchAttachmentsByName(query: String, limit: Int = 50): List<Pair<Attachment, Message>> {
        val like = "%${query.lowercase().replace(Regex("[%_]"), "")}%"
        return sql.query(
            "SELECT a.id AS att_id FROM attachments a JOIN messages m ON m.id = a.message_id WHERE lower(a.filename) LIKE ? ORDER BY m.received_at DESC LIMIT $limit",
            like,
        ).mapNotNull { r ->
            val a = getAttachment(r.str("att_id")) ?: return@mapNotNull null
            val m = getMessage(a.messageId) ?: return@mapNotNull null
            a to m
        }
    }

    // --------------------------------------------------------------------- rules

    private fun mapRule(r: Row) = NotificationRule(
        id = r.str("id"), accountId = r.strOrNull("account_id"), matchType = RuleMatchType.of(r.str("match_type")),
        matchValue = r.str("match_value"), action = RuleAction.of(r.str("action")), soundId = r.strOrNull("sound_id"),
        vibrationMode = VibrationMode.of(r.str("vibration_mode")), enabled = r.bool("enabled"), createdAt = r.long("created_at"),
    )

    fun upsertRule(rule: NotificationRule) {
        sql.run(
            "INSERT OR REPLACE INTO notification_rules (id, account_id, match_type, match_value, action, sound_id, vibration_mode, enabled, created_at) VALUES (?,?,?,?,?,?,?,?,?)",
            rule.id, rule.accountId, rule.matchType.key, rule.matchValue, rule.action.key, rule.soundId, rule.vibrationMode.key, rule.enabled, rule.createdAt,
        )
    }

    fun setRuleEnabled(id: String, enabled: Boolean) { sql.run("UPDATE notification_rules SET enabled = ? WHERE id = ?", enabled, id) }
    fun deleteRule(id: String) { sql.run("DELETE FROM notification_rules WHERE id = ?", id) }
    fun getRule(id: String) = sql.first("SELECT * FROM notification_rules WHERE id = ?", id)?.let(::mapRule)

    /** Rules of an account plus global rules; all rules when accountId is null. */
    fun listRules(accountId: String? = null): List<NotificationRule> =
        if (accountId == null) sql.query("SELECT * FROM notification_rules ORDER BY created_at DESC").map(::mapRule)
        else sql.query("SELECT * FROM notification_rules WHERE account_id IS NULL OR account_id = ? ORDER BY created_at DESC", accountId).map(::mapRule)

    // ----------------------------------------------------------- notifications

    fun recordEvent(messageId: String, ruleId: String?, at: Long, result: String, reason: String) {
        sql.run(
            "INSERT OR REPLACE INTO notification_events (id, message_id, rule_id, notified_at, result, reason) VALUES (?,?,?,?,?,?)",
            "$messageId:$at", messageId, ruleId, at, result, reason,
        )
    }

    fun recentlyNotified(messageId: String, since: Long): Boolean =
        sql.first("SELECT 1 AS x FROM notification_events WHERE message_id = ? AND notified_at >= ? AND result = 'notified' LIMIT 1", messageId, since) != null

    fun pruneEventsBefore(before: Long) { sql.run("DELETE FROM notification_events WHERE notified_at < ?", before) }

    // -------------------------------------------------------------------- drafts

    private fun mapDraft(r: Row) = Draft(
        id = r.str("id"), accountId = r.str("account_id"), to = AddressJson.decode(r.strOrNull("to_json")),
        cc = AddressJson.decode(r.strOrNull("cc_json")), bcc = AddressJson.decode(r.strOrNull("bcc_json")),
        subject = r.str("subject"), body = r.str("body"), updatedAt = r.long("updated_at"),
        inReplyToMessageId = r.strOrNull("in_reply_to_message_id"),
    )

    fun upsertDraft(d: Draft) {
        sql.run(
            "INSERT OR REPLACE INTO drafts (id, account_id, to_json, cc_json, bcc_json, subject, body, in_reply_to_message_id, updated_at) VALUES (?,?,?,?,?,?,?,?,?)",
            d.id, d.accountId, AddressJson.encode(d.to), AddressJson.encode(d.cc), AddressJson.encode(d.bcc), d.subject, d.body, d.inReplyToMessageId, d.updatedAt,
        )
    }

    fun getDraft(id: String) = sql.first("SELECT * FROM drafts WHERE id = ?", id)?.let(::mapDraft)
    fun listDrafts() = sql.query("SELECT * FROM drafts ORDER BY updated_at DESC").map(::mapDraft)
    fun deleteDraft(id: String) { sql.run("DELETE FROM drafts WHERE id = ?", id) }

    // ------------------------------------------------------------ pending queue

    private fun mapOp(r: Row) = PendingOperation(
        r.str("id"), r.str("account_id"), r.strOrNull("message_id"), r.str("operation_type"), r.str("payload"),
        r.long("created_at"), r.int("retry_count"), r.str("status"), r.strOrNull("last_error"),
    )

    fun enqueueOperation(op: PendingOperation) {
        sql.run(
            "INSERT OR REPLACE INTO pending_operations (id, account_id, message_id, operation_type, payload, created_at, retry_count, status, last_error) VALUES (?,?,?,?,?,?,?,?,?)",
            op.id, op.accountId, op.messageId, op.type, op.payload, op.createdAt, op.retryCount, op.status, op.lastError,
        )
    }

    fun listPendingOperations() = sql.query("SELECT * FROM pending_operations WHERE status IN ('pending', 'failed') ORDER BY created_at ASC").map(::mapOp)

    fun updateOperation(id: String, status: String, retryCount: Int, lastError: String?) {
        sql.run("UPDATE pending_operations SET status = ?, retry_count = ?, last_error = ? WHERE id = ?", status, retryCount, lastError, id)
    }

    fun deleteOperation(id: String) { sql.run("DELETE FROM pending_operations WHERE id = ?", id) }
    fun countPending() = sql.first("SELECT COUNT(*) AS c FROM pending_operations WHERE status IN ('pending', 'failed')")?.int("c") ?: 0

    // ------------------------------------------------------------------ settings

    fun setSetting(key: String, value: String) { sql.run("INSERT OR REPLACE INTO app_settings (key, value) VALUES (?, ?)", key, value) }
    fun getSetting(key: String) = sql.first("SELECT value FROM app_settings WHERE key = ?", key)?.str("value")
    fun deleteSetting(key: String) { sql.run("DELETE FROM app_settings WHERE key = ?", key) }
    fun getAllSettings(): Map<String, String> = sql.query("SELECT key, value FROM app_settings").associate { it.str("key") to it.str("value") }
    fun setSettings(entries: Map<String, String>) = sql.transaction { entries.forEach { (k, v) -> setSetting(k, v) } }
}
