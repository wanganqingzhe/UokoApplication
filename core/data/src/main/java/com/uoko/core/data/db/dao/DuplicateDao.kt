package com.uoko.core.data.db.dao

import android.content.ContentValues
import com.uoko.core.data.db.AppDatabase
import com.uoko.core.data.db.DatabaseContract.Duplicate
import com.uoko.core.data.db.bool
import com.uoko.core.data.db.long
import com.uoko.core.data.db.str
import com.uoko.core.data.model.DuplicateGroup
import com.uoko.core.data.model.DuplicateKind
import com.uoko.core.data.model.ExplainCode
import com.uoko.core.data.model.ExplainItem
import org.json.JSONArray
import org.json.JSONObject

data class DuplicateRow(
    val groupId: String,
    val kind: DuplicateKind,
    val keepMediaId: Long,
    val memberIds: List<Long>,
    val totalBytes: Long,
    val reclaimableBytes: Long,
    val explain: List<ExplainItem>,
    val dismissed: Boolean,
    val createdAt: Long
)

class DuplicateDao(private val database: AppDatabase) {

    fun replaceAll(groups: List<DuplicateGroup>) {
        val db = database.writableDatabase
        db.beginTransaction()
        try {
            val dismissed = dismissedIds()
            db.delete(Duplicate.TABLE, null, null)
            groups.forEach { group ->
                val values = ContentValues().apply {
                    put(Duplicate.GROUP_ID, group.groupId)
                    put(Duplicate.KIND, group.kind.name)
                    put(Duplicate.KEEP_MEDIA_ID, group.keepMediaId)
                    put(Duplicate.MEMBER_IDS, group.members.joinToString(",") { it.mediaId.toString() })
                    put(Duplicate.TOTAL_BYTES, group.totalBytes)
                    put(Duplicate.RECLAIMABLE_BYTES, group.reclaimableBytes)
                    put(Duplicate.EXPLAIN, encodeExplain(group.explain))
                    put(Duplicate.DISMISSED, if (group.groupId in dismissed) 1 else 0)
                    put(Duplicate.CREATED_AT, group.createdAt)
                }
                db.insertWithOnConflict(Duplicate.TABLE, null, values, android.database.sqlite.SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun allRows(): List<DuplicateRow> {
        val rows = mutableListOf<DuplicateRow>()
        database.readableDatabase.rawQuery(
            "SELECT * FROM ${Duplicate.TABLE} ORDER BY ${Duplicate.RECLAIMABLE_BYTES} DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val kind = DuplicateKind.entries.firstOrNull { it.name == c.str(Duplicate.KIND) }
                    ?: continue
                rows.add(
                    DuplicateRow(
                        groupId = c.str(Duplicate.GROUP_ID),
                        kind = kind,
                        keepMediaId = c.long(Duplicate.KEEP_MEDIA_ID),
                        memberIds = c.str(Duplicate.MEMBER_IDS)
                            .split(',')
                            .mapNotNull { it.trim().toLongOrNull() },
                        totalBytes = c.long(Duplicate.TOTAL_BYTES),
                        reclaimableBytes = c.long(Duplicate.RECLAIMABLE_BYTES),
                        explain = decodeExplain(c.str(Duplicate.EXPLAIN)),
                        dismissed = c.bool(Duplicate.DISMISSED),
                        createdAt = c.long(Duplicate.CREATED_AT)
                    )
                )
            }
        }
        return rows.filter { it.memberIds.size > 1 }
    }

    fun dismiss(groupId: String) {
        val values = ContentValues().apply { put(Duplicate.DISMISSED, 1) }
        database.writableDatabase.update(
            Duplicate.TABLE, values, "${Duplicate.GROUP_ID} = ?", arrayOf(groupId)
        )
    }

    fun restoreDismissed(groupId: String) {
        val values = ContentValues().apply { put(Duplicate.DISMISSED, 0) }
        database.writableDatabase.update(
            Duplicate.TABLE, values, "${Duplicate.GROUP_ID} = ?", arrayOf(groupId)
        )
    }

    fun remove(groupId: String) {
        database.writableDatabase.delete(Duplicate.TABLE, "${Duplicate.GROUP_ID} = ?", arrayOf(groupId))
    }

    fun clear() {
        database.writableDatabase.delete(Duplicate.TABLE, null, null)
    }

    fun totalReclaimableBytes(): Long =
        database.readableDatabase.rawQuery(
            "SELECT SUM(${Duplicate.RECLAIMABLE_BYTES}) FROM ${Duplicate.TABLE} WHERE ${Duplicate.DISMISSED} = 0",
            null
        ).use { if (it.moveToFirst() && !it.isNull(0)) it.getLong(0) else 0L }

    fun activeCount(): Int =
        database.readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM ${Duplicate.TABLE} WHERE ${Duplicate.DISMISSED} = 0",
            null
        ).use { if (it.moveToFirst()) it.getInt(0) else 0 }

    private fun dismissedIds(): Set<String> = buildSet {
        database.readableDatabase.rawQuery(
            "SELECT ${Duplicate.GROUP_ID} FROM ${Duplicate.TABLE} WHERE ${Duplicate.DISMISSED} = 1", null
        ).use { c -> while (c.moveToNext()) add(c.getString(0)) }
    }

    private fun encodeExplain(items: List<ExplainItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(JSONObject().apply {
                put("code", item.code.name)
                item.value?.let { put("value", it) }
            })
        }
        return array.toString()
    }

    private fun decodeExplain(raw: String): List<ExplainItem> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val code = runCatching { ExplainCode.valueOf(obj.optString("code")) }.getOrNull()
                    ?: return@mapNotNull null
                ExplainItem(code, obj.optString("value").takeIf { it.isNotBlank() })
            }
        }.getOrDefault(emptyList())
    }
}
