package work.flamme.wouahmail.mail

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.sun.mail.imap.IMAPFolder
import com.sun.mail.imap.IMAPStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import work.flamme.wouahmail.WouahApp
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import javax.mail.AuthenticationFailedException
import javax.mail.Folder
import javax.mail.event.MessageCountAdapter
import javax.mail.event.MessageCountEvent

/**
 * « Notifications instantanées »: a foreground service (remoteMessaging)
 * keeping one IMAP IDLE connection per account. When the server announces
 * mail, that account is synced; the sync rings like any other (rules, quiet
 * hours). IDLE is renewed every 9 minutes, reconnects with backoff and as soon
 * as the network comes back.
 */
class MailPushService : Service() {
    companion object {
        private const val NOTIFICATION_ID = 7342

        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, MailPushService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, MailPushService::class.java))
        }
    }

    private val watchers = ConcurrentHashMap<String, Watcher>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val pendingSyncs = ConcurrentHashMap<String, Job>()
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val mail get() = (application as WouahApp).mail

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        val notification = mail.notifier.serviceNotification("Wouah Mail reste à l’écoute de vos nouveaux emails")
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_REMOTE_MESSAGING else 0
        // Android 12+ may refuse a foreground start from the background (restart
        // after the process was killed…): give up quietly, the periodic job remains.
        started = runCatching { ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, type) }
            .onFailure { work.flamme.wouahmail.CrashLog.recordNonFatal(this, "Démarrage du temps réel", it) }.isSuccess
        work.flamme.wouahmail.CrashLog.note("temps réel : service ${if (started) "démarré" else "refusé par Android"}")
        PushStatus.serviceRunning = started
        if (!started) { stopSelf(); return }
        watchNetwork()
    }

    private var started = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!started) return START_NOT_STICKY
        runCatching { reload() }.onFailure { work.flamme.wouahmail.CrashLog.recordNonFatal(this, "Temps réel", it) }
        return START_STICKY
    }

    /** Start watchers for new accounts, stop those of removed or changed ones. */
    private fun reload() {
        val wanted = mail.listAccounts().mapNotNull { a -> mail.credentialsFor(a.id)?.let { a.id to it.imapServer } }.toMap()
        if (wanted.isEmpty()) { stopSelf(); return }
        for ((id, w) in watchers) {
            if (wanted[id] != w.server) { w.shutdown(); watchers.remove(id) }
        }
        for ((id, server) in wanted) watchers.computeIfAbsent(id) { Watcher(id, server).also { it.start() } }
    }

    override fun onDestroy() {
        PushStatus.serviceRunning = false
        PushStatus.connectedSince.clear()
        work.flamme.wouahmail.CrashLog.note("temps réel : service arrêté")
        watchers.values.forEach { it.shutdown() }
        watchers.clear()
        networkCallback?.let { runCatching { getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(it) } }
        super.onDestroy()
    }

    private fun watchNetwork() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { watchers.values.forEach { it.reconnectNow() } }
        }
        runCatching {
            getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(callback)
            networkCallback = callback
        }
    }

    /** Accounts announced again while their sync was running. */
    private val again = ConcurrentHashMap.newKeySet<String>()

    /**
     * Several IDLE events in a row make one sync; an event during that sync makes
     * one more afterwards (it may announce mail the running sync did not list).
     */
    private fun requestSync(accountId: String) {
        if (pendingSyncs[accountId]?.isActive == true) { again.add(accountId); return }
        pendingSyncs[accountId] = scope.launch {
            while (true) {
                delay(1500)
                again.remove(accountId)
                runCatching { mail.syncAccount(accountId) }
                    .onFailure { work.flamme.wouahmail.CrashLog.note("temps réel : synchro impossible ($it)") }
                if (!again.remove(accountId)) break
            }
        }
    }

    private inner class Watcher(val accountId: String, val server: ServerConfig) : Thread("wouah-idle-$accountId") {
        @Volatile private var stopped = false
        @Volatile private var reconnectRequested = false
        @Volatile private var store: IMAPStore? = null
        @Volatile private var folder: IMAPFolder? = null
        private val lock = Object()
        private val keepAlive = Executors.newSingleThreadScheduledExecutor()

        init {
            isDaemon = true
            // Ends the current IDLE every 9 minutes and proves the link is alive.
            keepAlive.scheduleWithFixedDelay({
                runCatching { folder?.takeIf { it.isOpen }?.messageCount }.onFailure { reconnectNow() }
            }, 9, 9, TimeUnit.MINUTES)
        }

        fun shutdown() {
            stopped = true
            keepAlive.shutdownNow()
            closeInBackground()
            interrupt()
            synchronized(lock) { lock.notifyAll() }
        }

        fun reconnectNow() {
            reconnectRequested = true
            closeInBackground()
            synchronized(lock) { lock.notifyAll() }
        }

        private fun closeInBackground() {
            val f = folder
            val s = store
            folder = null
            store = null
            if (f == null && s == null) return
            Thread({
                runCatching { f?.takeIf { it.isOpen }?.close(false) }
                runCatching { s?.close() }
            }, "wouah-close-$accountId").apply { isDaemon = true }.start()
        }

        override fun run() {
            var backoff = 5_000L
            while (!stopped) {
                try {
                    val s = ImapClient.openStore(server)
                    store = s
                    val inbox = s.getFolder("INBOX") as IMAPFolder
                    inbox.open(Folder.READ_ONLY)
                    folder = inbox
                    inbox.addMessageCountListener(object : MessageCountAdapter() {
                        override fun messagesAdded(e: MessageCountEvent) {
                            PushStatus.lastAnnouncedAt = System.currentTimeMillis()
                            work.flamme.wouahmail.CrashLog.note("temps réel : nouveau mail annoncé")
                            requestSync(accountId)
                        }
                    })
                    work.flamme.wouahmail.CrashLog.note("temps réel : IDLE connecté")
                    PushStatus.connectedSince[accountId] = System.currentTimeMillis()
                    // Mail that arrived while the connection was down.
                    requestSync(accountId)
                    backoff = 5_000L
                    while (!stopped && inbox.isOpen) inbox.idle(false)
                } catch (e: AuthenticationFailedException) {
                    // A refused password: retry rarely (the app shows the error when opened).
                    work.flamme.wouahmail.CrashLog.note("temps réel : connexion refusée par le serveur ($e)")
                    backoff = 30 * 60_000L
                } catch (e: Exception) {
                    // Network or server error: reconnect with backoff.
                    if (!stopped) work.flamme.wouahmail.CrashLog.note("temps réel : connexion perdue, nouvel essai (${e.javaClass.simpleName})")
                } finally {
                    PushStatus.connectedSince.remove(accountId)
                    runCatching { folder?.takeIf { it.isOpen }?.close(false) }
                    runCatching { store?.close() }
                    folder = null
                    store = null
                }
                if (stopped) break
                if (reconnectRequested) { reconnectRequested = false; backoff = 5_000L; continue }
                synchronized(lock) { runCatching { lock.wait(backoff) } }
                if (reconnectRequested) { reconnectRequested = false; backoff = 5_000L }
                else backoff = minOf(backoff * 2, 5 * 60_000L)
            }
        }
    }
}
