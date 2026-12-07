package work.flamme.wouahmail.core

import kotlin.math.abs

/** The server copy of a mail we just sent replaces the local copy. */
const val SENT_ECHO_WINDOW_MS = 30 * 60 * 1000L

data class EchoCandidate(
    val messageIdHeader: String?,
    val senderAddress: String,
    val subject: String,
    val bodyText: String,
    val receivedAt: Long,
)

private fun echoCore(text: String) = splitQuotedText(text).body.replace(Regex("""\s+"""), " ").trim().lowercase()

fun isSentEcho(placeholder: EchoCandidate, remote: EchoCandidate): Boolean {
    val localIds = parseMessageIds(placeholder.messageIdHeader)
    val remoteIds = parseMessageIds(remote.messageIdHeader)
    if (localIds.isNotEmpty() && localIds.any { it in remoteIds }) return true
    if (!placeholder.senderAddress.equals(remote.senderAddress, ignoreCase = true)) return false
    if (abs(placeholder.receivedAt - remote.receivedAt) > SENT_ECHO_WINDOW_MS) return false
    if (normalizeSubject(placeholder.subject) != normalizeSubject(remote.subject)) return false
    val typed = echoCore(placeholder.bodyText)
    val server = echoCore(remote.bodyText)
    if (typed.isEmpty()) return server.isEmpty()
    return server == typed || server.startsWith(typed)
}

fun findSentEcho(placeholders: List<EchoCandidate>, remote: EchoCandidate): Int {
    var best = -1
    var bestGap = Long.MAX_VALUE
    placeholders.forEachIndexed { i, p ->
        if (!isSentEcho(p, remote)) return@forEachIndexed
        val gap = abs(p.receivedAt - remote.receivedAt)
        if (gap < bestGap) { best = i; bestGap = gap }
    }
    return best
}
