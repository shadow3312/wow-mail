package work.flamme.wouahmail.core

/** One row per person: every conversation (subject) with the same correspondent. */
data class ContactGroup(
    val key: String,
    val lead: ThreadSummary,
    val threads: List<ThreadSummary>,
    val unreadCount: Int,
    val isPinned: Boolean,
    val isStarred: Boolean,
    val hasAttachments: Boolean,
)

fun contactKey(thread: ThreadSummary): String = thread.contact.address.ifEmpty { thread.id }.lowercase()

fun groupThreadsByContact(threads: List<ThreadSummary>): List<ContactGroup> {
    val byKey = LinkedHashMap<String, MutableList<ThreadSummary>>()
    for (t in threads) byKey.getOrPut(contactKey(t)) { ArrayList() }.add(t)
    return byKey.map { (key, list) ->
        val sorted = list.sortedByDescending { it.lastMessage.receivedAt }
        ContactGroup(
            key = key,
            lead = sorted.first(),
            threads = sorted,
            unreadCount = sorted.sumOf { it.unreadCount },
            isPinned = sorted.any { it.isPinned },
            isStarred = sorted.any { it.isStarred },
            hasAttachments = sorted.any { it.hasAttachments },
        )
    }.sortedWith(compareByDescending<ContactGroup> { it.isPinned }.thenByDescending { it.lead.lastMessage.receivedAt })
}

/** The conversation to open first: the latest with unread mail, else the latest. */
fun firstToOpen(group: ContactGroup): ThreadSummary = group.threads.firstOrNull { it.unreadCount > 0 } ?: group.lead
