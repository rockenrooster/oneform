package dev.oneform.launcher.data

/** `usage`: launches and last use per app, for search ranking and the frequent row (phase 06). Model thread. */
class UsageDao(private val helper: LauncherDb) {
    data class Usage(val launches: Int, val lastUsed: Long)

    fun recordLaunch(component: String, user: Long, now: Long) {
        val db = helper.writableDatabase
        db.execSQL(
            "INSERT INTO usage(component, user, launches, last_used) VALUES(?, ?, 1, ?) " +
                "ON CONFLICT(component, user) DO UPDATE SET launches = launches + 1, last_used = excluded.last_used",
            arrayOf<Any>(component, user, now),
        )
    }

    fun loadAll(): Map<Pair<String, Long>, Usage> =
        helper.readableDatabase.query("usage", null, null, null, null, null, null).use { c ->
            val out = HashMap<Pair<String, Long>, Usage>(c.count)
            while (c.moveToNext()) {
                out[c.getString(0) to c.getLong(1)] = Usage(c.getInt(2), c.getLong(3))
            }
            out
        }

    fun delete(component: String, user: Long) {
        helper.writableDatabase.delete("usage", "component = ? AND user = ?", arrayOf(component, user.toString()))
    }
}
