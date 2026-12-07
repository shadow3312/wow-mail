package work.flamme.wouahmail.core

/**
 * Which name to show for an address: saved contact (phone), the person's own
 * From name, the current header name, a name seen in To/Cc, then nothing.
 */
data class NameRow(
    val senderName: String,
    val senderAddress: String,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
)

private val ADDRESS_LIKE = Regex("""^[^\s@]+@[^\s@]+$""")

/** A display name worth keeping: not empty, not the address itself. */
fun meaningfulName(name: String?, address: String): String {
    val trimmed = (name ?: "").trim().trim('"', '\'').trim()
    if (trimmed.isEmpty()) return ""
    val lower = trimmed.lowercase()
    if (lower == address.trim().lowercase() || ADDRESS_LIKE.matches(lower)) return ""
    return trimmed
}

class NameBook {
    private val own = HashMap<String, String>()
    private val seen = HashMap<String, String>()

    fun add(row: NameRow) {
        meaningfulName(row.senderName, row.senderAddress).takeIf { it.isNotEmpty() }
            ?.let { own[row.senderAddress.lowercase()] = it }
        for (person in row.to + row.cc) {
            meaningfulName(person.name, person.address).takeIf { it.isNotEmpty() }
                ?.let { seen[person.address.lowercase()] = it }
        }
    }

    fun resolve(address: String, headerName: String? = null, savedName: String? = null): String {
        val key = address.trim().lowercase()
        return meaningfulName(savedName, address).ifEmpty { null }
            ?: own[key]
            ?: meaningfulName(headerName, address).ifEmpty { null }
            ?: seen[key]
            ?: ""
    }

    companion object {
        /** Rows oldest first: later mails win. */
        fun fromRows(rows: List<NameRow>) = NameBook().apply { rows.forEach(::add) }
    }
}
