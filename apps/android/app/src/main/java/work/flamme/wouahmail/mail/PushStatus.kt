package work.flamme.wouahmail.mail

import java.util.concurrent.ConcurrentHashMap

/** What the real-time service is doing, for the diagnostic in the settings. */
object PushStatus {
    @Volatile var serviceRunning = false
    /** Account id → when its IDLE connection opened. */
    val connectedSince = ConcurrentHashMap<String, Long>()
    @Volatile var lastAnnouncedAt: Long? = null
    @Volatile var lastNotificationAt: Long? = null
}
