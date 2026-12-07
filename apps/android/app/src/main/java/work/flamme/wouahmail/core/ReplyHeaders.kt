package work.flamme.wouahmail.core

import java.util.Calendar

enum class ReplyMode { REPLY, REPLY_ALL, FORWARD }

data class ComposeHeaders(
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val subject: String,
    val inReplyTo: String?,
    val references: String?,
)

private val FORWARD_PREFIX = Regex("""^\s*fwd?\s*:""", RegexOption.IGNORE_CASE)

private fun buildSubject(subject: String, mode: ReplyMode): String = when (mode) {
    ReplyMode.FORWARD -> if (FORWARD_PREFIX.containsMatchIn(subject)) subject else "Fwd: $subject"
    else -> if (hasSubjectPrefix(subject)) subject else "Re: $subject"
}

private fun dedupeAddresses(addresses: List<EmailAddress>, self: String): List<EmailAddress> {
    val seen = HashSet<String>()
    return addresses.filter {
        val key = it.address.trim().lowercase()
        key.isNotEmpty() && !isSameAddress(it.address, self) && seen.add(key)
    }
}

fun buildReplyHeaders(message: Message, selfAddress: String, mode: ReplyMode): ComposeHeaders {
    val sender = EmailAddress(message.senderName.ifEmpty { message.senderAddress }, message.senderAddress)
    if (mode == ReplyMode.FORWARD) return ComposeHeaders(emptyList(), emptyList(), buildSubject(message.subject, mode), null, null)
    val cc = if (mode == ReplyMode.REPLY_ALL) {
        dedupeAddresses(message.to + message.cc, selfAddress).filter { !isSameAddress(it.address, sender.address) }
    } else emptyList()
    val ownId = parseMessageIds(message.messageIdHeader)
    val references = parseMessageIds(message.referencesHeader) + ownId
    return ComposeHeaders(
        to = listOf(sender),
        cc = cc,
        subject = buildSubject(message.subject, mode),
        inReplyTo = ownId.firstOrNull()?.let(::formatMessageId),
        references = references.takeIf { it.isNotEmpty() }?.joinToString(" ") { formatMessageId(it) },
    )
}

/** « Euloge Ngouma <euloge@akieni.com> », or the address alone. */
fun formatPerson(person: EmailAddress): String {
    val name = person.name.trim()
    return if (name.isNotEmpty() && !name.equals(person.address, ignoreCase = true)) "$name <${person.address}>" else person.address
}

fun forwardSubject(subject: String): String =
    if (Regex("""^\s*(tr|fwd?)\s*:""", RegexOption.IGNORE_CASE).containsMatchIn(subject)) subject
    else "Tr : ${subject.ifEmpty { "(Sans objet)" }}"

private val DAYS = listOf("dimanche", "lundi", "mardi", "mercredi", "jeudi", "vendredi", "samedi")
val MONTHS_FR = listOf("janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août", "septembre", "octobre", "novembre", "décembre")

/** « samedi 6 juin 2026 à 16:06 » */
fun formatForwardDate(timestamp: Long): String {
    val c = Calendar.getInstance().apply { timeInMillis = timestamp }
    return "${DAYS[c.get(Calendar.DAY_OF_WEEK) - 1]} ${c.get(Calendar.DAY_OF_MONTH)} ${MONTHS_FR[c.get(Calendar.MONTH)]} " +
        "${c.get(Calendar.YEAR)} à %02d:%02d".format(c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE))
}

fun buildForwardBlock(message: Message): String {
    val lines = mutableListOf(
        "---------- Message transféré ----------",
        "De : ${formatPerson(EmailAddress(message.senderName, message.senderAddress))}",
        "Date : ${formatForwardDate(message.receivedAt)}",
        "Objet : ${message.subject.ifEmpty { "(Sans objet)" }}",
    )
    if (message.to.isNotEmpty()) lines.add("À : ${message.to.joinToString(", ") { formatPerson(it) }}")
    if (message.cc.isNotEmpty()) lines.add("Cc : ${message.cc.joinToString(", ") { formatPerson(it) }}")
    return lines.joinToString("\n") + "\n\n" + message.bodyText.trim()
}

fun composeForwardBody(typed: String, message: Message): String {
    val own = typed.trim()
    return if (own.isNotEmpty()) "$own\n\n${buildForwardBlock(message)}" else buildForwardBlock(message)
}
