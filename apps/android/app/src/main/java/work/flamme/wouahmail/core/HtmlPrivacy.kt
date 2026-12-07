package work.flamme.wouahmail.core

private val REMOTE_IMG = Regex("""(<img\b[^>]*?)\ssrc\s*=\s*(["'])(https?:[^"']*)\2""", RegexOption.IGNORE_CASE)

/** Remote images move to `data-mailyo-src` so nothing is fetched until asked. */
fun blockRemoteImages(html: String): Pair<String, Int> {
    var blocked = 0
    val result = REMOTE_IMG.replace(html) { m ->
        blocked++
        "${m.groupValues[1]} data-mailyo-src=${m.groupValues[2]}${m.groupValues[3]}${m.groupValues[2]}"
    }
    return result to blocked
}

fun hostOf(url: String): String? =
    Regex("""^https?://([^/?#:]+)""", RegexOption.IGNORE_CASE).find(url.trim())?.groupValues?.get(1)?.lowercase()?.removePrefix("www.")

/** Displayed domain when a link's text shows another site than its real target. */
fun deceptiveLinkDomain(text: String, href: String): String? {
    val target = hostOf(href) ?: return null
    val shown = Regex("""(?:https?://)?(?:www\.)?([a-z0-9-]+(?:\.[a-z0-9-]+)+)""", RegexOption.IGNORE_CASE).find(text.trim()) ?: return null
    val displayed = shown.groupValues[1].lowercase()
    if (!Regex("""\.[a-z]{2,}$""").containsMatchIn(displayed)) return null
    val sameSite = target == displayed || target.endsWith(".$displayed") || displayed.endsWith(".$target")
    return if (sameSite) null else displayed
}

data class UnsubscribeTargets(val url: String?, val mailto: String?)

fun parseListUnsubscribe(header: String?): UnsubscribeTargets {
    var url: String? = null
    var mailto: String? = null
    if (header.isNullOrEmpty()) return UnsubscribeTargets(null, null)
    for (m in Regex("<([^>]+)>").findAll(header)) {
        val v = m.groupValues[1].trim()
        if (v.startsWith("https://", ignoreCase = true) && url == null) url = v
        else if (v.startsWith("mailto:", ignoreCase = true) && mailto == null) mailto = v
    }
    return UnsubscribeTargets(url, mailto)
}
