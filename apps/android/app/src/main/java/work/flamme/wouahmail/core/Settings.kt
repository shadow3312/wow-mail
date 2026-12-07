package work.flamme.wouahmail.core

/**
 * How new mail reaches the phone while Wouah Mail is closed:
 * OFF = periodic background sync; IDLE = « Notifications instantanées ».
 */
enum class RealtimeMode(val key: String) {
    OFF("off"), IDLE("idle");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: IDLE
    }
}

enum class ThemePreference(val key: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: SYSTEM
    }
}

data class AppSettings(
    val biometricLock: Boolean = false,
    val contentMode: NotificationContentMode = NotificationContentMode.FULL,
    val defaultSoundId: String? = "default",
    val quietHours: QuietHours? = null,
    val theme: ThemePreference = ThemePreference.SYSTEM,
    val autoPreviewMaxMb: Double = 3.0,
    val cellularConfirmMb: Double = 10.0,
    val blockRemoteImages: Boolean = true,
    val offlineStarredAttachments: Boolean = false,
    val realtimeMode: RealtimeMode = RealtimeMode.IDLE,
    val permissionsIntroDone: Boolean = false,
    /** Account shown in the lists; null = every account together. */
    val activeAccountId: String? = null,
    /** Senders' pictures from Gravatar, brand logos (BIMI) and company websites. */
    val publicAvatars: Boolean = true,
)

private object Keys {
    const val BIOMETRIC = "security.biometricLock"
    const val CONTENT = "notification.contentMode"
    const val SOUND = "notification.defaultSoundId"
    const val QUIET = "notification.quietHours"
    const val THEME = "app.theme"
    const val AUTO_PREVIEW = "attachments.autoPreviewMaxMb"
    const val CELLULAR = "attachments.cellularConfirmMb"
    const val BLOCK_IMAGES = "privacy.blockRemoteImages"
    const val OFFLINE_STARRED = "attachments.offlineStarred"
    const val REALTIME = "notification.realtimeMode"
    const val INTRO = "app.permissionsIntroDone"
    const val ACTIVE_ACCOUNT = "app.activeAccountId"
    const val PUBLIC_AVATARS = "privacy.publicAvatars"
}

private fun bool(raw: String?, fallback: Boolean) = when (raw) { "true" -> true; "false" -> false; else -> fallback }
private fun num(raw: String?, fallback: Double) = raw?.toDoubleOrNull()?.takeIf { it >= 0 } ?: fallback

/** Quiet hours stored as « start:end ». */
private fun parseQuiet(raw: String?): QuietHours? {
    val parts = raw?.split(':') ?: return null
    if (parts.size != 2) return null
    val start = parts[0].toIntOrNull() ?: return null
    val end = parts[1].toIntOrNull() ?: return null
    return QuietHours(start, end)
}

fun parseAppSettings(raw: Map<String, String>): AppSettings {
    val d = AppSettings()
    val sound = raw[Keys.SOUND]
    return AppSettings(
        biometricLock = bool(raw[Keys.BIOMETRIC], d.biometricLock),
        contentMode = raw[Keys.CONTENT]?.let { NotificationContentMode.of(it) } ?: d.contentMode,
        defaultSoundId = when (sound) { null -> d.defaultSoundId; "" -> null; else -> sound },
        quietHours = if (raw.containsKey(Keys.QUIET)) parseQuiet(raw[Keys.QUIET]) else d.quietHours,
        theme = ThemePreference.of(raw[Keys.THEME]),
        autoPreviewMaxMb = num(raw[Keys.AUTO_PREVIEW], d.autoPreviewMaxMb),
        cellularConfirmMb = num(raw[Keys.CELLULAR], d.cellularConfirmMb),
        blockRemoteImages = bool(raw[Keys.BLOCK_IMAGES], d.blockRemoteImages),
        offlineStarredAttachments = bool(raw[Keys.OFFLINE_STARRED], d.offlineStarredAttachments),
        realtimeMode = RealtimeMode.of(raw[Keys.REALTIME]),
        permissionsIntroDone = bool(raw[Keys.INTRO], d.permissionsIntroDone),
        activeAccountId = raw[Keys.ACTIVE_ACCOUNT]?.takeIf { it.isNotEmpty() },
        publicAvatars = bool(raw[Keys.PUBLIC_AVATARS], d.publicAvatars),
    )
}

fun serializeAppSettings(s: AppSettings): Map<String, String> = mapOf(
    Keys.BIOMETRIC to s.biometricLock.toString(),
    Keys.CONTENT to s.contentMode.key,
    Keys.SOUND to (s.defaultSoundId ?: ""),
    Keys.QUIET to (s.quietHours?.let { "${it.startHour}:${it.endHour}" } ?: ""),
    Keys.THEME to s.theme.key,
    Keys.AUTO_PREVIEW to s.autoPreviewMaxMb.toString(),
    Keys.CELLULAR to s.cellularConfirmMb.toString(),
    Keys.BLOCK_IMAGES to s.blockRemoteImages.toString(),
    Keys.OFFLINE_STARRED to s.offlineStarredAttachments.toString(),
    Keys.REALTIME to s.realtimeMode.key,
    Keys.INTRO to s.permissionsIntroDone.toString(),
    Keys.ACTIVE_ACCOUNT to (s.activeAccountId ?: ""),
    Keys.PUBLIC_AVATARS to s.publicAvatars.toString(),
)

/** Within the quiet-hours window (wraps past midnight; start == end disables). */
fun isQuietTime(quiet: QuietHours?, hour: Int): Boolean {
    if (quiet == null || quiet.startHour == quiet.endHour) return false
    return if (quiet.startHour < quiet.endHour) hour in quiet.startHour until quiet.endHour
    else hour >= quiet.startHour || hour < quiet.endHour
}
