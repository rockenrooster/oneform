package dev.oneform.launcher.backup

import android.app.backup.BackupAgent
import android.app.backup.BackupDataInput
import android.app.backup.BackupDataOutput
import android.content.Context
import android.os.ParcelFileDescriptor
import dev.oneform.launcher.data.Prefs

/**
 * Android Auto Backup (R13): files are backed up and restored by the platform under `data_extraction_rules.xml`
 * (`fullBackupOnly`). This agent only marks a finished restore, so the next load keeps the restored widget ids for
 * the APPWIDGET_HOST_RESTORED mapping instead of freeing them, and treats missing apps as "being installed".
 * Runs in the restricted restore process: no AppGraph, preferences only.
 */
class OneFormBackupAgent : BackupAgent() {
    override fun onBackup(oldState: ParcelFileDescriptor?, data: BackupDataOutput?, newState: ParcelFileDescriptor?) = Unit
    override fun onRestore(data: BackupDataInput?, appVersionCode: Int, newState: ParcelFileDescriptor?) = Unit

    override fun onRestoreFinished() {
        getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE).edit().putBoolean(Prefs.KEY_RESTORE_PENDING, true).commit()
    }
}
