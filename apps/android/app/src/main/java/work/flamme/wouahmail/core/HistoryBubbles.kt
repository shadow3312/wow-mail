package work.flamme.wouahmail.core

import java.util.Calendar

/**
 * Chat bubbles rebuilt from quoted history: each quoted message missing from
 * the conversation becomes a bubble at its date, from its author.
 */
data class HistoryBubble(
    val id: String,
    val sourceId: String,
    val senderName: String,
    val senderAddress: String,
    val text: String,
    val receivedAt: Long,
    val dated: Boolean,
)

data class HistorySource(
    val id: String,
    val bodyText: String,
    val receivedAt: Long,
    val senderName: String,
    val senderAddress: String,
)

private val MONTHS = mapOf(
    "janv" to 0, "jan" to 0, "janvier" to 0, "january" to 0,
    "fevr" to 1, "févr" to 1, "fev" to 1, "fév" to 1, "feb" to 1, "fevrier" to 1, "février" to 1, "february" to 1,
    "mars" to 2, "mar" to 2, "march" to 2,
    "avr" to 3, "avril" to 3, "apr" to 3, "april" to 3,
    "mai" to 4, "may" to 4,
    "juin" to 5, "jun" to 5, "june" to 5,
    "juil" to 6, "juillet" to 6, "jul" to 6, "july" to 6,
    "aout" to 7, "août" to 7, "aug" to 7, "august" to 7,
    "sept" to 8, "sep" to 8, "septembre" to 8, "september" to 8,
    "oct" to 9, "octobre" to 9, "october" to 9,
    "nov" to 10, "novembre" to 10, "november" to 10,
    "dec" to 11, "déc" to 11, "decembre" to 11, "décembre" to 11, "december" to 11,
)

private val TIME = Regex("""(\d{1,2})\s*[:h]\s*(\d{2})(?:\s*([ap])\.?\s*m\.?)?""")
private val NUMERIC_DATE = Regex("""(\d{1,2})[/.](\d{1,2})[/.](\d{4})""")
private val WORDS = Regex("""[a-zàâäéèêëîïôöûüç]+|\d+""")

/** Dates as clients write them in attribution lines (local time); null when unknown. */
fun parseAttributionDate(text: String?): Long? {
    if (text.isNullOrEmpty()) return null
    val value = text.lowercase().replace(' ', ' ')
    val time = TIME.find(value)
    var hours = time?.groupValues?.get(1)?.toInt() ?: 0
    val minutes = time?.groupValues?.get(2)?.toInt() ?: 0
    val ampm = time?.groupValues?.get(3) ?: ""
    if (ampm == "p" && hours < 12) hours += 12
    if (ampm == "a" && hours == 12) hours = 0
    val dateless = if (time != null) value.replaceFirst(time.value, " ") else value
    var day: Int? = null
    var month: Int? = null
    var year: Int? = null
    val numeric = NUMERIC_DATE.find(dateless)
    if (numeric != null) {
        day = numeric.groupValues[1].toInt()
        month = numeric.groupValues[2].toInt() - 1
        year = numeric.groupValues[3].toInt()
    } else {
        for (word in WORDS.findAll(dateless).map { it.value }) {
            when {
                word.length == 4 && word.all(Char::isDigit) -> year = word.toInt()
                word.length <= 2 && word.all(Char::isDigit) && day == null -> day = word.toInt()
                month == null && MONTHS.containsKey(word) -> month = MONTHS[word]
            }
        }
    }
    if (day == null || month == null || year == null) return null
    val cal = Calendar.getInstance().apply {
        isLenient = true
        clear()
        set(year, month, day, hours, minutes, 0)
    }
    return if (cal.get(Calendar.DAY_OF_MONTH) != day) null else cal.timeInMillis
}

private fun norm(value: String) = value.replace(Regex("""\s+"""), " ").trim().lowercase()
private fun ownText(body: String) = norm(splitQuotedText(body).body)
private const val MAX_DEPTH = 40

class HistoryResult(val bubbles: List<HistoryBubble>, val covered: Set<String>)

fun historyBubbles(messages: List<HistorySource>): HistoryResult {
    val known = messages.map { ownText(it.bodyText) }.toMutableList()
    val bubbles = ArrayList<HistoryBubble>()
    val covered = HashSet<String>()
    for (message in messages.sortedByDescending { it.receivedAt }) {
        if (quoteOnlyText(message.bodyText) != null) continue
        var next: String? = splitQuotedText(message.bodyText).quoted ?: continue
        var ceiling = message.receivedAt
        var complete = true
        var depth = 0
        while (next != null && depth < MAX_DEPTH) {
            val block = parseQuoteBlock(next)
            val split = splitQuotedText(block.text)
            val text = tidyPlainText(split.body).trim()
            next = split.quoted
            val currentDepth = depth
            depth += 1
            if (text.isEmpty()) continue
            val normalized = norm(text)
            val already = known.any { sameText(it, normalized) } || bubbles.any { sameText(norm(it.text), normalized) }
            if (already) continue
            if (block.author == null && block.address == null) {
                complete = false
                continue
            }
            val parsed = parseAttributionDate(block.date)
            val dated = parsed != null && parsed <= ceiling + 60_000
            val receivedAt = if (dated) minOf(parsed!!, ceiling - 1) else ceiling - 1
            ceiling = receivedAt
            bubbles.add(
                HistoryBubble(
                    id = "hist:${message.id}:$currentDepth",
                    sourceId = message.id,
                    senderName = block.author ?: block.address ?: "",
                    senderAddress = block.address ?: "",
                    text = text,
                    receivedAt = receivedAt,
                    dated = dated,
                ),
            )
            known.add(normalized)
        }
        if (complete) covered.add(message.id)
    }
    return HistoryResult(bubbles.sortedBy { it.receivedAt }, covered)
}
