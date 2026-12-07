package work.flamme.wouahmail.mail

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import work.flamme.wouahmail.contacts.PhoneContacts
import work.flamme.wouahmail.core.Account
import work.flamme.wouahmail.core.AppSettings
import work.flamme.wouahmail.core.Attachment
import work.flamme.wouahmail.core.ContactSuggestion
import work.flamme.wouahmail.core.DownloadState
import work.flamme.wouahmail.core.Draft
import work.flamme.wouahmail.core.EchoCandidate
import work.flamme.wouahmail.core.EmailAddress
import work.flamme.wouahmail.core.FolderRole
import work.flamme.wouahmail.core.MAILBOXES
import work.flamme.wouahmail.core.MailCategory
import work.flamme.wouahmail.core.MailboxCount
import work.flamme.wouahmail.core.MailboxId
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.NameBook
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.ReplyMode
import work.flamme.wouahmail.core.SENT_ECHO_WINDOW_MS
import work.flamme.wouahmail.core.SyncState
import work.flamme.wouahmail.core.SyncStatus
import work.flamme.wouahmail.core.Thread
import work.flamme.wouahmail.core.ThreadSummary
import work.flamme.wouahmail.core.ThreadingInput
import work.flamme.wouahmail.core.buildReplyHeaders
import work.flamme.wouahmail.core.computeThreadKey
import work.flamme.wouahmail.core.createId
import work.flamme.wouahmail.core.deterministicId
import work.flamme.wouahmail.core.findSentEcho
import work.flamme.wouahmail.core.formatMessageId
import work.flamme.wouahmail.core.groupTrashed
import work.flamme.wouahmail.core.isNoReplyAddress
import work.flamme.wouahmail.core.isSameAddress
import work.flamme.wouahmail.core.mailbox
import work.flamme.wouahmail.core.meaningfulName
import work.flamme.wouahmail.core.normalizeSubject
import work.flamme.wouahmail.core.parseAddressList
import work.flamme.wouahmail.core.parseAppSettings
import work.flamme.wouahmail.core.parseListUnsubscribe
import work.flamme.wouahmail.core.parseMessageIds
import work.flamme.wouahmail.core.scopedThreadId
import work.flamme.wouahmail.core.serializeAppSettings
import work.flamme.wouahmail.core.threadKeyOf
import work.flamme.wouahmail.data.ConversationCounts
import work.flamme.wouahmail.data.Correspondence
import work.flamme.wouahmail.data.ListOptions
import work.flamme.wouahmail.data.MailStore
import work.flamme.wouahmail.data.MailingSender
import work.flamme.wouahmail.data.first
import work.flamme.wouahmail.notify.Notifier
import work.flamme.wouahmail.notify.resolveNotification
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLDecoder

/** A file chosen on the device, before it is sent. */
data class PickedAttachment(val uri: String, val filename: String, val mimeType: String, val sizeBytes: Long)

data class SendInput(
    val accountId: String,
    val to: String,
    val cc: String = "",
    val subject: String,
    val body: String,
    val replyToMessageId: String? = null,
    val mode: ReplyMode = ReplyMode.REPLY,
    val attachments: List<PickedAttachment> = emptyList(),
)

sealed class SendResult {
    data object Sent : SendResult()
    data class Failed(val error: String) : SendResult()
}

data class TrashedMail(val accountId: String, val accountAddress: String, val senderDisplayName: String, val remote: RemoteMessage)

/** Trashed mails of one conversation, one row in the « Corbeille ». */
data class TrashedConversation(
    val key: String,
    val accountId: String,
    val accountAddress: String,
    val displayName: String,
    val senderAddress: String,
    val subject: String,
    val preview: String,
    val receivedAt: Long,
    val items: List<TrashedMail>,
)

sealed class UnsubscribeResult {
    data object Done : UnsubscribeResult()
    data class Open(val url: String) : UnsubscribeResult()
    data object Failed : UnsubscribeResult()
}

data class Subscription(val sender: MailingSender, val unsubscribed: Boolean)

private const val UNSUBSCRIBED_KEY = "subscriptions.unsubscribed"
/** IMAP: how many recent mails per folder are compared with the server. */
private const val CHANGES_WINDOW = 300
private const val TAG = "MailService"

/**
 * The app's single entry point to mail (port of `services/mail-service.ts`):
 * accounts, sync, conversations, actions, sending, notifications. Screens
 * observe [version], bumped after every change of stored mail.
 */
