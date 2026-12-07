package work.flamme.wouahmail.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import work.flamme.wouahmail.MainActivity
import work.flamme.wouahmail.R
import work.flamme.wouahmail.core.Message
import work.flamme.wouahmail.core.NotificationContentMode
import work.flamme.wouahmail.core.NotificationRule
import work.flamme.wouahmail.core.QuietHours
import work.flamme.wouahmail.core.RuleAction
import work.flamme.wouahmail.core.RuleContext
import work.flamme.wouahmail.core.RuleMatchType
import work.flamme.wouahmail.core.VibrationMode
import work.flamme.wouahmail.core.buildPreview
import work.flamme.wouahmail.core.evaluateRules
import work.flamme.wouahmail.core.isQuietTime
import java.util.Calendar

data class BuiltInSound(val id: String, val name: String, val raw: Int?)

val BUILT_IN_SOUNDS = listOf(
    BuiltInSound("default", "Par défaut", null),
    BuiltInSound("soft", "Doux", R.raw.soft),
    BuiltInSound("chime", "Carillon", R.raw.chime),
    BuiltInSound("urgent", "Urgent", R.raw.urgent),
    BuiltInSound("none", "Aucun", null),
)

fun soundOf(id: String?) = BUILT_IN_SOUNDS.firstOrNull { it.id == id } ?: BUILT_IN_SOUNDS.first()

data class NotificationDecision(
    val notify: Boolean,
    val title: String,
    val body: String,
    val soundId: String?,
    val vibrationMode: VibrationMode,
    val reason: String,
    val matchedRuleId: String?,
)

/** Rules, then quiet hours (only a VIP notify rule pierces them), then the content mode. Pure. */
fun resolveNotification(
    message: Message,
    rules: List<NotificationRule>,
    defaultSound: String?,
    quietHours: QuietHours?,
    now: Long,
    contentMode: NotificationContentMode,
    isVip: Boolean = false,
): NotificationDecision {
    val d = evaluateRules(rules, RuleContext(message.senderAddress, message.subject, isVip), defaultSound, VibrationMode.DEFAULT)
    var notify = d.notify
    var reason = d.reason
    val hour = Calendar.getInstance().apply { timeInMillis = now }.get(Calendar.HOUR_OF_DAY)
    val vipRule = rules.firstOrNull { it.id == d.matchedRuleId }?.let { it.matchType == RuleMatchType.VIP && it.action == RuleAction.NOTIFY } == true
    if (notify && isQuietTime(quietHours, hour) && !vipRule) {
        notify = false
        reason = "Plage horaire silencieuse"
    }
    val sender = message.senderName.ifBlank { message.senderAddress }
    val subject = message.subject.ifBlank { "(sans objet)" }
    val (title, body) = when (contentMode) {
        NotificationContentMode.FULL -> {
            val preview = buildPreview(message.bodyText, 80)
            sender to (if (preview.isNotEmpty()) "$subject · $preview" else subject)
        }
        NotificationContentMode.SENDER -> sender to subject
        NotificationContentMode.HIDDEN -> "Nouveau message" to ""
    }
    return NotificationDecision(notify, title, body, d.soundId, d.vibrationMode, reason, d.matchedRuleId)
}

private const val SILENT_CHANNEL = "silent"
private const val SERVICE_CHANNEL = "realtime"
const val EXTRA_THREAD_ID = "threadId"
private val VIBRATION = longArrayOf(0, 250, 250, 250)
private val LONG_VIBRATION = longArrayOf(0, 600, 300, 600)

/**
 * System notifications. Android 8+ ties sound and vibration to a channel,
 * so there is one channel per sound (plus a silent one).
 */
class Notifier(private val context: Context) {
    private val manager by lazy { context.getSystemService(NotificationManager::class.java) }

    private fun channelId(soundId: String?, vibration: VibrationMode): String {
        val sound = soundOf(soundId)
        if (sound.id == "none" && vibration == VibrationMode.NONE) return SILENT_CHANNEL
        val vib = if (vibration == VibrationMode.LONG) "long" else if (vibration == VibrationMode.NONE) "novib" else "vib"
        return "mail_${sound.id}_$vib"
    }

