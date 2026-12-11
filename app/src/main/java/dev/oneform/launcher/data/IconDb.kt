package dev.oneform.launcher.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * `icons.db` (PLAN 6.2): a disposable cache of rendered icons and labels, so the first frame needs neither
 * `LauncherApps` nor icon rendering. [Entry.version] is the package's update time plus the icon settings, so the cache
 * invalidates itself. Bitmaps are stored as lossless WebP. Model and icon threads only.
 */
class IconDb(context: Context, name: String = NAME) : SQLiteOpenHelper(context, name, null, VERSION) {
    data class Key(val component: String, val user: Long)
    class Entry(val label: String, val version: String, val bitmap: ByteArray)

    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE icons(
                component TEXT NOT NULL, user INTEGER NOT NULL, version TEXT NOT NULL, label TEXT,
                bitmap BLOB, mono BLOB, color INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(component, user))""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // A cache: start over.
        db.execSQL("DROP TABLE IF EXISTS icons")
        onCreate(db)
    }

    fun get(keys: Collection<Key>): Map<Key, Entry> {
        if (keys.isEmpty()) return emptyMap()
        val out = HashMap<Key, Entry>(keys.size)
        val db = readableDatabase
        for (k in keys) {
            db.query(
                "icons", arrayOf("label", "version", "bitmap"), "component = ? AND user = ?",
                arrayOf(k.component, k.user.toString()), null, null, null,
            ).use { c ->
                if (c.moveToFirst() && !c.isNull(2)) out[k] = Entry(c.getString(0) ?: "", c.getString(1), c.getBlob(2))
            }
        }
        return out
    }

    /** Every row's version, in one query. */
    fun versions(): Map<Key, String> =
        readableDatabase.query("icons", arrayOf("component", "user", "version"), null, null, null, null, null).use { c ->
            val out = HashMap<Key, String>(c.count)
            while (c.moveToNext()) out[Key(c.getString(0), c.getLong(1))] = c.getString(2)
            out
        }

    fun put(key: Key, version: String, label: String, bitmap: Bitmap) {
        val v = ContentValues(5).apply {
            put("component", key.component)
            put("user", key.user)
            put("version", version)
            put("label", label)
            put("bitmap", encode(bitmap))
        }
        writableDatabase.insertWithOnConflict("icons", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Drops every row whose key is not in [keep]. */
    fun deleteMissing(keep: Set<Key>) {
        val db = writableDatabase
        val stale = ArrayList<Key>()
        db.query("icons", arrayOf("component", "user"), null, null, null, null, null).use { c ->
            while (c.moveToNext()) {
                val k = Key(c.getString(0), c.getLong(1))
                if (k !in keep) stale += k
            }
        }
        if (stale.isEmpty()) return
        db.beginTransaction()
        try {
            for (k in stale) db.delete("icons", "component = ? AND user = ?", arrayOf(k.component, k.user.toString()))
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    companion object {
        const val NAME = "icons.db"
        const val VERSION = 1

        fun encode(bitmap: Bitmap): ByteArray {
            val out = ByteArrayOutputStream(bitmap.width * bitmap.height / 2)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSLESS, 100, out)
            } else {
                // API 29: quality 100 gives lossless WebP.
                @Suppress("DEPRECATION")
                bitmap.compress(Bitmap.CompressFormat.WEBP, 100, out)
            }
            return out.toByteArray()
        }

        fun decode(bytes: ByteArray): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
    }
}
