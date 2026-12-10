package com.uoko.core.data.db

object DatabaseContract {

    const val DB_NAME = "lingmou_index.db"
    const val DB_VERSION = 1

    object Media {
        const val TABLE = "media_index"
        const val MEDIA_ID = "media_id"
        const val MEDIA_TYPE = "media_type"
        const val URI = "uri"
        const val DISPLAY_NAME = "display_name"
        const val MIME_TYPE = "mime_type"
        const val SIZE_BYTES = "size_bytes"
        const val WIDTH = "width"
        const val HEIGHT = "height"
        const val DURATION_MS = "duration_ms"
        const val TAKEN_AT = "taken_at"
        const val BUCKET_ID = "bucket_id"
        const val BUCKET_NAME = "bucket_name"
        const val RELATIVE_PATH = "relative_path"
        const val TAGS = "tags"
        const val QUALITY = "quality"
        const val IS_SENSITIVE = "is_sensitive"
        const val OCR_TEXT = "ocr_text"
        const val CONTENT_HASH = "content_hash"
        const val HASH_SKIPPED = "hash_skipped"
        const val INDEXED_AT = "indexed_at"

        val CREATE = """
            CREATE TABLE $TABLE (
                $MEDIA_ID INTEGER PRIMARY KEY,
                $MEDIA_TYPE TEXT NOT NULL,
                $URI TEXT NOT NULL,
                $DISPLAY_NAME TEXT,
                $MIME_TYPE TEXT,
                $SIZE_BYTES INTEGER NOT NULL DEFAULT 0,
                $WIDTH INTEGER NOT NULL DEFAULT 0,
                $HEIGHT INTEGER NOT NULL DEFAULT 0,
                $DURATION_MS INTEGER NOT NULL DEFAULT 0,
                $TAKEN_AT INTEGER NOT NULL DEFAULT 0,
                $BUCKET_ID TEXT,
                $BUCKET_NAME TEXT,
                $RELATIVE_PATH TEXT,
                $TAGS TEXT,
                $QUALITY TEXT,
                $IS_SENSITIVE INTEGER NOT NULL DEFAULT 0,
                $OCR_TEXT TEXT,
                $CONTENT_HASH TEXT,
                $HASH_SKIPPED INTEGER NOT NULL DEFAULT 0,
                $INDEXED_AT INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()

        val INDEXES = listOf(
            "CREATE INDEX idx_media_taken ON $TABLE($TAKEN_AT DESC)",
            "CREATE INDEX idx_media_type ON $TABLE($MEDIA_TYPE)",
            "CREATE INDEX idx_media_bucket ON $TABLE($BUCKET_ID)",
            "CREATE INDEX idx_media_size ON $TABLE($SIZE_BYTES)",
            "CREATE INDEX idx_media_hash ON $TABLE($CONTENT_HASH)"
        )
    }

    object Duplicate {
        const val TABLE = "duplicate_group"
        const val GROUP_ID = "group_id"
        const val KIND = "kind"
        const val KEEP_MEDIA_ID = "keep_media_id"
        const val MEMBER_IDS = "member_ids"
        const val TOTAL_BYTES = "total_bytes"
        const val RECLAIMABLE_BYTES = "reclaimable_bytes"
        const val EXPLAIN = "explain"
        const val DISMISSED = "dismissed"
        const val CREATED_AT = "created_at"

        val CREATE = """
            CREATE TABLE $TABLE (
                $GROUP_ID TEXT PRIMARY KEY,
                $KIND TEXT NOT NULL,
                $KEEP_MEDIA_ID INTEGER NOT NULL DEFAULT 0,
                $MEMBER_IDS TEXT NOT NULL,
                $TOTAL_BYTES INTEGER NOT NULL DEFAULT 0,
                $RECLAIMABLE_BYTES INTEGER NOT NULL DEFAULT 0,
                $EXPLAIN TEXT,
                $DISMISSED INTEGER NOT NULL DEFAULT 0,
                $CREATED_AT INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }

    object App {
        const val TABLE = "app_snapshot"
        const val PACKAGE_NAME = "package_name"
        const val APP_NAME = "app_name"
        const val VERSION_NAME = "version_name"
        const val VERSION_CODE = "version_code"
        const val IS_SYSTEM = "is_system"
        const val IS_LAUNCHABLE = "is_launchable"
        const val FIRST_INSTALL_TIME = "first_install_time"
        const val LAST_UPDATE_TIME = "last_update_time"
        const val APK_SIZE = "apk_size"
        const val CATEGORY = "category"
        const val LAST_USED_AT = "last_used_at"
        const val USAGE_MINUTES_7D = "usage_minutes_7d"
        const val OPEN_COUNT_7D = "open_count_7d"
        const val CACHE_BYTES = "cache_bytes"
        const val DATA_BYTES = "data_bytes"
        const val PERMISSIONS = "permissions"
        const val SENSITIVE_PERMISSIONS = "sensitive_permissions"
        const val INSTALLER = "installer"
        const val RISK_LEVEL = "risk_level"
        const val LIFECYCLE_HINTS = "lifecycle_hints"
        const val SNAPSHOT_AT = "snapshot_at"

