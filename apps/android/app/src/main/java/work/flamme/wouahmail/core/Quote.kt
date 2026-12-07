package work.flamme.wouahmail.core

/**
 * Separate what someone actually wrote from the quoted history clients append
 * to replies, so a conversation reads like a chat (port of `@wouah/core/quote`).
 */
data class SplitQuote(val body: String, val quoted: String?)

/*
 * Whitespace classes spelled out: Android's regex engine rejects the `(?U)`
 * flag, and without it the JVM's \s ignores non-breaking spaces (Gmail puts
 * one before « : »). These behave the same on both.
 */
private const val SPACES = "\\u00A0\\u1680\\u2000-\\u200A\\u202F\\u205F\\u3000\\uFEFF"
/** Any whitespace, newlines included. */
private const val WS = "[\\s$SPACES]"
/** Whitespace on one line (no newline). */
private const val HS = "[ \\t\\u000B\\f\\r$SPACES]"
/** Not whitespace. */
private const val NWS = "[^\\s$SPACES]"

/**
 * "Le …, X a écrit :" / "On …, X wrote:", up to three lines; a wrapped line is
 * never blank and never starts a new « Le / On ».
 */
private val ATTRIBUTION = Regex(
    "(^|\\n)$HS*((?:Le|On)\\b[^\\n]{0,200}(?:\\n(?!$HS*(?:Le|On)\\b)(?=[^\\n]*$NWS)[^\\n]{0,200}){0,2}?(?:a$WS+écrit|wrote)$HS*:)$HS*(\\n|$)",
    setOf(RegexOption.IGNORE_CASE),
)

private val OUTLOOK_SEPARATORS = listOf(
    Regex("""(^|\n)[ \t]*-{2,}[ \t]*(?:Original Message|Message d'origine|Forwarded message|Message transféré)[ \t]*-{2,}""", RegexOption.IGNORE_CASE),
    Regex("""(^|\n)[ \t]*_{8,}[ \t]*\n[ \t]*(?:De|From)[ \t]*:""", RegexOption.IGNORE_CASE),
    Regex("""(^|\n)[ \t]*(?:De|From)[ \t]*:[^\n]+\n[ \t]*(?:Envoyé|Sent|Date)[ \t]*:[^\n]+\n""", RegexOption.IGNORE_CASE),
)

private val QUOTED_OR_BLANK = Regex("^$WS*(>|$)")

fun splitQuotedText(text: String?): SplitQuote {
    val source = (text ?: "").replace("\r\n", "\n")
    var cut = -1
    ATTRIBUTION.find(source)?.let { cut = it.range.first + it.groupValues[1].length }
    for (separator in OUTLOOK_SEPARATORS) {
        val match = separator.find(source) ?: continue
        val index = match.range.first + match.groupValues[1].length
        cut = if (cut == -1) index else minOf(cut, index)
    }
    if (cut == -1) {
        val lines = source.split("\n")
        var start = lines.size
        while (start > 0 && QUOTED_OR_BLANK.containsMatchIn(lines[start - 1])) start -= 1
        val quotedLines = lines.subList(start, lines.size).filter { it.trim().startsWith(">") }
        if (quotedLines.isNotEmpty() && start > 0) cut = lines.subList(0, start).joinToString("\n").length
    }
    if (cut <= 0) return SplitQuote(source.trim(), null)
    val body = source.substring(0, cut).trim()
    val quoted = source.substring(cut).trim()
    return if (body.isEmpty()) SplitQuote(source.trim(), null) else SplitQuote(body, quoted.ifEmpty { null })
}

/** One quoted message: who wrote it, when, and what (one quoting level removed). */
data class QuoteBlock(val author: String?, val address: String?, val date: String?, val text: String)

