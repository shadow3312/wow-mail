package work.flamme.wouahmail.core

/** Mailboxes of the side drawer: inbox categories plus the usual folders. */
enum class MailboxId(val key: String) {
    ALL("all"), PRIMARY("primary"), PROMOTIONS("promotions"), SOCIAL("social"), UPDATES("updates"),
    FORUMS("forums"), STARRED("starred"), SENT("sent"), SPAM("spam"), ARCHIVED("archived");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: ALL
    }
}

data class MailboxQuery(
    val category: MailCategory? = null,
    val folderRole: FolderRole? = null,
    val starredOnly: Boolean = false,
    val filter: ConversationFilter? = null,
    val archivedOnly: Boolean = false,
    val includeArchived: Boolean = false,
)

enum class DrawerSection { INBOX, FOLDERS }

data class MailboxDefinition(val id: MailboxId, val label: String, val section: DrawerSection, val query: MailboxQuery)

val MAILBOXES = listOf(
    MailboxDefinition(MailboxId.ALL, "Toutes les boîtes", DrawerSection.INBOX, MailboxQuery()),
    MailboxDefinition(MailboxId.PRIMARY, "Principale", DrawerSection.INBOX, MailboxQuery(category = MailCategory.PRIMARY)),
    MailboxDefinition(MailboxId.PROMOTIONS, "Promotions", DrawerSection.INBOX, MailboxQuery(category = MailCategory.PROMOTIONS)),
    MailboxDefinition(MailboxId.SOCIAL, "Réseaux sociaux", DrawerSection.INBOX, MailboxQuery(category = MailCategory.SOCIAL)),
    MailboxDefinition(MailboxId.UPDATES, "Notifications", DrawerSection.INBOX, MailboxQuery(category = MailCategory.UPDATES)),
    MailboxDefinition(MailboxId.FORUMS, "Forums", DrawerSection.INBOX, MailboxQuery(category = MailCategory.FORUMS)),
    MailboxDefinition(MailboxId.STARRED, "Favoris", DrawerSection.FOLDERS, MailboxQuery(starredOnly = true, includeArchived = true)),
    MailboxDefinition(MailboxId.SENT, "Envoyés", DrawerSection.FOLDERS, MailboxQuery(folderRole = FolderRole.SENT, includeArchived = true)),
    MailboxDefinition(MailboxId.SPAM, "Spam", DrawerSection.FOLDERS, MailboxQuery(filter = ConversationFilter.SPAM, includeArchived = true)),
    MailboxDefinition(MailboxId.ARCHIVED, "Archivés", DrawerSection.FOLDERS, MailboxQuery(archivedOnly = true)),
)

fun mailbox(id: MailboxId): MailboxDefinition = MAILBOXES.first { it.id == id }

data class MailboxCount(val total: Int, val unread: Int)

fun badgeCount(id: MailboxId, count: MailboxCount?): Int = when {
    count == null -> 0
    id == MailboxId.SENT || id == MailboxId.ARCHIVED -> 0
    id == MailboxId.SPAM || id == MailboxId.STARRED -> count.total
    else -> count.unread
}
