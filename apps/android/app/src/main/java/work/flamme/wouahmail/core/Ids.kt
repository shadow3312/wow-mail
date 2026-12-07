package work.flamme.wouahmail.core

import kotlin.random.Random

/** Stable, fast, non-cryptographic string hash (djb2 variant), base36. */
fun hashString(input: String): String {
    var hash = 5381
    for (ch in input) {
        hash = ((hash shl 5) + hash) xor ch.code
    }
    return hash.toUInt().toString(36)
}

/** Deterministic id from a set of parts (idempotent local keys). */
fun deterministicId(vararg parts: String): String = hashString(parts.joinToString("\u0000"))

/** Random id for locally created entities. */
fun createId(prefix: String = "id"): String {
    val random = (1..8).map { "0123456789abcdefghijklmnopqrstuvwxyz"[Random.nextInt(36)] }.joinToString("")
    return "${prefix}_${System.currentTimeMillis().toString(36)}$random"
}
