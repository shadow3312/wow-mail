package work.flamme.wouahmail.mail

import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.DownloadState
import work.flamme.wouahmail.core.EchoCandidate
import work.flamme.wouahmail.core.Folder
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.SENT_ECHO_WINDOW_MS
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.SyncStatus
import work.flamme.wouahmail.core.Thread
import work.flamme.wouahmail.core.ThreadingInput
import work.flamme.wouahmail.core.computeThreadKey
import work.flamme.wouahmail.core.deterministicId
import work.flamme.wouahmail.core.findSentEcho
import work.flamme.wouahmail.core.htmlToText
import work.flamme.wouahmail.core.normalizeSubject
import work.flamme.wouahmail.core.parseMessageIds
import work.flamme.wouahmail.core.sanitizeHtml
import work.flamme.wouahmail.core.scopedThreadId
import work.flamme.wouahmail.core.threadKeyOf
import work.flamme.wouahmail.CrashLog
import work.flamme.wouahmail.data.MailStore

/**
 * How many of the newest mails of a folder are kept on the phone: every sync brings
 * in those still missing (first sync, history of older installs, gaps after a cut).
 * Older mail comes with infinite scroll.
 */
fun keptOnPhone(role: FolderRole) = when (role) {
    FolderRole.INBOX -> 1000
    FolderRole.SENT -> 300
    else -> 100
}

/** Local row id of a mail known by its Message-ID (shared by sync and sent copies). */
fun localMessageId(accountId: String, messageId: String) = "msg_${deterministicId(accountId, messageId)}"

/** Provider attachment metadata to local rows with stable ids. */
fun toLocalAttachments(messageId: String, remote: List<RemoteAttachment>) = remote.mapIndexed { index, a ->
    Attachment(
        id = "att_${deterministicId(messageId, index.toString(), a.filename)}",
        messageId = messageId, filename = a.filename, mimeType = a.mimeType, sizeBytes = a.sizeBytes,
        remotePartId = a.remotePartId, localPath = null, downloadState = DownloadState.REMOTE,
    )
}

data class SyncResult(val added: List<Message>, val fetchedCount: Int, val uidValidityReset: Boolean)
/** `done` of `total` mails brought in (all folders of the run). */
data class SyncProgress(val ratio: Float, val stored: Int, val done: Int = 0, val total: Int = 0)

class SyncCancelledException : Exception("Synchronisation interrompue (compte supprimé)")

/** Older mail still missing brought in per sync (the rest comes with the next ones). */
const val BACKFILL_PER_RUN = 150

/** The first batch is small so the newest mail shows within seconds... */
const val FIRST_BATCH_SIZE = 10
/** ...then bigger ones: a batch costs a few round trips whatever its size. */
const val BATCH_SIZE = 50

