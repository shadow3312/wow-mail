package work.flamme.wouahmail.core

sealed class LinkSegment {
    abstract val text: String
    data class Text(override val text: String) : LinkSegment()
    data class Url(override val text: String, val href: String) : LinkSegment()
    data class Email(override val text: String, val href: String) : LinkSegment()
}

private val LINK = Regex("""\b(?:https?://|www\.)[^\s<>"']+|[\w.+-]+@[\w-]+(?:\.[\w-]+)+""", RegexOption.IGNORE_CASE)
private val TRAILING = Regex("""[.,;:!?)\]}'"»]+$""")
private val SCHEME = Regex("""^(https?://|www\.)""", RegexOption.IGNORE_CASE)
private val HTTP = Regex("^https?://", RegexOption.IGNORE_CASE)

/** Split plain text into text / link segments (URLs, www. hosts, addresses). */
fun linkify(text: String?): List<LinkSegment> {
    val source = text ?: ""
    val segments = ArrayList<LinkSegment>()
    var last = 0
    for (match in LINK.findAll(source)) {
        var raw = match.value
        val start = match.range.first
        val trailing = TRAILING.find(raw)?.value ?: ""
        if (trailing.isNotEmpty() && !(trailing.startsWith(")") && raw.contains('('))) {
            raw = raw.substring(0, raw.length - trailing.length)
        }
        if (raw.isEmpty()) continue
        if (start > last) segments.add(LinkSegment.Text(source.substring(last, start)))
        if (raw.contains('@') && !SCHEME.containsMatchIn(raw)) {
            segments.add(LinkSegment.Email(raw, "mailto:$raw"))
        } else {
            segments.add(LinkSegment.Url(raw, if (HTTP.containsMatchIn(raw)) raw else "https://$raw"))
        }
        last = start + raw.length
    }
    if (last < source.length) segments.add(LinkSegment.Text(source.substring(last)))
    return segments
}
