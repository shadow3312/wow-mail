package work.flamme.wouahmail.core

private val PREFIX_PATTERN =
    Regex("""^(?:re|r[eé]p|r[eé]|fwd?|fw|tr|tr[ae]|aw|sv|vs|antw)\s*(?:\[\d+])?\s*:\s*""", RegexOption.IGNORE_CASE)
private val LIST_TAG_PATTERN = Regex("""^\s*(\[[^\]]*]\s*)""")

/** Remove every leading reply/forward prefix ("Re:", "Fwd:", "TR:", ...). */
fun stripSubjectPrefixes(subject: String?): String {
    var current = subject ?: ""
    repeat(20) {
        val tag = LIST_TAG_PATTERN.find(current)?.groupValues?.get(1) ?: ""
        val rest = current.substring(tag.length)
        val prefix = PREFIX_PATTERN.find(rest) ?: return current
        current = tag + rest.substring(prefix.value.length)
    }
    return current
}

/** Normalised subject used for grouping (prefixes removed, lower-cased, spaces collapsed). */
fun normalizeSubject(subject: String?): String =
    stripSubjectPrefixes(subject).replace(Regex("""\s+"""), " ").trim().lowercase()

fun hasSubjectPrefix(subject: String?): Boolean = PREFIX_PATTERN.containsMatchIn(subject ?: "")
