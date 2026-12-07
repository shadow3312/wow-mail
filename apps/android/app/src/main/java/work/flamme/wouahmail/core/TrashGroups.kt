package work.flamme.wouahmail.core

/** Trash messages grouped back into conversations (same threading rules as the inbox). */
data class TrashGroup<T>(val key: String, val accountId: String, val items: List<T>, val latest: T)

fun <T> groupTrashed(
    items: List<T>,
    accountId: (T) -> String,
    input: (T) -> ThreadingInput,
    messageIdHeader: (T) -> String?,
    receivedAt: (T) -> Long,
): List<TrashGroup<T>> {
    val groups = LinkedHashMap<String, MutableList<T>>()
    val knownByAccount = HashMap<String, HashMap<String, String>>()
    for (item in items.sortedBy(receivedAt)) {
        val known = knownByAccount.getOrPut(accountId(item)) { HashMap() }
        val threadKey = computeThreadKey(input(item), known)
        parseMessageIds(messageIdHeader(item)).forEach { known[it] = threadKey }
        groups.getOrPut("${accountId(item)}::$threadKey") { ArrayList() }.add(item)
    }
    return groups.map { (key, list) -> TrashGroup(key, accountId(list.first()), list, list.last()) }
        .sortedByDescending { receivedAt(it.latest) }
}
