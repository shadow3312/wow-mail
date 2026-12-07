package work.flamme.wouahmail.core

private val DUPLICATED_TARGET =
    Regex("""([\w.+-]+@[\w-]+(?:\.[\w-]+)+|https?://[^\s<>*]+)(\*?)\s*<(?:mailto:)?\1>""", RegexOption.IGNORE_CASE)

/** Display clean-up for hard-wrapped plain-text bodies. */
fun tidyPlainText(text: String): String = text
    .replace(Regex("\r\n?"), "\n")
    .replace(DUPLICATED_TARGET, "$1$2")
    .replace(Regex("[ \t]+\n"), "\n")
    .replace(Regex("""([^\n])\n(?!https?:|www\.)(?=[a-zà-ÿ])"""), "$1 ")
    .replace(Regex("\n{3,}"), "\n\n")
    .trim()

data class EmphasisSegment(val text: String, val bold: Boolean)

private val EMPHASIS = Regex("""(^|[\s(<"'«])\*([^*\n]+?)\*(?=$|[\s.,;:!?)>"'»])""")

/** Splits `*bold*` markers into segments. */
fun splitEmphasis(text: String): List<EmphasisSegment> {
    val segments = ArrayList<EmphasisSegment>()
    var last = 0
    for (match in EMPHASIS.findAll(text)) {
        val start = match.range.first + match.groupValues[1].length
        if (start > last) segments.add(EmphasisSegment(text.substring(last, start), false))
        segments.add(EmphasisSegment(match.groupValues[2], true))
        last = start + match.groupValues[2].length + 2
    }
    if (last < text.length) segments.add(EmphasisSegment(text.substring(last), false))
    return segments
}
