package work.flamme.wouahmail

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import work.flamme.wouahmail.contacts.PhoneContacts
import work.flamme.wouahmail.core.RealtimeMode
import work.flamme.wouahmail.data.AndroidSql
import work.flamme.wouahmail.data.MailStore
import work.flamme.wouahmail.mail.CredentialStore
import work.flamme.wouahmail.mail.MailPushService
import work.flamme.wouahmail.mail.MailService
import work.flamme.wouahmail.mail.SyncJobService
import work.flamme.wouahmail.notify.Notifier

class WouahApp : Application() {
    lateinit var mail: MailService
        private set

    /** Work that must outlive a screen (a sent mail after its undo delay…). */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onCreate() {
        super.onCreate()
        instance = this
        CrashLog.install(this)
        val notifier = Notifier(this).also { it.configure() }
        mail = MailService(this, MailStore(AndroidSql(this)), CredentialStore(this), notifier, PhoneContacts(this))
        mail.loadState()
        applyBackgroundMode()
    }

    /**
     * Background delivery: IMAP IDLE service when « Notifications instantanées »
     * is on, plus a periodic sync job in every case (safety net).
     */
    fun applyBackgroundMode() {
        val hasAccounts = mail.hasAccounts()
        SyncJobService.schedule(this, hasAccounts)
        if (hasAccounts && mail.settings.value.realtimeMode == RealtimeMode.IDLE) {
            runCatching { MailPushService.start(this) }
        } else {
            MailPushService.stop(this)
        }
    }

    companion object {
        lateinit var instance: WouahApp
            private set
    }
}