    private fun soundUri(sound: BuiltInSound): Uri? = when {
        sound.raw != null -> Uri.parse("${ContentResolver.SCHEME_ANDROID_RESOURCE}://${context.packageName}/${sound.raw}")
        sound.id == "default" -> android.provider.Settings.System.DEFAULT_NOTIFICATION_URI
        else -> null
    }

    private fun ensureChannel(id: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || manager.getNotificationChannel(id) != null) return
        val channel = if (id == SILENT_CHANNEL) {
            NotificationChannel(id, "Silencieux", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Messages sans alerte sonore ni vibration."
                enableVibration(false); setSound(null, null)
            }
        } else {
            val (_, soundId, vib) = id.split('_')
            val sound = soundOf(soundId)
            val importance = NotificationManager.IMPORTANCE_HIGH // the highest a channel accepts
            NotificationChannel(id, "Messages · ${sound.name}${if (vib == "long") " · vibration longue" else ""}", importance).apply {
                description = "Notifications des messages suivis."
                setSound(soundUri(sound), AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build())
                enableVibration(vib != "novib")
                if (vib != "novib") vibrationPattern = if (vib == "long") LONG_VIBRATION else VIBRATION
            }
        }
        manager.createNotificationChannel(channel)
    }

    /** Create the usual channels up front (shown in the system settings). */
    fun configure() {
        ensureChannel(channelId("default", VibrationMode.DEFAULT))
        ensureChannel(SILENT_CHANNEL)
        serviceChannel()
    }

    fun canNotify(): Boolean =
        (Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()

    private fun openIntent(threadId: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            if (threadId != null) putExtra(EXTRA_THREAD_ID, threadId)
        }
        return PendingIntent.getActivity(context, threadId?.hashCode() ?: 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun tagOf(threadId: String) = "thread:$threadId"

    /** One notification per conversation: a newer mail replaces the previous one. */
    fun present(decision: NotificationDecision, threadId: String, receivedAt: Long) {
        if (!decision.notify || !canNotify()) return
        val channel = channelId(decision.soundId, decision.vibrationMode)
        ensureChannel(channel)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(decision.title)
            .setContentText(decision.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(decision.body))
            .setWhen(receivedAt).setShowWhen(true)
            .setCategory(NotificationCompat.CATEGORY_EMAIL)
            .setColor(0xFF3B5BDB.toInt())
            .setAutoCancel(true)
            .setGroup("mail")
            .setContentIntent(openIntent(threadId))
            .build()
        try { NotificationManagerCompat.from(context).notify(tagOf(threadId), 1, n) } catch (_: SecurityException) {}
    }

    /** The conversation was read (here or elsewhere): its notification leaves the tray. */
    fun dismissThread(threadId: String) { runCatching { manager.cancel(tagOf(threadId), 1) } }

    fun presentTest(soundId: String?) {
        if (!canNotify()) return
        val channel = channelId(soundId, VibrationMode.DEFAULT)
        ensureChannel(channel)
        val n = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Notification de test")
            .setContentText("Le son et la vibration sélectionnés seront utilisés.")
            .setColor(0xFF3B5BDB.toInt())
            .setAutoCancel(true)
            .build()
        try { NotificationManagerCompat.from(context).notify("test", 2, n) } catch (_: SecurityException) {}
    }

    fun serviceChannel(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && manager.getNotificationChannel(SERVICE_CHANNEL) == null) {
            manager.createNotificationChannel(
                NotificationChannel(SERVICE_CHANNEL, "Notifications instantanées", NotificationManager.IMPORTANCE_MIN).apply {
                    description = "Garde la connexion à vos boîtes mail ouverte."
                    setShowBadge(false)
                },
            )
        }
        return SERVICE_CHANNEL
    }

    fun serviceNotification(text: String) = NotificationCompat.Builder(context, serviceChannel())
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle("Wouah Mail")
        .setContentText(text)
        .setOngoing(true)
        .setPriority(NotificationCompat.PRIORITY_MIN)
        .setContentIntent(openIntent(null))
        .build()
}
