package work.flamme.wouahmail.mail

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** Servers of an address: known service, then Thunderbird's database (domain only), then imap.<domain>. */
data class DiscoveredSettings(val imap: ServerSettings, val smtp: ServerSettings, val source: String, val preset: MailServicePreset? = null)

private fun parseServer(xml: String, tag: String, type: String): ServerSettings? {
    val pattern = Regex("<$tag[^>]*type=\"$type\"[^>]*>([\\s\\S]*?)</$tag>", RegexOption.IGNORE_CASE)
    for (m in pattern.findAll(xml)) {
        val block = m.groupValues[1]
        val host = Regex("<hostname>([^<]+)</hostname>", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.trim()
        val port = Regex("<port>(\\d+)</port>", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.toIntOrNull()
        val socket = Regex("<socketType>([^<]+)</socketType>", RegexOption.IGNORE_CASE).find(block)?.groupValues?.get(1)?.trim()?.uppercase()
        if (host.isNullOrEmpty() || port == null) continue
        val security = when (socket) { "SSL" -> Security.SSL; "STARTTLS" -> Security.STARTTLS; else -> null } ?: continue
        return ServerSettings(host, port, security)
    }
    return null
}

fun parseAutoconfig(xml: String): Pair<ServerSettings, ServerSettings>? {
    val imap = parseServer(xml, "incomingServer", "imap") ?: return null
    val smtp = parseServer(xml, "outgoingServer", "smtp") ?: return null
    return imap to smtp
}

suspend fun discoverSettings(email: String): DiscoveredSettings {
    presetForAddress(email)?.let { return DiscoveredSettings(it.imap, it.smtp, "preset", it) }
    val domain = domainOf(email)
    if (domain.isNotEmpty()) {
        val parsed = withContext(Dispatchers.IO) {
            runCatching {
                val conn = URL("https://autoconfig.thunderbird.net/v1.1/${URLEncoder.encode(domain, "UTF-8")}").openConnection() as HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                try {
                    if (conn.responseCode == 200) parseAutoconfig(conn.inputStream.bufferedReader().readText()) else null
                } finally {
                    conn.disconnect()
                }
            }.getOrNull()
        }
        if (parsed != null) return DiscoveredSettings(parsed.first, parsed.second, "autoconfig")
    }
    val (imap, smtp) = guessSettings(email)
    return DiscoveredSettings(imap, smtp, "guess")
}
