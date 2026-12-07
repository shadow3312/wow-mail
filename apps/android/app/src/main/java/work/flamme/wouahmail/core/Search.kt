package work.flamme.wouahmail.core

import java.text.Normalizer

private val SEPARATORS = Regex("""[^\p{L}\p{N}@._-]+""")

/** Safe FTS MATCH query: quoted tokens, the last one as a prefix. */
fun buildFtsQuery(input: String): String? {
    val tokens = input.lowercase().split(SEPARATORS).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return null
    return tokens.mapIndexed { i, t ->
        val quoted = "\"${t.replace("\"", "")}\""
        if (i == tokens.lastIndex) "$quoted*" else quoted
    }.joinToString(" ")
}

data class TextSegment(val text: String, val match: Boolean)

private val MARKS = Regex("\\p{M}+")

/** Lower-case, accent-free version of one code point (one char out). */
private fun fold(cp: Int): String {
    val s = String(Character.toChars(cp))
    val base = MARKS.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()
    return if (base.length == 1) base else s.lowercase().take(1).ifEmpty { s }
}

private fun codePoints(text: String): List<Int> = text.codePoints().toArray().toList()

fun searchTerms(query: String): List<String> = query.split(Regex("""\s+"""))
    .map { term -> codePoints(term).joinToString("") { fold(it) } }
    .filter { it.isNotEmpty() }
    .distinct()
    .sortedByDescending { it.length }

fun highlightSegments(text: String, query: String): List<TextSegment> {
    val terms = searchTerms(query)
    val cps = codePoints(text)
    if (terms.isEmpty() || cps.isEmpty()) return listOf(TextSegment(text, false))
    val folded = cps.joinToString("") { fold(it) }
    val marked = BooleanArray(cps.size)
    for (term in terms) {
        var from = 0
        while (true) {
            val at = folded.indexOf(term, from)
            if (at < 0) break
            for (i in at until minOf(at + term.length, marked.size)) marked[i] = true
            from = at + term.length
        }
    }
    val segments = ArrayList<TextSegment>()
    val buf = StringBuilder()
    var current: Boolean? = null
    cps.forEachIndexed { i, cp ->
        if (current != null && current != marked[i]) {
            segments.add(TextSegment(buf.toString(), current!!))
            buf.clear()
        }
        current = marked[i]
        buf.appendCodePoint(cp)
    }
    if (buf.isNotEmpty()) segments.add(TextSegment(buf.toString(), current ?: false))
    return segments
}

/** The text around the first match (single line), with « … » where it was cut. */
fun excerptAround(text: String, query: String, before: Int = 24, length: Int = 140): String {
    val flat = text.replace(Regex("""\s+"""), " ").trim()
    val cps = codePoints(flat)
    val folded = cps.joinToString("") { fold(it) }
    val hits = searchTerms(query).map { folded.indexOf(it) }.filter { it >= 0 }
    if (hits.isEmpty()) return String(cps.take(length).toIntArray(), 0, minOf(length, cps.size))
    val start = maxOf(0, hits.min() - before)
    val end = minOf(cps.size, start + length)
    val excerpt = String(cps.subList(start, end).toIntArray(), 0, end - start)
    return (if (start > 0) "…" else "") + excerpt + (if (start + length < cps.size) "…" else "")
}
