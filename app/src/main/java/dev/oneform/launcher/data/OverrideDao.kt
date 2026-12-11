package dev.oneform.launcher.data

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase

/** `overrides`: per-app label, icon and hidden flag (phase 09). Model thread. */
class OverrideDao(private val helper: LauncherDb) {
    data class Override(val label: String?, val icon: String?, val hidden: Boolean)

    fun loadAll(): Map<Pair<String, Long>, Override> =
        helper.readableDatabase.query("overrides", arrayOf("component", "user", "label", "icon", "hidden"), null, null, null, null, null).use { c ->
            val out = HashMap<Pair<String, Long>, Override>(c.count)
            while (c.moveToNext()) {
                out[c.getString(0) to c.getLong(1)] = Override(
                    if (c.isNull(2)) null else c.getString(2), if (c.isNull(3)) null else c.getString(3), c.getInt(4) != 0,
                )
            }
            out
        }

    fun put(component: String, user: Long, o: Override) {
        val v = ContentValues(5).apply {
            put("component", component); put("user", user); put("label", o.label); put("icon", o.icon)
            put("hidden", if (o.hidden) 1 else 0)
        }
        helper.writableDatabase.insertWithOnConflict("overrides", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun delete(component: String, user: Long) {
        helper.writableDatabase.delete("overrides", "component = ? AND user = ?", arrayOf(component, user.toString()))
    }
}
