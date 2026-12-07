package work.flamme.wouahmail.mail

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/** IMAP/SMTP settings and password of one account. */
data class ImapAccountConfig(
    val imap: ServerSettings,
    val smtp: ServerSettings,
    val username: String,
    val password: String,
    val presetId: String? = null,
) {
    val imapServer get() = ServerConfig(imap.host, imap.port, imap.security, username, password)
    val smtpServer get() = ServerConfig(smtp.host, smtp.port, smtp.security, username, password)
}

/** Passwords never reach SQLite: Android Keystore-backed encrypted preferences. */
class CredentialStore(context: Context) {
    private val prefs: SharedPreferences = runCatching {
        EncryptedSharedPreferences.create(
            "wouah_credentials",
            MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC),
            context,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }.getOrElse { context.getSharedPreferences("wouah_credentials_fallback", Context.MODE_PRIVATE) }

    fun save(accountId: String, c: ImapAccountConfig) {
        prefs.edit()
            .putString("$accountId.imap", "${c.imap.host}|${c.imap.port}|${c.imap.security.key}")
            .putString("$accountId.smtp", "${c.smtp.host}|${c.smtp.port}|${c.smtp.security.key}")
            .putString("$accountId.user", c.username)
            .putString("$accountId.password", c.password)
            .putString("$accountId.preset", c.presetId ?: "")
            .apply()
    }

    private fun server(raw: String?): ServerSettings? {
        val parts = raw?.split('|') ?: return null
        if (parts.size != 3) return null
        return ServerSettings(parts[0], parts[1].toIntOrNull() ?: return null, Security.of(parts[2]))
    }

    fun load(accountId: String): ImapAccountConfig? {
        val imap = server(prefs.getString("$accountId.imap", null)) ?: return null
        val smtp = server(prefs.getString("$accountId.smtp", null)) ?: return null
        return ImapAccountConfig(
            imap, smtp,
            prefs.getString("$accountId.user", "") ?: "",
            prefs.getString("$accountId.password", "") ?: "",
            prefs.getString("$accountId.preset", "")?.ifEmpty { null },
        )
    }

    fun remove(accountId: String) {
        prefs.edit().apply { listOf("imap", "smtp", "user", "password", "preset").forEach { remove("$accountId.$it") } }.apply()
    }
}