        val CREATE = """
            CREATE TABLE $TABLE (
                $PACKAGE_NAME TEXT PRIMARY KEY,
                $APP_NAME TEXT NOT NULL,
                $VERSION_NAME TEXT,
                $VERSION_CODE INTEGER NOT NULL DEFAULT 0,
                $IS_SYSTEM INTEGER NOT NULL DEFAULT 0,
                $IS_LAUNCHABLE INTEGER NOT NULL DEFAULT 0,
                $FIRST_INSTALL_TIME INTEGER NOT NULL DEFAULT 0,
                $LAST_UPDATE_TIME INTEGER NOT NULL DEFAULT 0,
                $APK_SIZE INTEGER NOT NULL DEFAULT 0,
                $CATEGORY TEXT NOT NULL,
                $LAST_USED_AT INTEGER,
                $USAGE_MINUTES_7D INTEGER,
                $OPEN_COUNT_7D INTEGER,
                $CACHE_BYTES INTEGER,
                $DATA_BYTES INTEGER,
                $PERMISSIONS TEXT,
                $SENSITIVE_PERMISSIONS TEXT,
                $INSTALLER TEXT,
                $RISK_LEVEL TEXT NOT NULL,
                $LIFECYCLE_HINTS TEXT,
                $SNAPSHOT_AT INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }

    object Operation {
        const val TABLE = "operation_log"
        const val ID = "id"
        const val OP_TYPE = "op_type"
        const val SUMMARY = "summary"
        const val DETAIL = "detail"
        const val AFFECTED_COUNT = "affected_count"
        const val FREED_BYTES = "freed_bytes"
        const val CREATED_AT = "created_at"
        const val UNDOABLE = "undoable"
        const val UNDONE = "undone"
        const val BATCH_ID = "batch_id"

        val CREATE = """
            CREATE TABLE $TABLE (
                $ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $OP_TYPE TEXT NOT NULL,
                $SUMMARY TEXT NOT NULL,
                $DETAIL TEXT,
                $AFFECTED_COUNT INTEGER NOT NULL DEFAULT 0,
                $FREED_BYTES INTEGER NOT NULL DEFAULT 0,
                $CREATED_AT INTEGER NOT NULL DEFAULT 0,
                $UNDOABLE INTEGER NOT NULL DEFAULT 0,
                $UNDONE INTEGER NOT NULL DEFAULT 0,
                $BATCH_ID TEXT
            )
        """.trimIndent()
    }

    object Trash {
        const val TABLE = "trash_item"
        const val ID = "id"
        const val DISPLAY_NAME = "display_name"
        const val TYPE_LABEL = "type_label"
        const val SIZE_BYTES = "size_bytes"
        const val TRASH_PATH = "trash_path"
        const val ORIGINAL_URI = "original_uri"
        const val ORIGINAL_MEDIA_ID = "original_media_id"
        const val RELATIVE_PATH = "relative_path"
        const val BUCKET_NAME = "bucket_name"
        const val MIME_TYPE = "mime_type"
        const val DELETED_AT = "deleted_at"
        const val EXPIRE_AT = "expire_at"
        const val BATCH_ID = "batch_id"
        const val RESTORED = "restored"

        val CREATE = """
            CREATE TABLE $TABLE (
                $ID INTEGER PRIMARY KEY AUTOINCREMENT,
                $DISPLAY_NAME TEXT NOT NULL,
                $TYPE_LABEL TEXT,
                $SIZE_BYTES INTEGER NOT NULL DEFAULT 0,
                $TRASH_PATH TEXT NOT NULL,
                $ORIGINAL_URI TEXT,
                $ORIGINAL_MEDIA_ID INTEGER NOT NULL DEFAULT 0,
                $RELATIVE_PATH TEXT,
                $BUCKET_NAME TEXT,
                $MIME_TYPE TEXT,
                $DELETED_AT INTEGER NOT NULL DEFAULT 0,
                $EXPIRE_AT INTEGER NOT NULL DEFAULT 0,
                $BATCH_ID TEXT,
                $RESTORED INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }

    object SearchHistory {
        const val TABLE = "search_history"
        const val KEYWORD = "keyword"
        const val SEARCHED_AT = "searched_at"

        val CREATE = """
            CREATE TABLE $TABLE (
                $KEYWORD TEXT PRIMARY KEY,
                $SEARCHED_AT INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent()
    }

    object ScanState {
        const val TABLE = "scan_state"
        const val KEY = "state_key"
        const val VALUE = "state_value"

        val CREATE = """
            CREATE TABLE $TABLE (
                $KEY TEXT PRIMARY KEY,
                $VALUE TEXT
            )
        """.trimIndent()
    }

    val ALL_TABLES = listOf(
        Media.CREATE,
        Duplicate.CREATE,
        App.CREATE,
        Operation.CREATE,
        Trash.CREATE,
        SearchHistory.CREATE,
        ScanState.CREATE
    )

    val ALL_INDEXES = Media.INDEXES
}
