package dev.oneform.launcher.backup

import android.content.Context
import dev.oneform.launcher.core.backup.Backup
import dev.oneform.launcher.core.backup.BackupException
import dev.oneform.launcher.core.backup.BackupSchema
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * `.oneform` files (PLAN 08): ZIP reading and writing, and the automatic backups in `files/backups/` (newest five
 * kept). Any thread but main; the model writes automatic backups on its own thread.
 */
class BackupStore(context: Context) {
    private val app = context.applicationContext
    val dir: File get() = File(app.filesDir, "backups")

    data class AutoFile(val file: File, val time: Long, val reason: String)

    fun write(b: Backup, out: OutputStream) {
        ZipOutputStream(out.buffered()).use { zip ->
            for ((name, bytes) in BackupSchema.write(b)) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
    }

    fun read(input: InputStream): Backup = BackupSchema.read(unzip(input))

    fun read(file: File): Backup = file.inputStream().use { read(it) }

    /** Entries by name. Anything that isn't a ZIP gives no entries, which reads as "not a OneForm backup". */
    fun unzip(input: InputStream): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        var total = 0L
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = zip.nextEntry ?: break
                    if (e.isDirectory) continue
                    if (out.size >= MAX_ENTRIES) throw BackupException(BackupException.Kind.INVALID, detail = "too many entries")
                    val buf = ByteArrayOutputStream()
                    val chunk = ByteArray(16 * 1024)
                    while (true) {
                        val n = zip.read(chunk)
                        if (n < 0) break
                        total += n
                        if (total > MAX_BYTES) throw BackupException(BackupException.Kind.INVALID, detail = "too large")
                        buf.write(chunk, 0, n)
                    }
                    out[e.name] = buf.toByteArray()
                }
            }
        } catch (e: ZipException) {
            throw BackupException(BackupException.Kind.NOT_ONEFORM, detail = e.message ?: "")
        }
        return out
    }

    // ---- automatic backups -------------------------------------------------------------------------------------------

    fun writeAuto(b: Backup, reason: String, now: Long = System.currentTimeMillis()): File {
        dir.mkdirs()
        val name = "auto-${stamp.format(Date(now))}-$reason.oneform"
        val tmp = File(dir, "$name.tmp")
        tmp.outputStream().use { write(b, it) }
        val file = File(dir, name)
        tmp.renameTo(file)
        prune()
        // The daily backup is also copied to the owner's folder, off this thread (a cloud folder can be slow).
        if (reason == "daily" && folder != null) folderExecutor.execute { copyToFolder(file) }
        return file
    }

    // ---- the owner's folder (Settings > Backup and restore > Daily copy to a folder) ---------------------------------

    private val folderPrefs get() = app.getSharedPreferences("oneform-backup", Context.MODE_PRIVATE)

    /** The folder the daily backups are copied to (a Storage Access Framework tree), or null. */
    val folder: android.net.Uri? get() = folderPrefs.getString("folderUri", null)?.let(android.net.Uri::parse)
    val lastFolderCopy: Long get() = folderPrefs.getLong("folderLastCopy", 0L)
    val folderFailed: Boolean get() = folderPrefs.getBoolean("folderFailed", false)

    /** Keeps the grant across restarts and remembers the folder; the previous folder's grant is released. */
    fun setFolder(tree: android.net.Uri?) {
        val cr = app.contentResolver
        val flags = android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION or android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        folder?.takeIf { it != tree }?.let { old -> runCatching { cr.releasePersistableUriPermission(old, flags) } }
        if (tree != null) cr.takePersistableUriPermission(tree, flags)
        folderPrefs.edit().putString("folderUri", tree?.toString()).putBoolean("folderFailed", false).apply()
    }

    /** The folder's name for display ("Download", "OneForm backups"), or null when it can't be read. */
    fun folderName(): String? {
        val tree = folder ?: return null
        return runCatching {
            val doc = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, android.provider.DocumentsContract.getTreeDocumentId(tree))
            app.contentResolver.query(doc, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull()
    }

    /** Background thread: writes [b] to the folder now ("Copy now", and right after a folder is chosen). */
    fun copyToFolder(b: Backup): Boolean {
        val bytes = ByteArrayOutputStream().also { write(b, it) }.toByteArray()
        return copyBytesToFolder(bytes, System.currentTimeMillis())
    }

    private fun copyToFolder(file: File): Boolean = copyBytesToFolder(file.readBytes(), file.lastModified())

    /** Writes `OneForm-auto-<time>.oneform` into the folder and keeps the newest [KEEP] of those files there. */
    private fun copyBytesToFolder(bytes: ByteArray, time: Long): Boolean {
        val tree = folder ?: return false
        val cr = app.contentResolver
        val ok = runCatching {
            val treeId = android.provider.DocumentsContract.getTreeDocumentId(tree)
            val parent = android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
            val name = "OneForm-auto-${stamp.format(Date(time))}.oneform"
            val doc = android.provider.DocumentsContract.createDocument(cr, parent, "application/octet-stream", name) ?: error("create")
            cr.openOutputStream(doc, "w")?.use { it.write(bytes) } ?: error("open")
            // Prune: only files this copier made, oldest first.
            val children = android.provider.DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
            val ours = ArrayList<Pair<String, String>>()
            cr.query(children, arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID, android.provider.DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val n = c.getString(1) ?: continue
                    if (FOLDER_NAME.matches(n)) ours += c.getString(0) to n
                }
            }
            ours.sortedByDescending { it.second }.drop(KEEP).forEach { (id, _) ->
                runCatching { android.provider.DocumentsContract.deleteDocument(cr, android.provider.DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
            }
        }.isSuccess
        folderPrefs.edit().putBoolean("folderFailed", !ok).apply { if (ok) putLong("folderLastCopy", System.currentTimeMillis()) }.apply()
        return ok
    }

    fun list(): List<AutoFile> = dir.listFiles { f -> f.name.startsWith("auto-") && f.name.endsWith(".oneform") }.orEmpty()
        .mapNotNull { f ->
            val m = NAME.matchEntire(f.name) ?: return@mapNotNull null
            val time = runCatching { stamp.parse(m.groupValues[1])?.time }.getOrNull() ?: f.lastModified()
            AutoFile(f, time, m.groupValues[2])
        }
        .sortedByDescending { it.time }

    private fun prune() {
        list().drop(KEEP).forEach { it.file.delete() }
        dir.listFiles { f -> f.name.endsWith(".tmp") }?.forEach { it.delete() }
    }

    private val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US)

    companion object {
        const val KEEP = 5
        private const val MAX_ENTRIES = 2000
        private const val MAX_BYTES = 64L * 1024 * 1024
        private val NAME = Regex("auto-(\\d{8}-\\d{6})-([a-z]+)\\.oneform")
        private val FOLDER_NAME = Regex("OneForm-auto-\\d{8}-\\d{6}( \\(\\d+\\))?\\.oneform")
        private val folderExecutor by lazy { java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "oneform-folder").apply { priority = Thread.MIN_PRIORITY } } }

        /** The user-facing message for a failed read (DESIGN 11). */
        fun message(e: Throwable): String = when ((e as? BackupException)?.kind) {
            BackupException.Kind.NOT_ONEFORM -> "OneForm can't read this file. It reads backups from OneForm, Nova Launcher, Lawnchair and Smart Launcher."
            BackupException.Kind.EMPTY -> "This backup has nothing on its home screen."
            BackupException.Kind.NEWER -> "This backup was made by a newer OneForm (format ${e.format}). Update OneForm to import it."
            BackupException.Kind.INVALID -> "This backup is damaged and can't be imported."
            null -> "The file couldn't be read."
        }

        fun reasonLabel(reason: String) = when (reason) {
            "import" -> "Before an import"
            "reset" -> "Before a reset"
            "grid" -> "Before a grid change"
            "daily" -> "Daily"
            "undo" -> "Before an undo"
            else -> reason.replaceFirstChar { it.uppercase() }
        }
    }
}
