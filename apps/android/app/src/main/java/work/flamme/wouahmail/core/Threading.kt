package work.flamme.wouahmail.core

/**
 * Conversation threading: In-Reply-To, then References; the normalised subject
 * is only a last resort when no header links a message to a conversation.
 */
data class ThreadingInput(
    val messageIdHeader: String?,
    val inReplyTo: String?,
    val referencesHeader: String?,
    val subject: String,
)

private val ANGLE = Regex("<([^>]+)>")

/** Extract message ids (without angle brackets) from a header value. */
fun parseMessageIds(header: String?): List<String> {
    if (header.isNullOrEmpty()) return emptyList()
    val ids = ANGLE.findAll(header).map { it.groupValues[1].trim() }.toMutableList()
    if (ids.isEmpty()) {
        header.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() && it.contains('@') }.forEach { ids.add(it) }
    }
    return ids.filter { it.isNotEmpty() }.distinct()
}

/** Normalise a message id to the `<id>` form used in headers. */
fun formatMessageId(id: String): String {
    val trimmed = id.trim()
    if (trimmed.startsWith("<") && trimmed.endsWith(">")) return trimmed
    return "<${trimmed.removePrefix("<").removeSuffix(">")}>"
}

fun computeThreadKey(input: ThreadingInput, known: Map<String, String> = emptyMap()): String {
    val parents = (parseMessageIds(input.inReplyTo) + parseMessageIds(input.referencesHeader)).distinct()
    for (parent in parents) {
        known[parent]?.let { return it }
    }
    val root = parseMessageIds(input.referencesHeader).firstOrNull()
        ?: parseMessageIds(input.inReplyTo).firstOrNull()
        ?: parseMessageIds(input.messageIdHeader).firstOrNull()
    if (root != null) return "msg:${deterministicId(root)}"
    val normalized = normalizeSubject(input.subject)
    return "sub:${deterministicId(normalized.ifEmpty { "(sans sujet)" })}"
}

fun scopedThreadId(accountId: String, threadKey: String) = "$accountId::$threadKey"

fun threadKeyOf(threadId: String): String {
    val i = threadId.lastIndexOf("::")
    return if (i == -1) threadId else threadId.substring(i + 2)
}
