package work.flamme.wouahmail.avatars

import java.security.MessageDigest

/**
 * Where a sender's picture can come from without any Google permission:
 * Gravatar (the person), BIMI (the brand's official logo, published in DNS) and
 * the icon of the company's website. Pure logic, tested on the JVM.
 */
object AvatarSources {
    /** Personal mailboxes: their domain says nothing about the sender. */
    private val FREE_MAIL = setOf(
        "gmail.com", "googlemail.com", "outlook.com", "outlook.fr", "hotmail.com", "hotmail.fr", "live.com", "live.fr", "msn.com",
        "yahoo.com", "yahoo.fr", "ymail.com", "icloud.com", "me.com", "mac.com", "aol.com", "proton.me", "protonmail.com", "pm.me",
        "gmx.com", "gmx.fr", "gmx.de", "gmx.net", "orange.fr", "wanadoo.fr", "free.fr", "sfr.fr", "neuf.fr", "laposte.net", "bbox.fr",
        "yandex.com", "yandex.ru", "mail.ru", "zoho.com", "tutanota.com", "tuta.io", "hey.com", "fastmail.com", "qq.com", "163.com",
        "web.de", "libero.it", "rediffmail.com", "mail.com",
    )

    fun domainOf(address: String): String? =
        address.trim().lowercase().substringAfterLast('@', "").trim('.').takeIf { it.contains('.') && it.all { c -> c.isLetterOrDigit() || c == '.' || c == '-' } }

    fun isFreeMail(domain: String): Boolean = domain in FREE_MAIL || FREE_MAIL.any { domain.endsWith(".$it") }

    /** Gravatar's key: SHA-256 of the trimmed, lower-cased address. */
    fun gravatarUrl(address: String, size: Int = 256): String =
        "https://gravatar.com/avatar/${sha256(address.trim().lowercase())}?s=$size&d=404"

    /** mail.news.brand.com → brand.com, then news.brand.com… (BIMI falls back to the organisation). */
    fun domainCandidates(domain: String): List<String> {
        val labels = domain.split('.')
        if (labels.size <= 2) return listOf(domain)
        // Two-label public suffixes (co.uk, com.au…): keep three labels at least.
        val minLabels = if (labels[labels.size - 2].length <= 3 && labels.last().length == 2) 3 else 2
        return (labels.size downTo minLabels).map { labels.takeLast(it).joinToString(".") }.distinct().reversed()
    }

    /** `v=BIMI1; l=https://…/logo.svg; a=…` → the logo URL (https only). */
    fun parseBimi(record: String): String? {
        val clean = record.replace("\"", "").trim()
        if (!clean.startsWith("v=BIMI1", ignoreCase = true)) return null
        return clean.split(';').map { it.trim() }.firstOrNull { it.startsWith("l=", ignoreCase = true) }
            ?.substring(2)?.trim()?.takeIf { it.startsWith("https://") }
    }

    private val LINK = Regex("<link\\b[^>]*>", RegexOption.IGNORE_CASE)
    private val REL = Regex("\\brel\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val HREF = Regex("\\bhref\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE)
    private val SIZES = Regex("\\bsizes\\s*=\\s*[\"'](\\d+)x\\d+[\"']", RegexOption.IGNORE_CASE)

    /** Icons a home page declares, biggest first (apple-touch-icon wins ties). */
    fun iconLinks(html: String, base: String): List<String> = LINK.findAll(html).mapNotNull { m ->
        val tag = m.value
        val rel = REL.find(tag)?.groupValues?.get(1)?.lowercase() ?: return@mapNotNull null
        if ("icon" !in rel) return@mapNotNull null
        val href = HREF.find(tag)?.groupValues?.get(1)?.trim() ?: return@mapNotNull null
        if (href.startsWith("data:") || href.endsWith(".svg", ignoreCase = true)) return@mapNotNull null
        val size = SIZES.find(tag)?.groupValues?.get(1)?.toIntOrNull() ?: if ("apple" in rel) 180 else 16
        Triple(resolve(base, href), size, "apple" in rel)
    }.sortedWith(compareByDescending<Triple<String, Int, Boolean>> { it.second }.thenByDescending { it.third }).map { it.first }.distinct().toList()

    private fun resolve(base: String, href: String): String = when {
        href.startsWith("https://") -> href
        href.startsWith("http://") -> "https://" + href.removePrefix("http://")
        href.startsWith("//") -> "https:$href"
        href.startsWith("/") -> base.trimEnd('/') + href
        else -> base.trimEnd('/') + "/" + href
    }

    fun sha256(text: String): String = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
}