class MailService(
    private val context: Context,
    val store: MailStore,
    private val credentials: CredentialStore,
    val notifier: Notifier,
    val contacts: PhoneContacts,
    private val now: () -> Long = System::currentTimeMillis,
) {
    // A failure in background work is reported, never fatal.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + kotlinx.coroutines.CoroutineExceptionHandler { _, e ->
        work.flamme.wouahmail.CrashLog.recordNonFatal(context, "Tâche de fond", e)
        _syncError.value = "Erreur interne : ${e.javaClass.simpleName}${e.message?.let { " ($it)" } ?: ""}"
    })
    private val providers = HashMap<String, ImapProvider>()
    private val removing = HashSet<String>()
    private var nameBook = NameBook()
    private var syncRun: CompletableDeferred<Unit>? = null
    private val syncLock = Mutex()

    private val _settings = MutableStateFlow(AppSettings())
    val settings: StateFlow<AppSettings> = _settings

    private val _version = MutableStateFlow(0L)
    /** Bumped whenever stored mail changes: screens reload their lists. */
    val version: StateFlow<Long> = _version

    private val _progress = MutableStateFlow<SyncProgress?>(null)
    /** Progress of the running sync, null when idle. */
    val progress: StateFlow<SyncProgress?> = _progress

    private val _arrived = MutableStateFlow<Arrival?>(null)
    /** Last run that brought mail in, so the list can say « 12 emails récupérés ». */
    val arrived: StateFlow<Arrival?> = _arrived

    private val _syncError = MutableStateFlow<String?>(null)
    /** Why the last sync of an account failed (shown on the list), null once one succeeds. */
    val syncError: StateFlow<String?> = _syncError

    /** When the app last came on screen; null while it is in the background. */
    @Volatile var foregroundSince: Long? = null

    private fun changed() { _version.value = _version.value + 1 }

    // ------------------------------------------------------------------ state

    /** Load preferences and register a provider per account (no network). */
    fun loadState() {
        _settings.value = parseAppSettings(store.getAllSettings())
        refreshNames()
        for (account in store.listAccounts()) providerFor(account)
    }

    private fun providerFor(account: Account): ImapProvider = synchronized(providers) {
        providers.getOrPut(account.id) {
            ImapProvider(account.emailAddress, { credentials.load(account.id) }) { uid ->
                store.sql.first("SELECT f.remote_folder_id AS r FROM messages m JOIN folders f ON f.id = m.folder_id WHERE m.account_id = ? AND m.remote_uid = ? LIMIT 1", account.id, uid)?.str("r")
            }
        }
    }

    private fun provider(accountId: String): ImapProvider? = synchronized(providers) { providers[accountId] }

    fun listAccounts() = store.listAccounts()

    /** The account the lists show, null for every account (also when it was removed). */
    fun activeAccountId(): String? = _settings.value.activeAccountId?.takeIf { store.getAccount(it) != null }

    fun setActiveAccount(accountId: String?) {
        if (_settings.value.activeAccountId == accountId) return
        updateSettings { it.copy(activeAccountId = accountId) }
        changed()
    }
    fun getAccount(id: String) = store.getAccount(id)
    fun hasAccounts() = store.listAccounts().isNotEmpty()

    fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        val next = transform(_settings.value)
        store.setSettings(serializeAppSettings(next))
        _settings.value = next
        return next
    }

    // --------------------------------------------------------------- accounts

    /** Check the login on both servers, then create (or update) the account. */
    suspend fun connectImapAccount(emailAddress: String, displayName: String?, config: ImapAccountConfig): Account {
        ImapClient.testConnection(config.imapServer, config.smtpServer)
        val existing = store.listAccounts().firstOrNull { it.emailAddress.equals(emailAddress, ignoreCase = true) }
        val account = existing ?: Account(
            id = createId("account"),
            provider = if (ImapClient.isGmail(config.imapServer)) "gmail" else "imap",
            emailAddress = emailAddress.trim(),
            displayName = displayName?.takeIf { it.isNotBlank() } ?: emailAddress.trim(),
            createdAt = now(),
        )
        credentials.save(account.id, config)
        if (existing == null) store.insertAccount(account)
        synchronized(providers) { providers.remove(account.id) }
        providerFor(account)
        changed()
        return account
    }

    /** Local data goes first, so the screen never waits on the network. */
    suspend fun signOutAccount(accountId: String) {
        if (_settings.value.activeAccountId == accountId) updateSettings { it.copy(activeAccountId = null) }
        removing.add(accountId)
        val config = credentials.load(accountId)
        synchronized(providers) { providers.remove(accountId) }
        syncRun?.let { run -> kotlinx.coroutines.withTimeoutOrNull(2500) { run.await() } }
        withContext(Dispatchers.IO) {
            store.deleteAccount(accountId)
            credentials.remove(accountId)
            File(context.cacheDir, "attachments").listFiles()?.let { /* shared cache: kept, paths are gone */ }
        }
        refreshNames()
        removing.remove(accountId)
        if (config != null) scope.launch { runCatching { ImapClient.disconnect(config.imapServer) } }
        changed()
    }

    fun credentialsFor(accountId: String) = credentials.load(accountId)

    // -------------------------------------------------------------------- sync

    /**
     * Synchronise every account; a second caller joins the run in progress.
     * New mail rings (rules, quiet hours, spam never rings).
     */
    suspend fun syncAll() {
        val run = syncLock.withLock {
            syncRun ?: CompletableDeferred<Unit>().also { deferred ->
                syncRun = deferred
                scope.launch {
                    try {
                        runSyncAll()
                    } catch (e: Throwable) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        work.flamme.wouahmail.CrashLog.recordNonFatal(context, "Synchronisation", e)
                        _syncError.value = "Erreur interne : ${e.javaClass.simpleName}${e.message?.let { " ($it)" } ?: ""}"
                    } finally {
                        syncLock.withLock { syncRun = null }
                        _progress.value = null
                        deferred.complete(Unit)
                    }
                }
            }
        }
        run.await()
    }

    /**
     * One account only (IMAP IDLE woke up for it). Never just joins a run in
     * progress: that run listed the server before this mail arrived. The account
     * lock makes this sync wait for it, then look again.
     */
    suspend fun syncAccount(accountId: String) {
        val account = store.getAccount(accountId) ?: return
        val fetched = syncOne(account) { }
        if (fetched > 0) _arrived.value = Arrival(fetched, now())
        afterSync()
    }

    private suspend fun runSyncAll() {
        val accounts = store.listAccounts().filter { it.syncEnabled }
        work.flamme.wouahmail.CrashLog.note("synchro : ${accounts.size} compte(s)")
        var storedBefore = 0
        var doneBefore = 0
        var totalBefore = 0
        _progress.value = SyncProgress(0f, 0)
        accounts.forEachIndexed { index, account ->
            var last: SyncProgress? = null
            storedBefore += syncOne(account) { p ->
                last = p
                _progress.value = SyncProgress((index + p.ratio) / accounts.size, storedBefore + p.stored, doneBefore + p.done, totalBefore + p.total)
            }
            last?.let { doneBefore += it.total; totalBefore += it.total }
        }
        if (storedBefore > 0) _arrived.value = Arrival(storedBefore, now())
        afterSync()
    }

    private suspend fun afterSync() {
        removeSentEchoes()
        refreshNames()
        if (_settings.value.offlineStarredAttachments) downloadStarredAttachments()
        changed()
    }

    /** One sync at a time per account (full runs and IDLE wake-ups). */
    private val accountLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()

    private suspend fun syncOne(account: Account, onProgress: (SyncProgress) -> Unit): Int =
        accountLocks.getOrPut(account.id) { Mutex() }.withLock { syncOneLocked(account, onProgress) }

    private suspend fun syncOneLocked(account: Account, onProgress: (SyncProgress) -> Unit): Int {
        val provider = provider(account.id) ?: return 0
        // Each stored batch shows up at once in the list.
        val engine = SyncEngine(store, provider, now, onProgress = onProgress, isCancelled = { account.id in removing }, onBatchStored = ::changed)
        return try {
            val result = try {
                engine.syncAccount(account)
            } catch (e: Exception) {
                // The network dropped under us (wifi to 4G, phone asleep): try once more
                // a little later; what was stored stays, the rest is listed again.
                if (e is SyncCancelledException || e is kotlinx.coroutines.CancellationException || !isConnectionLost(e)) throw e
                work.flamme.wouahmail.CrashLog.note("connexion perdue pendant la synchro, nouvel essai")
                kotlinx.coroutines.delay(3000)
                engine.syncAccount(account)
            }
            applyRemoteChanges(account, provider)
            if (account.id !in removing) notifyIncoming(account, result.added)
            _syncError.value = null
            result.fetchedCount
        } catch (e: SyncCancelledException) {
            0
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e is Exception && isConnectionLost(e)) {
                // Not a bug: no crash report, just say it and let the next sync retry.
                work.flamme.wouahmail.CrashLog.note("connexion perdue : $e")
                _syncError.value = "${account.emailAddress} : connexion au serveur perdue. Vérifiez le réseau, un nouvel essai se fera tout seul."
                return 0
            }
            // One unreachable account must not block the others (even an Error such
            // as running out of memory on a huge mail): report it, keep the app alive.
            work.flamme.wouahmail.CrashLog.recordNonFatal(context, "Synchro de ${account.provider}", e)
            _syncError.value = "${account.emailAddress} : ${e.message ?: e.javaClass.simpleName}"
            0
        }
    }

    /** Infinite scroll: one more page of older inbox mail; false once nothing older exists. */
    suspend fun loadOlderConversations(pageSize: Int = 30): Boolean {
        var fetched = 0
        for (account in store.listAccounts()) {
            val provider = provider(account.id) ?: continue
            val inbox = store.getFolderByRole(account.id, FolderRole.INBOX) ?: continue
            fetched += runCatching { SyncEngine(store, provider, now).loadOlder(account, inbox, pageSize) }.getOrDefault(0)
        }
        if (fetched > 0) { refreshNames(); changed() }
        return fetched > 0
    }

    /** Drop local copies of sent mail whose server copy is already stored. */
    fun removeSentEchoes(): Int {
        var removed = 0
        for (account in store.listAccounts()) {
            store.deleteEmptyThreads(account.id)
            val placeholders = store.listSentPlaceholders(account.id, account.emailAddress)
            if (placeholders.isEmpty()) continue
            val oldest = placeholders.minOf { it.receivedAt } - SENT_ECHO_WINDOW_MS
            val pending = placeholders.toMutableList()
            val touched = HashSet<String>()
            for (remote in store.listSyncedFrom(account.id, account.emailAddress, oldest)) {
                val index = findSentEcho(
                    pending.map { EchoCandidate(it.messageIdHeader, it.senderAddress, it.subject, it.bodyText, it.receivedAt) },
                    EchoCandidate(remote.messageIdHeader, remote.senderAddress, remote.subject, remote.bodyText, remote.receivedAt),
                )
                if (index < 0) continue
                val echo = pending.removeAt(index)
                if (echo.id == remote.id) continue
                store.deleteMessage(echo.id)
                touched += echo.threadId
                removed++
            }
            touched.forEach(store::recomputeThreadAggregates)
        }
        return removed
    }

    /**
     * Changes made elsewhere (webmail, another phone): read, starred, deleted.
     * A conversation read elsewhere loses its notification here too.
     */
    private suspend fun applyRemoteChanges(account: Account, provider: ImapProvider): Int {
        if (account.id in removing) return 0
        return try {
            val folders = store.listFolders(account.id)
            val byRemoteId = folders.associateBy { it.remoteFolderId }
            val compared = folders.map { it.remoteFolderId to store.listRecentFolderUids(it.id, CHANGES_WINDOW) }
            val changes = provider.fetchChanges(compared)
            if (account.id in removing) return 0
            val touched = HashSet<String>()
            val readThreads = HashSet<String>()
            var applied = 0
            store.sql.transaction {
                for (change in changes) {
                    val folder = byRemoteId[change.folderRemoteId] ?: continue
                    val message = store.findMessageByRemoteUid(account.id, folder.id, change.remoteUid) ?: continue
                    if (message.syncState == SyncState.PENDING) continue
                    if (change.removed) {
                        store.deleteMessage(message.id); touched += message.threadId; applied++; continue
                    }
                    if (change.isRead != null && change.isRead != message.isRead) {
                        store.setMessageRead(message.id, change.isRead); touched += message.threadId
                        if (change.isRead) readThreads += message.threadId
                        applied++
                    }
                    if (change.isStarred != null && change.isStarred != message.isStarred) {
                        store.setMessageStarred(message.id, change.isStarred); touched += message.threadId; applied++
                    }
                }
                touched.forEach(store::recomputeThreadAggregates)
                if (touched.isNotEmpty()) store.deleteEmptyThreads(account.id)
            }
            for (threadId in readThreads) {
                val thread = store.getThread(threadId)
                if (thread == null || thread.unreadCount == 0) notifier.dismissThread(threadId)
            }
            applied
        } catch (e: Exception) {
            Log.w(TAG, "remote changes unavailable for ${account.emailAddress}: ${e.message}")
            0
        }
    }

    // ---------------------------------------------------------- notifications

    fun notifyIncoming(account: Account, messages: List<Message>) {
        if (messages.isEmpty()) return
        if (!notifier.canNotify()) work.flamme.wouahmail.CrashLog.note("notifications : bloquées par Android (autorisation ou réglages système)")
        val settings = _settings.value
        val rules = store.listRules(account.id)
        val spam = store.getFolderByRole(account.id, FolderRole.SPAM)
        for (message in messages) {
            val skip = when {
                message.isRead -> "déjà lu"
                isSameAddress(message.senderAddress, account.emailAddress) -> "envoyé par vous-même"
                message.folderId == spam?.id -> "spam"
                else -> null
            }
            if (skip != null) { work.flamme.wouahmail.CrashLog.note("notification ignorée : $skip"); continue }
            val named = if (meaningfulName(message.senderName, message.senderAddress).isEmpty())
                message.copy(senderName = displayName(message.senderAddress)) else message.copy(senderName = displayName(message.senderAddress, message.senderName))
            val decision = resolveNotification(
                named, rules, settings.defaultSoundId, settings.quietHours, now(), settings.contentMode,
                isVip = contacts.get(message.senderAddress)?.starred == true,
            )
            store.recordEvent(message.id, decision.matchedRuleId, now(), if (decision.notify) "notified" else "silenced", decision.reason)
            work.flamme.wouahmail.CrashLog.note(if (decision.notify) "notification affichée" else "notification silencieuse : ${decision.reason}")
            PushStatus.lastNotificationAt = now()
            notifier.present(decision, message.threadId, message.receivedAt)
        }
    }

    // ---------------------------------------------------------- conversations

    fun listConversations(options: ListOptions = ListOptions()): List<ThreadSummary> =
        store.listThreadSummaries(options).map(::withContactName)

    fun conversationCounts(options: ListOptions = ListOptions()): ConversationCounts = store.countThreadSummaries(options)
    fun categoryCounts(options: ListOptions = ListOptions()): Map<MailCategory, Int> = store.countByCategory(options)

    fun listMailbox(id: MailboxId, limit: Int = 200): List<ThreadSummary> {
        val q = mailbox(id).query
        return listConversations(q.toOptions(limit).copy(accountId = activeAccountId()))
    }

    fun countMailboxes(accountId: String? = activeAccountId()): Map<MailboxId, MailboxCount> = MAILBOXES.associate { box ->
        val q = box.query
        val c = store.countThreadSummaries(q.toOptions().copy(accountId = accountId))
        box.id to if (q.filter == work.flamme.wouahmail.core.ConversationFilter.SPAM) MailboxCount(c.spam, c.spam) else MailboxCount(c.all, c.unread)
    }

    fun unreadCount() = store.countUnread()

    /** Messages of a thread; a mail without a display name borrows the one used elsewhere. */
    fun getThreadMessages(threadId: String): List<Message> = store.listMessagesByThread(threadId).map {
        if (meaningfulName(it.senderName, it.senderAddress).isNotEmpty()) it else it.copy(senderName = displayName(it.senderAddress))
    }

    suspend fun openThread(threadId: String): List<Message> {
        val messages = getThreadMessages(threadId)
        markThreadRead(threadId, true)
        return messages
    }

    fun getThread(threadId: String): Thread? = store.getThread(threadId)

    /** Name to show: phone contact, the person's own From name, the header name, To/Cc names. */
    fun displayName(address: String, headerName: String? = null): String =
        nameBook.resolve(address, headerName, contacts.get(address)?.name)

    /** Public pictures (Gravatar, brand logos, company icons), looked up in the background. */
    val avatars by lazy {
        // Never during screenshot tests: no network, no files in the project.
        work.flamme.wouahmail.avatars.PublicAvatars(context) { _settings.value.publicAvatars && !work.flamme.wouahmail.ui.SyncQueries.enabled }
    }

    /** The phone contact's photo first, then a public picture when the setting allows it. */
    fun photoFor(address: String?): String? = contacts.get(address)?.photoUri ?: avatars.photo(address)

    private fun withContactName(t: ThreadSummary): ThreadSummary {
        val name = displayName(t.contact.address, t.contact.name)
        return if (name == t.contact.name) t else t.copy(contact = t.contact.copy(name = name))
    }

    fun refreshNames() { nameBook = NameBook.fromRows(store.listNameRows()) }

    fun findThreadForNotification(accountId: String?, messageIdHeader: String?, from: String?) =
        store.findThreadIdForMail(accountId, messageIdHeader, from)

    suspend fun markThreadRead(threadId: String, isRead: Boolean) {
        val messages = store.listMessagesByThread(threadId)
        var touched = false
        for (m in messages) {
            if (m.isRead == isRead) continue
            touched = true
            store.setMessageRead(m.id, isRead)
            val uid = m.remoteUid
            if (uid != null) provider(m.accountId)?.let { p -> scope.launch { runCatching { p.setRead(uid, isRead) } } }
        }
        if (isRead) notifier.dismissThread(threadId)
        // Opening a read conversation changes nothing: no reload loop.
        if (!touched) return
        store.recomputeThreadAggregates(threadId)
        changed()
    }

    suspend fun toggleStar(messageId: String, isStarred: Boolean) {
        val m = store.getMessage(messageId) ?: return
        store.setMessageStarred(messageId, isStarred)
        val uid = m.remoteUid
        if (uid != null) provider(m.accountId)?.let { p -> scope.launch { runCatching { p.star(uid, isStarred) } } }
        changed()
    }

    suspend fun setThreadStarred(threadId: String, starred: Boolean) {
        for (m in store.listMessagesByThread(threadId)) if (m.isStarred != starred) toggleStar(m.id, starred)
    }

    fun setThreadPinned(threadId: String, pinned: Boolean) { store.setThreadPinned(threadId, pinned); changed() }

    fun isThreadSpam(threadId: String) = store.isThreadSpam(threadId)

    /**
     * « Archiver »: the conversation leaves the list (kept on the phone under
     * « Archivés »). Moving the mail on the server would make the next sync drop it.
     */
    fun archiveThread(threadId: String) { store.setThreadArchived(threadId, true); changed() }
    fun unarchiveThread(threadId: String) { store.setThreadArchived(threadId, false); changed() }

    /** Archive every conversation with this sender (subscriptions screen). */
    fun archiveSender(address: String): Int {
        var count = 0
        for (t in store.listThreadSummaries(ListOptions())) {
            if (t.contact.address.equals(address, ignoreCase = true)) { store.setThreadArchived(t.thread.id, true); count++ }
        }
        changed()
        return count
    }

    /** « Signaler comme spam » / « Ce n’est pas du spam »: received mail moves on the server too. */
    suspend fun setThreadSpam(threadId: String, isSpam: Boolean) {
        for (m in store.listMessagesByThread(threadId)) {
            val account = store.getAccount(m.accountId) ?: continue
            if (isSameAddress(m.senderAddress, account.emailAddress)) continue
            val target = store.getFolderByRole(account.id, if (isSpam) FolderRole.SPAM else FolderRole.INBOX)
            val uid = m.remoteUid
            if (uid != null) {
                runCatching { provider(account.id)?.setSpam(uid, isSpam) }
                // New UID in the other folder: the next sync brings it back in place.
                store.setMessageRemoteUid(m.id, null)
            }
            if (target != null) store.moveMessageToFolder(m.id, target.id)
            if (isSpam && !m.isRead) store.setMessageRead(m.id, true)
        }
        store.recomputeThreadAggregates(threadId)
        changed()
    }

    /** Remove every message of a thread locally and on the server (moved to the trash). */
    suspend fun deleteThread(threadId: String) {
        val messages = store.listMessagesByThread(threadId)
        for (m in messages) deleteMessageNow(m)
        store.getThread(threadId)?.let { store.deleteEmptyThreads(it.accountId) }
        messages.firstOrNull()?.let { store.deleteEmptyThreads(it.accountId) }
        notifier.dismissThread(threadId)
        changed()
    }

    suspend fun deleteMessageById(messageId: String) {
        val m = store.getMessage(messageId) ?: return
        deleteMessageNow(m)
        store.deleteEmptyThreads(m.accountId)
        changed()
    }

    private suspend fun deleteMessageNow(m: Message) {
        val uid = m.remoteUid
        if (uid != null) runCatching { provider(m.accountId)?.moveToTrash(uid) }
        store.deleteMessage(m.id)
        store.recomputeThreadAggregates(m.threadId)
    }

    // ------------------------------------------------------------------- trash

    suspend fun listTrash(limitPerAccount: Int = 50): List<TrashedMail> {
        val result = ArrayList<TrashedMail>()
        for (account in store.listAccounts()) {
            val p = provider(account.id) ?: continue
            try {
                for (remote in p.listTrash(limitPerAccount)) {
                    result += TrashedMail(account.id, account.emailAddress, displayName(remote.senderAddress, remote.senderName).ifEmpty { remote.senderAddress }, remote)
                }
            } catch (e: Exception) {
                Log.w(TAG, "trash unavailable for ${account.emailAddress}: ${e.message}")
            }
        }
        return result.sortedByDescending { it.remote.receivedAt }
    }

    suspend fun listTrashConversations(limitPerAccount: Int = 50): List<TrashedConversation> {
        val items = listTrash(limitPerAccount)
        return groupTrashed(
            items,
            accountId = { it.accountId },
            input = { ThreadingInput(it.remote.messageIdHeader, it.remote.inReplyTo, it.remote.referencesHeader, it.remote.subject) },
            messageIdHeader = { it.remote.messageIdHeader },
            receivedAt = { it.remote.receivedAt },
        ).map { g ->
            val own = g.latest.accountAddress.lowercase()
            val counterpart = g.items.asReversed().firstOrNull { it.remote.senderAddress.lowercase() != own } ?: g.latest
            TrashedConversation(
                g.key, g.accountId, g.latest.accountAddress, counterpart.senderDisplayName, counterpart.remote.senderAddress,
                g.latest.remote.subject, g.latest.remote.bodyText.replace(Regex("\\s+"), " ").trim(), g.latest.remote.receivedAt, g.items,
            )
        }
    }

    /** « Vider la corbeille »: deleted for good on every account. */
    suspend fun emptyTrash(): Int {
        var deleted = 0
        for (account in store.listAccounts()) deleted += runCatching { provider(account.id)?.emptyTrash() ?: 0 }.getOrDefault(0)
        return deleted
    }

    /** Back in the inbox; the next sync brings it into its conversation. */
    suspend fun restoreTrashConversation(conversation: TrashedConversation) {
        for (item in conversation.items) provider(item.accountId)?.restoreFromTrash(item.remote)
        scope.launch { syncAll() }
    }

    // ------------------------------------------------------------- attachments

    private fun attachmentDir() = File(context.cacheDir, "attachments").apply { mkdirs() }

    /** Attachments of a conversation, by message id (older mail gets its list once). */
    fun getThreadAttachments(threadId: String): Map<String, List<Attachment>> =
        store.listAttachmentsByThread(threadId).groupBy { it.messageId }

    fun getMessageWithAttachments(messageId: String): Pair<Message, List<Attachment>>? =
        store.getMessage(messageId)?.let { it to store.listAttachmentsByMessage(messageId) }

    /** A local file for the attachment: the cached copy, else downloaded now. */
    suspend fun resolveAttachment(attachmentId: String): Attachment {
        val a = store.getAttachment(attachmentId) ?: throw MailError("NOT_FOUND", "Pièce jointe introuvable.")
        if (a.localPath != null && File(a.localPath).exists()) return a
        val m = store.getMessage(a.messageId)
        val uid = m?.remoteUid
        val part = a.remotePartId
        if (m == null || uid == null || part == null) throw MailError("OFFLINE", "Pièce jointe non disponible hors ligne.")
        val p = provider(m.accountId) ?: throw MailError("NO_ACCOUNT", "Compte non connecté.")
        store.setAttachmentState(a.id, DownloadState.DOWNLOADING)
        return try {
            val target = File(File(attachmentDir(), a.id).apply { mkdirs() }, a.filename.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "fichier" })
            p.downloadAttachment(uid, part, target)
            store.setAttachmentDownloaded(a.id, target.absolutePath)
            a.copy(localPath = target.absolutePath, downloadState = DownloadState.DOWNLOADED)
        } catch (e: Exception) {
            store.setAttachmentState(a.id, DownloadState.FAILED)
            throw e
        }
    }

    fun attachmentCacheSize(): Long = attachmentDir().walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun clearAttachmentCache() {
        attachmentDir().deleteRecursively()
        store.clearDownloadedAttachmentPaths()
        changed()
    }

    /** « Favoris hors ligne »: attachments of starred mail, within the preview size limit. */
    suspend fun downloadStarredAttachments(): Int {
        val limit = (maxOf(10.0, _settings.value.autoPreviewMaxMb) * 1024 * 1024).toLong()
        var n = 0
        for (a in store.listStarredRemoteAttachments()) {
            if (a.sizeBytes > limit) continue
            if (runCatching { resolveAttachment(a.id) }.isSuccess) n++
        }
        return n
    }

    // ------------------------------------------------------------ search, misc

    fun search(query: String): List<Message> = query.trim().takeIf { it.isNotEmpty() }?.let { store.searchMessages(it) } ?: emptyList()
    fun searchFiles(query: String) = query.trim().takeIf { it.isNotEmpty() }?.let { store.searchAttachmentsByName(it) } ?: emptyList()
    fun getCorrespondence(address: String): Correspondence = store.getCorrespondence(address)

    /**
     * People matching a search (name or address, accents ignored), each with the
     * conversations shown under them in the lists. Only the account on display.
     */
    fun searchPeople(query: String, limit: Int = 30): List<PersonResult> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        val active = activeAccountId()
        val accounts = store.listAccounts()
        val self = accounts.map { it.emailAddress }
        val seen = HashSet<String>()
        val candidates = store.listCorrespondents(self, limit = 5000, accountId = active).map {
            seen += it.address.lowercase()
            work.flamme.wouahmail.core.ContactSuggestion(displayName(it.address, it.name), it.address, it.count, it.lastAt)
        }.toMutableList()
        for ((address, c) in contacts.all()) {
            if (address.lowercase() !in seen && '@' in address) candidates += work.flamme.wouahmail.core.ContactSuggestion(c.name, address, 0, null)
        }
        val ranked = work.flamme.wouahmail.core.PeopleSearch.rank(candidates, q, now()).take(limit)
        if (ranked.isEmpty()) return emptyList()
        // Same grouping as the lists: a conversation belongs to the person it is with.
        val byContact = store.listThreadSummaries(ListOptions(accountId = active, includeArchived = true))
            .map(::withContactName)
            .groupBy { it.contact.address.lowercase() }
        return ranked.map { p ->
            val threads = byContact[p.address.lowercase()].orEmpty().sortedByDescending { it.lastMessage.receivedAt }
            PersonResult(p.name, p.address, threads, threads.firstOrNull()?.lastMessage?.receivedAt ?: p.lastAt)
        }
    }

    /** Recipients: everyone mail was exchanged with, then phone contacts never written to. */
    fun listContacts(): List<ContactSuggestion> {
        val accounts = store.listAccounts()
        val seen = HashSet<String>()
        val result = store.listCorrespondents(accounts.map { it.emailAddress })
            .filter { !isNoReplyAddress(it.address) }
            .map {
                seen += it.address.lowercase()
                ContactSuggestion(displayName(it.address, it.name), it.address, it.count, it.lastAt, photoFor(it.address))
            }.toMutableList()
        for ((address, c) in contacts.all()) {
            if (address !in seen && !isNoReplyAddress(address)) result += ContactSuggestion(c.name, address, 0, null, c.photoUri)
        }
        return result
    }

    // ------------------------------------------------------------------ drafts

    fun saveDraft(draftId: String?, accountId: String, to: String, cc: String, subject: String, body: String, inReplyTo: String? = null): String {
        val id = draftId ?: createId("drf")
        store.upsertDraft(Draft(id, accountId, parseAddressList(to), parseAddressList(cc), emptyList(), subject, body, now(), inReplyTo))
        return id
    }

    fun listDrafts() = store.listDrafts()
    fun getDraft(id: String) = store.getDraft(id)
    fun discardDraft(id: String) = store.deleteDraft(id)

    // -------------------------------------------------------------------- send


    private fun copyPicked(file: PickedAttachment, dir: File): File {
        dir.mkdirs()
        val target = File(dir, file.filename.replace(Regex("[/\\\\:*?\"<>|]"), "_").ifBlank { "fichier" })
        val uri = Uri.parse(file.uri)
        if (uri.scheme == null || uri.scheme == "file") File(uri.path ?: file.uri).copyTo(target, overwrite = true)
        else context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: throw MailError("UNREADABLE", "Pièce jointe illisible : ${file.filename}")
        return target
    }

    /** Name, type and size of a picked content:// file. */
    fun describePicked(uri: Uri): PickedAttachment {
        var name = uri.lastPathSegment ?: "fichier"
        var size = 0L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                c.getString(0)?.let { name = it }
                if (!c.isNull(1)) size = c.getLong(1)
            }
        }
        return PickedAttachment(uri.toString(), name, context.contentResolver.getType(uri) ?: "application/octet-stream", size)
    }

    suspend fun send(input: SendInput): SendResult = withContext(Dispatchers.IO) {
        val account = store.getAccount(input.accountId) ?: return@withContext SendResult.Failed("Compte introuvable")
        val provider = provider(account.id) ?: return@withContext SendResult.Failed("Compte non connecté")
        var to = parseAddressList(input.to)
        var cc = parseAddressList(input.cc)
        var subject = input.subject.trim()
        var inReplyTo: String? = null
        var references: String? = null
        input.replyToMessageId?.let(store::getMessage)?.let { parent ->
            val h = buildReplyHeaders(parent, account.emailAddress, input.mode)
            if (input.mode != ReplyMode.FORWARD) { to = h.to; cc = h.cc }
            if (subject.isEmpty()) subject = h.subject
            inReplyTo = h.inReplyTo
            references = h.references
        }
        if (to.isEmpty() && cc.isEmpty()) return@withContext SendResult.Failed("Ajoutez au moins un destinataire.")
        val outDir = File(context.cacheDir, "outgoing/${createId("o")}")
        val files = try {
            input.attachments.map { OutgoingFile(copyPicked(it, outDir).absolutePath, it.filename, it.mimeType) }
        } catch (e: Exception) {
            outDir.deleteRecursively()
            return@withContext SendResult.Failed("Pièce jointe illisible : ${e.message}")
        }
        val messageId = formatMessageId("${createId("m")}@${account.emailAddress.substringAfter('@')}")
        val mail = OutgoingMail(EmailAddress(account.displayName, account.emailAddress), to, cc, emptyList(), subject, input.body, inReplyTo, references, messageId, files)
        try {
            provider.send(mail)
        } catch (e: Exception) {
            outDir.deleteRecursively()
            return@withContext SendResult.Failed(e.message ?: "Envoi impossible")
        }
        runCatching { persistSent(account, mail, files) }.onFailure { Log.w(TAG, "sent copy not stored: ${it.message}") }
        outDir.deleteRecursively()
        changed()
        SendResult.Sent
    }

    /** Local copy of a sent mail, replaced in place by the server copy at the next sync. */
    private fun persistSent(account: Account, mail: OutgoingMail, files: List<OutgoingFile>) {
        val sentFolder = store.getFolderByRole(account.id, FolderRole.SENT) ?: return
        val known = HashMap<String, String>()
        for ((header, threadId) in store.threadIdsByMessageIdHeader(account.id)) parseMessageIds(header).forEach { known[it] = threadKeyOf(threadId) }
        val threadKey = computeThreadKey(ThreadingInput(mail.messageId, mail.inReplyTo, mail.references, mail.subject), known)
        val threadId = scopedThreadId(account.id, threadKey)
        val at = now()
        val sentId = localMessageId(account.id, parseMessageIds(mail.messageId).firstOrNull() ?: mail.messageId)
        store.sql.transaction {
            if (store.getThread(threadId) == null) store.upsertThread(Thread(threadId, account.id, normalizeSubject(mail.subject), at, 0, isPinned = false, isArchived = false))
            store.upsertMessage(
                Message(
                    id = sentId, accountId = account.id, folderId = sentFolder.id, remoteUid = null, messageIdHeader = mail.messageId,
                    inReplyTo = mail.inReplyTo, referencesHeader = mail.references, threadId = threadId, senderName = account.displayName,
                    senderAddress = account.emailAddress, to = mail.to, cc = mail.cc, subject = mail.subject, bodyText = mail.bodyText,
                    bodyHtmlSanitized = null, receivedAt = at, isRead = true, isStarred = false, hasAttachments = files.isNotEmpty(),
                ),
            )
            if (files.isNotEmpty()) {
                // The files stay viewable in the conversation right away.
                store.replaceMessageAttachments(sentId, files.mapIndexed { i, f ->
                    val id = "att_${deterministicId(sentId, i.toString(), f.filename)}"
                    val kept = File(File(attachmentDir(), id).apply { mkdirs() }, File(f.path).name)
                    File(f.path).copyTo(kept, overwrite = true)
                    Attachment(id, sentId, f.filename, f.mimeType, kept.length(), null, kept.absolutePath, DownloadState.DOWNLOADED)
                })
            }
            store.recomputeThreadAggregates(threadId)
        }
    }

    // ----------------------------------------------------------- subscriptions

    suspend fun listSubscriptions(): List<Subscription> {
        backfillUnsubscribeHeaders()
        val done = unsubscribedSenders()
        return store.listMailingSenders().map { Subscription(it, it.address.lowercase() in done) }
    }

    private fun unsubscribedSenders(): Set<String> = runCatching {
        val arr = JSONArray(store.getSetting(UNSUBSCRIBED_KEY) ?: "[]")
        (0 until arr.length()).map { arr.getString(it) }.toSet()
    }.getOrDefault(emptySet())

    private fun rememberUnsubscribed(address: String) {
        val done = unsubscribedSenders() + address.lowercase()
        store.setSetting(UNSUBSCRIBED_KEY, JSONArray(done.toList()).toString())
    }

    private suspend fun backfillUnsubscribeHeaders() {
        for (m in store.listMessagesMissingUnsubscribe(150)) {
            val p = provider(m.accountId)
            val uid = m.remoteUid
            if (p == null || uid == null) { store.setUnsubscribeHeaders(m.id, null, null); continue }
            val headers = runCatching { p.fetchUnsubscribeHeaders(uid) }.getOrNull() ?: return
            store.setUnsubscribeHeaders(m.id, headers.first ?: "", headers.second)
        }
    }

    /** RFC 8058 one-click POST when offered, else the unsubscribe email, else the page to open. */
    suspend fun unsubscribe(sender: MailingSender): UnsubscribeResult = withContext(Dispatchers.IO) {
        val targets = parseListUnsubscribe(sender.listUnsubscribe)
        val oneClick = Regex("list-unsubscribe=one-click", RegexOption.IGNORE_CASE).containsMatchIn(sender.listUnsubscribePost ?: "")
        if (targets.url != null && oneClick) {
            val ok = runCatching {
                val c = URL(targets.url).openConnection() as HttpURLConnection
                c.requestMethod = "POST"; c.doOutput = true; c.connectTimeout = 10_000; c.readTimeout = 10_000
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                c.outputStream.use { it.write("List-Unsubscribe=One-Click".toByteArray()) }
                val code = c.responseCode
                c.disconnect()
                code in 200..299
            }.getOrDefault(false)
            if (ok) { rememberUnsubscribed(sender.address); return@withContext UnsubscribeResult.Done }
        }
        targets.mailto?.let { mailto ->
            val raw = mailto.replaceFirst(Regex("^mailto:", RegexOption.IGNORE_CASE), "")
            val address = URLDecoder.decode(raw.substringBefore('?'), "UTF-8")
            val params = raw.substringAfter('?', "").split('&').filter { '=' in it }
                .associate { it.substringBefore('=').lowercase() to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
            val result = send(SendInput(sender.accountId, address, subject = params["subject"] ?: "unsubscribe", body = params["body"] ?: "unsubscribe"))
            if (result is SendResult.Sent) { rememberUnsubscribed(sender.address); return@withContext UnsubscribeResult.Done }
        }
        targets.url?.let { rememberUnsubscribed(sender.address); return@withContext UnsubscribeResult.Open(it) }
        UnsubscribeResult.Failed
    }

    // ------------------------------------------------------------------- rules

    fun listRules(): List<NotificationRule> = store.listRules()
    fun saveRule(rule: NotificationRule) = store.upsertRule(rule)
    fun setRuleEnabled(id: String, enabled: Boolean) = store.setRuleEnabled(id, enabled)
    fun deleteRule(id: String) = store.deleteRule(id)

    fun accountStatus(accountId: String): SyncStatus? = store.getAccount(accountId)?.syncStatus
}

fun work.flamme.wouahmail.core.MailboxQuery.toOptions(limit: Int = -1) = ListOptions(
    category = category, folderRole = folderRole, starredOnly = starredOnly, filter = filter,
    archivedOnly = archivedOnly, includeArchived = includeArchived, limit = limit,
)

/** `count` mails brought in by the run that ended at `at`. */
data class Arrival(val count: Int, val at: Long)

/** A person found by the search, with their conversations (newest first; none for a contact never written to). */
data class PersonResult(val name: String, val address: String, val threads: List<ThreadSummary>, val lastAt: Long?)
