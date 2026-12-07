package work.flamme.wouahmail.core

/** Who was added to or dropped from Cc from one message to the next. */
data class CopyChange(val added: List<EmailAddress>, val removed: List<EmailAddress>)

private fun participants(m: Message): Set<String> =
    (listOf(m.senderAddress) + m.to.map { it.address } + m.cc.map { it.address })
        .filter { it.isNotEmpty() }.map { it.lowercase() }.toSet()

fun copyChanges(messages: List<Message>, self: String): Map<String, CopyChange> {
    val me = self.lowercase()
    val result = HashMap<String, CopyChange>()
    for (i in 1 until messages.size) {
        val previous = messages[i - 1]
        val current = messages[i]
        val before = participants(previous)
        val now = participants(current)
        val added = current.cc.filter { it.address.lowercase() != me && it.address.lowercase() !in before }
        val removed = previous.cc.filter { it.address.lowercase() != me && it.address.lowercase() !in now }
        if (added.isNotEmpty() || removed.isNotEmpty()) result[current.id] = CopyChange(added, removed)
    }
    return result
}

/** « Marc Dupuis », « Marc et Bureau », « Marc, Bureau et 2 autres ». */
fun joinNames(people: List<EmailAddress>): String {
    val names = people.map { it.name.ifEmpty { it.address } }
    return when (names.size) {
        0 -> ""
        1 -> names[0]
        2 -> "${names[0]} et ${names[1]}"
        3 -> "${names[0]}, ${names[1]} et ${names[2]}"
        else -> "${names[0]}, ${names[1]} et ${names.size - 2} autres"
    }
}