private val ATTRIBUTION_LINE = Regex(
    "^(?:Le|On)$WS+(.+),$WS*([^,<\\n]+?)$WS*(?:<$WS*([^>\\s$SPACES]+)$WS*>)?$WS*(?:a$WS+écrit|wrote)$WS*:?$WS*$",
    RegexOption.IGNORE_CASE,
)
private val TIMED_AUTHOR = Regex("""^(.*\d{1,2}[:h]\d{2}(?:\s*[AP]M)?)\s+(.+)$""", RegexOption.IGNORE_CASE)
private val ONE_QUOTE_LEVEL = Regex("^$HS*>$HS?")

private fun isFullyQuoted(text: String): Boolean {
    val lines = text.split("\n").filter { it.trim().isNotEmpty() }
    return lines.isNotEmpty() && lines.all { it.trim().startsWith(">") }
}

/** Remove one level of "> " quoting from every line. */
fun unquoteOnce(text: String): String = text.split("\n").joinToString("\n") { ONE_QUOTE_LEVEL.replaceFirst(it, "") }

fun parseQuoteBlock(quoted: String): QuoteBlock {
    val source = quoted.replace("\r\n", "\n").trim()
    val match = ATTRIBUTION.find(source)
    val startsWithAttribution = match != null && match.range.first + match.groupValues[1].length == 0
    if (!startsWithAttribution && isFullyQuoted(source)) return parseQuoteBlock(unquoteOnce(source))
    var author: String? = null
    var address: String? = null
    var date: String? = null
    var rest = source
    if (match != null && startsWithAttribution) {
        val line = match.groupValues[2].replace(Regex("""\s*\n\s*"""), " ").trim()
        ATTRIBUTION_LINE.find(line)?.let { parts ->
            date = parts.groupValues[1].trim()
            author = parts.groupValues[2].trim()
            address = parts.groupValues[3].trim().ifEmpty { null }
            TIMED_AUTHOR.find(author!!)?.let { timed ->
                date = "$date, ${timed.groupValues[1]}"
                author = timed.groupValues[2]
            }
        }
        rest = source.substring(match.range.last + 1)
    }
    val text = unquoteOnce(rest)
        .replaceFirst(Regex("""^\s*\n"""), "")
        .replace(Regex("\n{3,}"), "\n\n")
        .trimEnd()
    return QuoteBlock(author, address, date, text)
}

/** A message that is nothing but a quote: the quote, else null. */
fun quoteOnlyText(text: String?): String? {
    val source = (text ?: "").replace("\r\n", "\n").trim()
    if (source.isEmpty()) return null
    if (splitQuotedText(source).quoted != null) return null
    val attribution = ATTRIBUTION.find(source)
    if (attribution != null && attribution.range.first + attribution.groupValues[1].length == 0) return source
    val lines = source.split("\n").filter { it.trim().isNotEmpty() }
    return if (lines.isNotEmpty() && lines.all { it.trim().startsWith(">") }) source else null
}

/** Same message give or take reflow and a signature; short texts must match exactly. */
fun sameText(a: String, b: String): Boolean {
    if (a.isEmpty() || b.isEmpty()) return false
    if (a == b) return true
    val (shorter, longer) = if (a.length <= b.length) a to b else b to a
    return shorter.length >= 24 && longer.startsWith(shorter.take(60))
}

internal fun normalizeForMatch(value: String) = value.replace(Regex("""\s+"""), " ").trim().lowercase()

/** The message of the conversation a quote comes from, newest first. */
fun <T> findQuotedMessage(quoted: String, messages: List<T>, id: (T) -> String, body: (T) -> String, excludeId: String? = null): T? {
    val block = parseQuoteBlock(quoted)
    val quotedOwn = normalizeForMatch(splitQuotedText(block.text).body)
    if (quotedOwn.isEmpty()) return null
    for (candidate in messages.asReversed()) {
        if (id(candidate) == excludeId) continue
        val own = normalizeForMatch(splitQuotedText(body(candidate)).body)
        if (sameText(own, quotedOwn)) return candidate
    }
    return null
}
