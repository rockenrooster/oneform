package dev.oneform.launcher.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * `oneform.db` (PLAN 6.2): the layout, per-app overrides and usage. Coordinates are half-cell units. Credential-
 * encrypted storage: opened only after the unlock. Used from the model thread only.
 */
class LauncherDb(context: Context, name: String = NAME) : SQLiteOpenHelper(context, name, null, VERSION) {
    init {
        setWriteAheadLoggingEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE items(
                id INTEGER PRIMARY KEY,
                type INTEGER NOT NULL,
                container INTEGER NOT NULL,
                page INTEGER NOT NULL DEFAULT 0,
                x INTEGER, y INTEGER, w INTEGER, h INTEGER,
                rank INTEGER NOT NULL DEFAULT 0,
                user INTEGER NOT NULL DEFAULT 0,
                component TEXT,
                package TEXT,
                shortcut_id TEXT,
                title TEXT,
                icon BLOB,
                widget_id INTEGER NOT NULL DEFAULT -1,
                restore INTEGER NOT NULL DEFAULT 0,
                options TEXT)""",
        )
        db.execSQL("CREATE INDEX items_container ON items(container, page)")
        db.execSQL(
            """CREATE TABLE overrides(
                component TEXT NOT NULL, user INTEGER NOT NULL, label TEXT, icon TEXT,
                hidden INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(component, user))""",
        )
        db.execSQL(
            """CREATE TABLE usage(
                component TEXT NOT NULL, user INTEGER NOT NULL, launches INTEGER NOT NULL DEFAULT 0,
                last_used INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(component, user))""",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Schema migrations go here, one step per version (none yet).
    }

    companion object {
        const val NAME = "oneform.db"
        const val VERSION = 1
    }
}
