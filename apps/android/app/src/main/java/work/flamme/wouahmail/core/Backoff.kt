package work.flamme.wouahmail.core

import kotlin.math.roundToLong

fun shouldDeduplicate(messageId: String, recent: List<Pair<String, Long>>, now: Long, windowMs: Long) =
    recent.any { it.first == messageId && now - it.second < windowMs }

/** Exponential retry delay with jitter, capped. */
fun computeBackoffDelay(attempt: Int, baseMs: Long = 1000, capMs: Long = 5 * 60 * 1000, jitterRatio: Double = 0.2, random: () -> Double = Math::random): Long {
    val exponential = baseMs * (1L shl attempt.coerceIn(0, 30))
    val capped = minOf(exponential, capMs).toDouble()
    val jittered = capped * (1 + (random() * 2 - 1) * jitterRatio)
    return jittered.coerceIn(0.0, capMs.toDouble()).roundToLong()
}

private val AUTH_SIGNALS = listOf("auth", "authentication failed", "invalid credentials", "invalid_grant", "401", "unauthorized")

fun isAuthenticationError(message: String) = AUTH_SIGNALS.any { message.lowercase().contains(it) }
