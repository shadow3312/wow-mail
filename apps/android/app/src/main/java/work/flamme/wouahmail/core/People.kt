package work.flamme.wouahmail.core

/**
 * People search: correspondents and phone contacts found by name or address,
 * insensitive to case and accents. Every word typed must match; names starting
 * with it come first, then addresses, then partial matches, and among equals the
 * people written to recently and often.
 */
object PeopleSearch {
    private val SEPARATORS = Regex("""[\s._\-+]+""")

    /** 0 when a word of the query matches nothing, else the weakest word's score (3, 2 or 1). */
    fun score(name: String, address: String, query: String): Int {
        val terms = normalizeForSearch(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (terms.isEmpty()) return 0
        val n = normalizeForSearch(name)
        val a = normalizeForSearch(address)
        val nameWords = n.split(SEPARATORS).filter { it.isNotEmpty() }
        val localWords = a.substringBefore('@').split(SEPARATORS).filter { it.isNotEmpty() }
        return terms.minOf { t ->
            when {
                nameWords.any { it.startsWith(t) } -> 3
                a.startsWith(t) || localWords.any { it.startsWith(t) } -> 2
                n.contains(t) || a.contains(t) -> 1
                else -> 0
            }
        }
    }

    /** Written to often and lately weighs more; never written to (phone contact only) is 0. */
    fun frecency(count: Int, lastAt: Long?, now: Long): Double {
        if (lastAt == null || count <= 0) return 0.0
        val ageDays = ((now - lastAt).coerceAtLeast(0) / 86_400_000.0)
        return count / (1.0 + ageDays / 30.0)
    }

    fun rank(candidates: List<ContactSuggestion>, query: String, now: Long): List<ContactSuggestion> =
        candidates.asSequence()
            .map { it to score(it.name, it.address, query) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<ContactSuggestion, Int>> { it.second }.thenByDescending { frecency(it.first.count, it.first.lastAt, now) }.thenBy { it.first.name.lowercase() })
            .map { it.first }
            .toList()
}
