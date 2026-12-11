package dev.oneform.launcher.data

import android.content.ContentValues
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase

/** One row of `items` (PLAN 6.2). */
data class ItemRow(
    val id: Long = 0,
    val type: Int,
    val container: Int,
    val page: Int = 0,
    val x: Int = 0,
    val y: Int = 0,
    val w: Int = 2,
    val h: Int = 2,
    val rank: Int = 0,
    val user: Long = 0,
    val component: String? = null,
    val packageName: String? = null,
    val shortcutId: String? = null,
    val title: String? = null,
    val icon: ByteArray? = null,
    val widgetId: Int = -1,
    val restore: Int = 0,
    val options: String? = null,
) {
    companion object {
        const val TYPE_APP = 0
        const val TYPE_SHORTCUT = 1
        const val TYPE_FOLDER = 2
        const val TYPE_WIDGET = 3
    }
}

/** Reads and writes `items`. Model thread only. */
class ItemDao(private val helper: LauncherDb) {
    private val db: SQLiteDatabase get() = helper.writableDatabase

    fun loadAll(): List<ItemRow> = db.query("items", null, null, null, null, null, "container, page, y, x, rank").use { c ->
        val out = ArrayList<ItemRow>(c.count)
        val i = Columns(c)
        while (c.moveToNext()) out += i.read(c)
        out
    }

    fun insert(row: ItemRow): Long = db.insertOrThrow("items", null, values(row, withId = row.id > 0))

    fun update(row: ItemRow) {
        db.update("items", values(row, withId = false), "id = ?", arrayOf(row.id.toString()))
    }

    fun updatePosition(id: Long, container: Int, page: Int, x: Int, y: Int, w: Int, h: Int, rank: Int) {
        val v = ContentValues(7).apply {
            put("container", container); put("page", page); put("x", x); put("y", y); put("w", w); put("h", h)
            put("rank", rank)
        }
        db.update("items", v, "id = ?", arrayOf(id.toString()))
    }

    fun updateTitle(id: Long, title: String) {
        db.update("items", ContentValues(1).apply { put("title", title) }, "id = ?", arrayOf(id.toString()))
    }

    fun delete(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        inTransaction { for (id in ids) db.delete("items", "id = ?", arrayOf(id.toString())) }
    }

    fun deleteAll() {
        db.delete("items", null, null)
    }

    fun <T> inTransaction(block: () -> T): T {
        val d = db
        d.beginTransaction()
        try {
            val r = block()
            d.setTransactionSuccessful()
            return r
        } finally {
            d.endTransaction()
        }
    }

    private fun values(r: ItemRow, withId: Boolean) = ContentValues(18).apply {
        if (withId) put("id", r.id)
        put("type", r.type); put("container", r.container); put("page", r.page)
        put("x", r.x); put("y", r.y); put("w", r.w); put("h", r.h); put("rank", r.rank); put("user", r.user)
        put("component", r.component); put("package", r.packageName); put("shortcut_id", r.shortcutId)
        put("title", r.title); put("icon", r.icon); put("widget_id", r.widgetId); put("restore", r.restore)
        put("options", r.options)
    }

    private class Columns(c: Cursor) {
        val id = c.getColumnIndexOrThrow("id"); val type = c.getColumnIndexOrThrow("type")
        val container = c.getColumnIndexOrThrow("container"); val page = c.getColumnIndexOrThrow("page")
        val x = c.getColumnIndexOrThrow("x"); val y = c.getColumnIndexOrThrow("y")
        val w = c.getColumnIndexOrThrow("w"); val h = c.getColumnIndexOrThrow("h")
        val rank = c.getColumnIndexOrThrow("rank"); val user = c.getColumnIndexOrThrow("user")
        val component = c.getColumnIndexOrThrow("component"); val pkg = c.getColumnIndexOrThrow("package")
        val shortcut = c.getColumnIndexOrThrow("shortcut_id"); val title = c.getColumnIndexOrThrow("title")
        val icon = c.getColumnIndexOrThrow("icon"); val widget = c.getColumnIndexOrThrow("widget_id")
        val restore = c.getColumnIndexOrThrow("restore"); val options = c.getColumnIndexOrThrow("options")

        fun read(c: Cursor) = ItemRow(
            id = c.getLong(id), type = c.getInt(type), container = c.getInt(container), page = c.getInt(page),
            x = c.getInt(x), y = c.getInt(y), w = c.getInt(w), h = c.getInt(h), rank = c.getInt(rank),
            user = c.getLong(user), component = c.getStringOrNull(component), packageName = c.getStringOrNull(pkg),
            shortcutId = c.getStringOrNull(shortcut), title = c.getStringOrNull(title),
            icon = if (c.isNull(icon)) null else c.getBlob(icon), widgetId = c.getInt(widget),
            restore = c.getInt(restore), options = c.getStringOrNull(options),
        )

        private fun Cursor.getStringOrNull(i: Int): String? = if (isNull(i)) null else getString(i)
    }
}
