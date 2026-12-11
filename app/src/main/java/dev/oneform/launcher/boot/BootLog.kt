package dev.oneform.launcher.boot

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.UserManager
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Append-only diagnostics log in device-protected storage, readable before the first unlock (PLAN 5.3 M5). Each line:
 * time, event, whether the user is unlocked, whether OneForm holds the HOME role, and the HOME activity the system
 * resolves (queried with both direct-boot flags). Capped at [MAX_LINES].
 */
class BootLog(context: Context) {
    private val app = context.applicationContext
    // Resolved on the writer thread: getFilesDir touches the disk.
    private val file by lazy { File(app.createDeviceProtectedStorageContext().filesDir, "boot.log") }
    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "of-bootlog").apply { isDaemon = true } }
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS", Locale.US)

    /** Records [event] on a background thread; [then] runs on that thread after the write. */
    fun event(event: String, then: (() -> Unit)? = null) {
        val time = System.currentTimeMillis()
        writer.execute {
            runCatching { append(line(time, event)) }
            then?.invoke()
        }
    }

    fun read(): List<String> = runCatching { file.readLines() }.getOrDefault(emptyList())

    private fun line(time: Long, event: String): String {
        val unlocked = app.getSystemService(UserManager::class.java).isUserUnlocked
        val roleHeld = runCatching {
            app.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME)
        }.getOrDefault(false)
        val home = runCatching {
            app.packageManager.resolveActivity(
                Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                PackageManager.MATCH_DIRECT_BOOT_AWARE or PackageManager.MATCH_DIRECT_BOOT_UNAWARE,
            )?.activityInfo?.let { "${it.packageName}/${it.name}" }
        }.getOrNull()
        return "${timeFormat.format(Date(time))} $event unlocked=$unlocked roleHeld=$roleHeld home=$home"
    }

    private fun append(line: String) {
        file.parentFile?.mkdirs()
        file.appendText(line + "\n")
        if (file.length() > TRIM_BYTES) {
            val lines = file.readLines()
            if (lines.size > MAX_LINES) file.writeText(lines.takeLast(MAX_LINES).joinToString("\n", postfix = "\n"))
        }
    }

    companion object {
        const val MAX_LINES = 200
        private const val TRIM_BYTES = 200L * 130
    }
}
