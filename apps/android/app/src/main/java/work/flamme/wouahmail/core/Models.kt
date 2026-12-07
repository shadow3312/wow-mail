package work.flamme.wouahmail.core

/**
 * Domain models shared by the data layer, the IMAP provider, the sync engine
 * and the screens (Kotlin port of `@wouah/core/models`).
 */

enum class SyncStatus { IDLE, SYNCING, ERROR, OFFLINE }
enum class SyncState { SYNCED, PENDING, FAILED }

data class Account(
    val id: String,
    val provider: String,
    val emailAddress: String,
    val displayName: String,
    val syncEnabled: Boolean = true,
    val lastSyncAt: Long? = null,
    val syncStatus: SyncStatus = SyncStatus.IDLE,
    val createdAt: Long,
)

enum class FolderRole(val key: String) {
    INBOX("inbox"), SENT("sent"), ARCHIVE("archive"), DRAFTS("drafts"),
    TRASH("trash"), SPAM("spam"), CUSTOM("custom");

    companion object {
        fun of(key: String?): FolderRole = entries.firstOrNull { it.key == key } ?: CUSTOM
    }
}

data class Folder(
    val id: String,
    val accountId: String,
    val remoteFolderId: String,
    val name: String,
    val role: FolderRole,
    val lastUidValidity: Long? = null,
    val lastSyncedUid: Long? = null,
)

data class EmailAddress(val name: String, val address: String)

enum class MailCategory(val key: String) {
    PRIMARY("primary"), SOCIAL("social"), PROMOTIONS("promotions"), UPDATES("updates"), FORUMS("forums");

    companion object {
        fun of(key: String?): MailCategory? = entries.firstOrNull { it.key == key }
    }
}

data class Message(
    val id: String,
    val accountId: String,
    val folderId: String,
    val remoteUid: Long?,
    val messageIdHeader: String?,
    val inReplyTo: String?,
    val referencesHeader: String?,
    val threadId: String,
    val senderName: String,
    val senderAddress: String,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val subject: String,
    val bodyText: String,
    val bodyHtmlSanitized: String?,
    val receivedAt: Long,
    val isRead: Boolean,
    val isStarred: Boolean,
    val hasAttachments: Boolean,
    val syncState: SyncState = SyncState.SYNCED,
    val category: MailCategory? = null,
    val listUnsubscribe: String? = null,
    val listUnsubscribePost: String? = null,
)

/** Conversation list buckets shown as bottom tabs. */
enum class ConversationTab(val key: String) {
    DISCUSSIONS("discussions"), ACTUS("actus"), GROUPES("groupes"), FAVORIS("favoris");
}

/** Extra filter chip applied on top of a tab. */
enum class ConversationFilter { ALL, UNREAD, ATTACHMENTS, SPAM }

data class Thread(
    val id: String,
    val accountId: String,
    val normalizedSubject: String,
    val lastMessageAt: Long,
    val unreadCount: Int,
    val isPinned: Boolean,
    val isArchived: Boolean,
)

data class LastMessage(
    val senderName: String,
    val senderAddress: String,
    val subject: String,
    val bodyText: String,
    val receivedAt: Long,
)

/** A thread plus what the conversation list needs to render a row. */
data class ThreadSummary(
    val thread: Thread,
    val lastMessage: LastMessage,
    val messageCount: Int,
    val hasAttachments: Boolean,
    val isStarred: Boolean,
    /** Who the conversation is with: latest other sender, else the user's recipient. */
    val contact: EmailAddress,
    val isSpam: Boolean = false,
) {
    val id get() = thread.id
    val accountId get() = thread.accountId
    val unreadCount get() = thread.unreadCount
    val lastMessageAt get() = thread.lastMessageAt
    val isPinned get() = thread.isPinned
    val isArchived get() = thread.isArchived
}

enum class RuleMatchType(val key: String) {
    SENDER("sender"), DOMAIN("domain"), SUBJECT("subject"), VIP("vip"), ALL("all");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: SENDER
    }
}

enum class RuleAction(val key: String) {
    NOTIFY("notify"), SILENT("silent");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: NOTIFY
    }
}

enum class VibrationMode(val key: String) {
    DEFAULT("default"), SHORT("short"), LONG("long"), NONE("none");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** How much of a message a notification reveals. */
enum class NotificationContentMode(val key: String) {
    FULL("full"), SENDER("sender"), HIDDEN("hidden");

    companion object {
        fun of(key: String?) = entries.firstOrNull { it.key == key } ?: FULL
    }
}

/** Daily silent window; startHour == endHour disables it; may wrap past midnight. */
data class QuietHours(val startHour: Int, val endHour: Int)

data class NotificationRule(
    val id: String,
    val accountId: String?,
    val matchType: RuleMatchType,
    val matchValue: String,
    val action: RuleAction,
    val soundId: String?,
    val vibrationMode: VibrationMode,
    val enabled: Boolean,
    val createdAt: Long,
)

data class Draft(
    val id: String,
    val accountId: String,
    val to: List<EmailAddress>,
    val cc: List<EmailAddress>,
    val bcc: List<EmailAddress>,
    val subject: String,
    val body: String,
    val updatedAt: Long,
    val inReplyToMessageId: String? = null,
)

enum class DownloadState { REMOTE, DOWNLOADING, DOWNLOADED, FAILED }

data class Attachment(
    val id: String,
    val messageId: String,
    val filename: String,
    val mimeType: String,
    val sizeBytes: Long,
    val remotePartId: String?,
    val localPath: String?,
    val downloadState: DownloadState,
)

enum class PendingType(val key: String) {
    SEND("send"), MARK_READ("markRead"), MARK_UNREAD("markUnread"), ARCHIVE("archive"),
    DELETE("delete"), STAR("star"), UNSTAR("unstar"), SPAM("spam"), NOT_SPAM("notSpam");

    companion object {
        fun of(key: String) = entries.first { it.key == key }
    }
}
