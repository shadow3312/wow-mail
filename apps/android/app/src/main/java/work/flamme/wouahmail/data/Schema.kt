package work.flamme.wouahmail.data

/** Local schema (same tables as the React Native app, FTS4 for search). */
object Schema {
    const val VERSION = 1

    fun statements(): List<String> = listOf(
        """CREATE TABLE IF NOT EXISTS accounts (
            id TEXT PRIMARY KEY NOT NULL,
            provider TEXT NOT NULL,
            email_address TEXT NOT NULL,
            display_name TEXT NOT NULL DEFAULT '',
            sync_enabled INTEGER NOT NULL DEFAULT 1,
            last_sync_at INTEGER,
            sync_status TEXT NOT NULL DEFAULT 'IDLE',
            created_at INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS folders (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT NOT NULL,
            remote_folder_id TEXT NOT NULL,
            name TEXT NOT NULL,
            role TEXT NOT NULL DEFAULT 'custom',
            last_uid_validity INTEGER,
            last_synced_uid INTEGER,
            UNIQUE (account_id, remote_folder_id))""",
        """CREATE TABLE IF NOT EXISTS threads (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT NOT NULL,
            normalized_subject TEXT NOT NULL DEFAULT '',
            last_message_at INTEGER NOT NULL DEFAULT 0,
            unread_count INTEGER NOT NULL DEFAULT 0,
            is_pinned INTEGER NOT NULL DEFAULT 0,
            is_archived INTEGER NOT NULL DEFAULT 0)""",
        """CREATE TABLE IF NOT EXISTS messages (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT NOT NULL,
            folder_id TEXT NOT NULL,
            remote_uid INTEGER,
            message_id_header TEXT,
            in_reply_to TEXT,
            references_header TEXT,
            thread_id TEXT NOT NULL,
            sender_name TEXT NOT NULL DEFAULT '',
            sender_address TEXT NOT NULL DEFAULT '',
            to_json TEXT NOT NULL DEFAULT '[]',
            cc_json TEXT NOT NULL DEFAULT '[]',
            subject TEXT NOT NULL DEFAULT '',
            body_text TEXT NOT NULL DEFAULT '',
            body_html_sanitized TEXT,
            received_at INTEGER NOT NULL DEFAULT 0,
            is_read INTEGER NOT NULL DEFAULT 0,
            is_starred INTEGER NOT NULL DEFAULT 0,
            has_attachments INTEGER NOT NULL DEFAULT 0,
            sync_state TEXT NOT NULL DEFAULT 'SYNCED',
            category TEXT,
            list_unsubscribe TEXT,
            list_unsubscribe_post TEXT)""",
        """CREATE TABLE IF NOT EXISTS attachments (
            id TEXT PRIMARY KEY NOT NULL,
            message_id TEXT NOT NULL,
            filename TEXT NOT NULL DEFAULT '',
            mime_type TEXT NOT NULL DEFAULT 'application/octet-stream',
            size_bytes INTEGER NOT NULL DEFAULT 0,
            remote_part_id TEXT,
            local_path TEXT,
            download_state TEXT NOT NULL DEFAULT 'REMOTE')""",
        """CREATE TABLE IF NOT EXISTS notification_rules (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT,
            match_type TEXT NOT NULL,
            match_value TEXT NOT NULL DEFAULT '',
            action TEXT NOT NULL DEFAULT 'notify',
            sound_id TEXT,
            vibration_mode TEXT NOT NULL DEFAULT 'default',
            enabled INTEGER NOT NULL DEFAULT 1,
            created_at INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS notification_events (
            id TEXT PRIMARY KEY NOT NULL,
            message_id TEXT NOT NULL,
            rule_id TEXT,
            notified_at INTEGER NOT NULL,
            result TEXT NOT NULL,
            reason TEXT NOT NULL DEFAULT '')""",
        """CREATE TABLE IF NOT EXISTS drafts (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT NOT NULL,
            to_json TEXT NOT NULL DEFAULT '[]',
            cc_json TEXT NOT NULL DEFAULT '[]',
            bcc_json TEXT NOT NULL DEFAULT '[]',
            subject TEXT NOT NULL DEFAULT '',
            body TEXT NOT NULL DEFAULT '',
            in_reply_to_message_id TEXT,
            updated_at INTEGER NOT NULL)""",
        """CREATE TABLE IF NOT EXISTS pending_operations (
            id TEXT PRIMARY KEY NOT NULL,
            account_id TEXT NOT NULL,
            message_id TEXT,
            operation_type TEXT NOT NULL,
            payload TEXT NOT NULL DEFAULT '',
            created_at INTEGER NOT NULL,
            retry_count INTEGER NOT NULL DEFAULT 0,
            status TEXT NOT NULL DEFAULT 'pending',
            last_error TEXT)""",
        """CREATE TABLE IF NOT EXISTS app_settings (key TEXT PRIMARY KEY NOT NULL, value TEXT NOT NULL)""",
        "CREATE INDEX IF NOT EXISTS idx_messages_account ON messages (account_id)",
        "CREATE INDEX IF NOT EXISTS idx_messages_folder ON messages (folder_id)",
        "CREATE INDEX IF NOT EXISTS idx_messages_thread ON messages (thread_id, received_at)",
        "CREATE INDEX IF NOT EXISTS idx_messages_received ON messages (received_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_messages_sender ON messages (sender_address)",
        "CREATE INDEX IF NOT EXISTS idx_messages_msgid ON messages (account_id, message_id_header)",
        "CREATE UNIQUE INDEX IF NOT EXISTS idx_messages_remote ON messages (account_id, folder_id, remote_uid) WHERE remote_uid IS NOT NULL",
        "CREATE INDEX IF NOT EXISTS idx_threads_recent ON threads (account_id, last_message_at DESC)",
        "CREATE INDEX IF NOT EXISTS idx_attachments_message ON attachments (message_id)",
        "CREATE INDEX IF NOT EXISTS idx_events_message ON notification_events (message_id)",
        // Full-text search: FTS4 is in every Android SQLite (FTS5 is not).
        """CREATE VIRTUAL TABLE IF NOT EXISTS messages_fts USING fts4(
            content="messages", subject, body_text, sender_name, sender_address,
            tokenize=unicode61 "remove_diacritics=1")""",
        """CREATE TRIGGER IF NOT EXISTS messages_fts_bu BEFORE UPDATE ON messages BEGIN
            DELETE FROM messages_fts WHERE docid = old.rowid; END""",
        """CREATE TRIGGER IF NOT EXISTS messages_fts_bd BEFORE DELETE ON messages BEGIN
            DELETE FROM messages_fts WHERE docid = old.rowid; END""",
        """CREATE TRIGGER IF NOT EXISTS messages_fts_au AFTER UPDATE ON messages BEGIN
            INSERT INTO messages_fts (docid, subject, body_text, sender_name, sender_address)
            VALUES (new.rowid, new.subject, new.body_text, new.sender_name, new.sender_address); END""",
        """CREATE TRIGGER IF NOT EXISTS messages_fts_ai AFTER INSERT ON messages BEGIN
            INSERT INTO messages_fts (docid, subject, body_text, sender_name, sender_address)
            VALUES (new.rowid, new.subject, new.body_text, new.sender_name, new.sender_address); END""",
    )

    fun migrations(from: Int, to: Int): List<String> = emptyList()
}
