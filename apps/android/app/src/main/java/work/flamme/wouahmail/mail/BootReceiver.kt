package work.flamme.wouahmail.mail

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import work.flamme.wouahmail.WouahApp

/** Restarts background delivery after a reboot or an app update. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        runCatching { (context.applicationContext as WouahApp).applyBackgroundMode() }
    }
}