/** Port of `apps/mail/src/sync/sync-engine.ts`, IMAP only. */
class SyncEngine(
    private val store: MailStore,
    private val provider: ImapProvider,
    private val now: () -> Long = System::currentTimeMillis,
    private val onProgress: ((SyncProgress) -> Unit)? = null,
    private val isCancelled: () -> Boolean = { false },
    /** Called after each stored batch, so the screens can show the mail already there. */
    private val onBatchStored: (() -> Unit)? = null,
) {
    private var stored = 0

    private fun throwIfCancelled() { if (isCancelled()) throw SyncCancelledException() }

    /** What one folder has to bring in, known before any mail is downloaded. */
    private class FolderPlan(val folder: Folder, val uidValidity: Long, val uids: List<Long>, val initial: Boolean, val reset: Boolean)

    private var done = 0
    private var total = 0

    private fun report() = onProgress?.invoke(SyncProgress(if (total == 0) 1f else minOf(1f, done.toFloat() / total), stored, done, total))

    suspend fun syncAccount(account: Account): SyncResult {
        if (!account.syncEnabled) return SyncResult(emptyList(), 0, false)
        store.updateAccountSyncStatus(account.id, SyncStatus.SYNCING, account.lastSyncAt)
        val added = ArrayList<Message>()
        var fetched = 0
        var reset = false
        try {
            val folders = ensureFolders(account)
            stored = 0
            // Count first (UIDs only, fast) so the screen can say « 120 of 512 ».
            val plans = folders.map { throwIfCancelled(); planFolder(it) }
            done = 0
            total = plans.sumOf { it.uids.size }
            report()
            for (plan in plans) {
                throwIfCancelled()
                val r = syncPlanned(account, plan)
                added += r.added
                fetched += r.fetchedCount
                reset = reset || r.uidValidityReset
            }
            store.updateAccountSyncStatus(account.id, SyncStatus.IDLE, now())
            done = total
            report()
        } catch (e: Exception) {
            if (e !is SyncCancelledException) store.updateAccountSyncStatus(account.id, SyncStatus.ERROR, account.lastSyncAt)
            throw e
        }
        return SyncResult(added, fetched, reset)
    }

    /** Fetch the remote folders and persist them locally (idempotent, cursors kept). */
    suspend fun ensureFolders(account: Account): List<Folder> {
        val remote = provider.listFolders()
        CrashLog.note("dossiers : " + remote.joinToString { "${it.role.key}" })
        throwIfCancelled()
        val previous = store.listFolders(account.id).associateBy { it.remoteFolderId }
        return remote.map { r ->
            val p = previous[r.remoteFolderId]
            Folder(
                id = deterministicId(account.id, r.remoteFolderId), accountId = account.id,
                remoteFolderId = r.remoteFolderId, name = r.name, role = r.role,
                lastUidValidity = p?.lastUidValidity, lastSyncedUid = p?.lastSyncedUid,
            ).also(store::upsertFolder)
        }
    }

    private suspend fun planFolder(folder: Folder): FolderPlan {
        val initial = folder.lastSyncedUid == null || folder.lastSyncedUid < 0
        val (uidValidity, newest) = provider.listNewestUids(RemoteFolder(folder.remoteFolderId, folder.name, folder.role), keptOnPhone(folder.role))
        val reset = folder.lastUidValidity != null && folder.lastUidValidity != uidValidity
        val stored = if (reset) emptySet() else store.folderRemoteUids(folder.id)
        var missing = newest.filter { it !in stored }
        if (!initial && !reset) {
            // New mail first and whole; history in slices, so a long catch-up never
            // holds back the next new mail (and its notification) for minutes.
            val cursor = folder.lastSyncedUid ?: -1L
            val (newer, older) = missing.partition { it > cursor }
            missing = newer + older.sortedDescending().take(BACKFILL_PER_RUN)
        }
        CrashLog.note("${folder.role.key} : ${missing.size} mail(s) à récupérer sur ${newest.size}${if (initial) " (première synchro)" else ""}")
        return FolderPlan(folder, uidValidity, missing, initial, reset)
    }

    /** One folder on its own (tests, single-folder refresh). */
    suspend fun syncFolder(account: Account, folder: Folder): SyncResult {
        val plan = planFolder(folder)
        done = 0
        total = plan.uids.size
        return syncPlanned(account, plan)
    }

    private suspend fun syncPlanned(account: Account, plan: FolderPlan): SyncResult {
        val folder = plan.folder
        val uidValidity = plan.uidValidity
        val uids = plan.uids
        val initial = plan.initial
        val reset = plan.reset
        if (reset) store.deleteMessagesInFolder(folder.id)
        // Mail above the cursor arrived since the last sync: that one may ring.
        val cursor = if (initial || reset) Long.MAX_VALUE else folder.lastSyncedUid ?: Long.MAX_VALUE
        if (uids.isEmpty()) {
            if (initial || reset) store.updateFolderSyncCursor(folder.id, uidValidity, -1L)
            return SyncResult(emptyList(), 0, reset)
        }
        val remoteFolder = RemoteFolder(folder.remoteFolderId, folder.name, folder.role)

        // Newest first, so the screen fills from the top. Nothing is skipped when a run
        // is cut short: the next one lists again what is still missing.
        val ordered = uids.sortedDescending()
        val batches = if (ordered.size <= FIRST_BATCH_SIZE) listOf(ordered)
        else listOf(ordered.take(FIRST_BATCH_SIZE)) + ordered.drop(FIRST_BATCH_SIZE).chunked(BATCH_SIZE)
        val known = buildKnownThreadMap(account.id)
        val added = ArrayList<Message>()
        for (batch in batches) {
            throwIfCancelled()
            val remotes = provider.fetchByUids(remoteFolder, batch.sorted())
            CrashLog.note("${folder.role.key} : lot de ${remotes.size} reçu (${remotes.sumOf { (it.bodyHtml?.length ?: 0) + it.bodyText.length } / 1024} Ko de texte)")
            for (remote in remotes) {
                val (message, isNew) = persistMessage(account, folder, remote, known)
                if (isNew && remote.remoteUid > cursor) added += message
                stored++
            }
            done += batch.size
            report()
            onBatchStored?.invoke()
        }
        val top = maxOf(if (reset) -1L else folder.lastSyncedUid ?: -1L, uids.max())
        store.updateFolderSyncCursor(folder.id, uidValidity, top)
        return SyncResult(added, uids.size, reset)
    }

    /** One page of mail older than what is stored (infinite scroll); 0 = history exhausted. */
    suspend fun loadOlder(account: Account, folder: Folder, limit: Int): Int {
        val oldest = store.getOldestRemoteUid(folder.id) ?: return 0
        val remotes = provider.fetchOlder(RemoteFolder(folder.remoteFolderId, folder.name, folder.role), oldest, limit)
        storeMessages(account, folder, remotes)
        return remotes.size
    }

    /** Store mail fetched outside the regular sync (restored from the trash…). Never notifies. */
    fun storeMessages(account: Account, folder: Folder, remotes: List<RemoteMessage>) {
        val known = buildKnownThreadMap(account.id)
        // Oldest first, so replies thread onto parents fetched in the same page.
        remotes.sortedBy { it.remoteUid }.forEach { persistMessage(account, folder, it, known) }
    }

    private fun persistMessage(account: Account, folder: Folder, remote: RemoteMessage, known: MutableMap<String, String>): Pair<Message, Boolean> {
        throwIfCancelled()
        val threadKey = computeThreadKey(ThreadingInput(remote.messageIdHeader, remote.inReplyTo, remote.referencesHeader, remote.subject), known)
        val threadId = scopedThreadId(account.id, threadKey)
        var result: Pair<Message, Boolean>? = null
        store.sql.transaction {
            if (store.getThread(threadId) == null) {
                store.upsertThread(Thread(threadId, account.id, normalizeSubject(remote.subject), remote.receivedAt, 0, isPinned = false, isArchived = false))
            }
            val html = remote.bodyHtml?.let(::sanitizeHtml)
            val bodyText = if (remote.bodyText.isNotBlank()) remote.bodyText else htmlToText(html ?: "")
            var message = Message(
                id = messageId(account.id, folder.id, remote), accountId = account.id, folderId = folder.id,
                remoteUid = remote.remoteUid, messageIdHeader = remote.messageIdHeader, inReplyTo = remote.inReplyTo,
                referencesHeader = remote.referencesHeader, threadId = threadId, senderName = remote.senderName,
                senderAddress = remote.senderAddress, to = remote.to, cc = remote.cc, subject = remote.subject,
                bodyText = bodyText, bodyHtmlSanitized = html, receivedAt = remote.receivedAt, isRead = remote.isRead,
                isStarred = remote.isStarred, hasAttachments = remote.hasAttachments || remote.attachments.isNotEmpty(),
                syncState = SyncState.SYNCED, category = remote.category,
                listUnsubscribe = remote.listUnsubscribe, listUnsubscribePost = remote.listUnsubscribePost,
            )

            // Our own sent mail coming back from the server replaces the local copy.
            var replaced = false
            if (remote.senderAddress.equals(account.emailAddress, ignoreCase = true)) {
                val placeholders = store.listSentPlaceholders(account.id, account.emailAddress, remote.receivedAt, SENT_ECHO_WINDOW_MS)
                val index = findSentEcho(
                    placeholders.map { EchoCandidate(it.messageIdHeader, it.senderAddress, it.subject, it.bodyText, it.receivedAt) },
                    EchoCandidate(remote.messageIdHeader, remote.senderAddress, remote.subject, bodyText, remote.receivedAt),
                )
                val echo = placeholders.getOrNull(index)
                if (echo != null && echo.id != message.id) {
                    replaced = true
                    store.deleteMessage(echo.id)
                    if (echo.threadId != threadId) store.recomputeThreadAggregates(echo.threadId)
                }
            }

            freeRemoteUid(message)
            val isNew = !replaced && store.getMessage(message.id) == null
            store.upsertMessage(message)
            store.replaceMessageAttachments(message.id, toLocalAttachments(message.id, remote.attachments))
            store.recomputeThreadAggregates(threadId)
            result = message to isNew
        }
        // Make the freshly stored id resolvable for the rest of this batch.
        parseMessageIds(remote.messageIdHeader).forEach { known[it] = threadKey }
        return result!!
    }

    /** A UID names one mail in a folder: another row holding it is a stale copy. */
    private fun freeRemoteUid(message: Message) {
        val uid = message.remoteUid ?: return
        val occupant = store.findMessageByRemoteUid(message.accountId, message.folderId, uid) ?: return
        if (occupant.id == message.id) return
        store.deleteMessage(occupant.id)
        if (occupant.threadId != message.threadId) store.recomputeThreadAggregates(occupant.threadId)
    }

    /** The server Message-ID when present, otherwise the folder + UID pair. */
    private fun messageId(accountId: String, folderId: String, remote: RemoteMessage): String {
        val id = parseMessageIds(remote.messageIdHeader).firstOrNull()
        return if (id != null) localMessageId(accountId, id) else "msg_${deterministicId(accountId, folderId, remote.remoteUid.toString())}"
    }

    private fun buildKnownThreadMap(accountId: String): MutableMap<String, String> {
        val map = HashMap<String, String>()
        for ((header, threadId) in store.threadIdsByMessageIdHeader(accountId)) {
            for (id in parseMessageIds(header)) map[id] = threadKeyOf(threadId)
        }
        return map
    }
}
