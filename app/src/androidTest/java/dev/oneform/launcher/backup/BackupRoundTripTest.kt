package dev.oneform.launcher.backup

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.core.backup.Backup
import dev.oneform.launcher.model.AppItem
import dev.oneform.launcher.model.FolderItem
import dev.oneform.launcher.model.ItemInfo
import dev.oneform.launcher.model.ShortcutItem
import dev.oneform.launcher.model.WidgetItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Phase 08: seed, export to the cache, clear, import from the file, compare (ids and widget ids aside). Runs on the
 * live launcher (OneForm must be the home app); the layout it leaves is the seeded one.
 */
@RunWith(AndroidJUnit4::class)
class BackupRoundTripTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val graph = (context as OneFormApp).graph
    private val model = graph.model

    private fun <T> await(block: ((T) -> Unit) -> Unit): T {
        val latch = CountDownLatch(1)
        var out: T? = null
        block { out = it; latch.countDown() }
        assertTrue("timed out", latch.await(10, TimeUnit.SECONDS))
        @Suppress("UNCHECKED_CAST")
        return out as T
    }

    /** Position, kind and title per item; folder children by their folder's position. */
    private fun normalized(items: List<ItemInfo>): List<String> {
        val folders = items.filterIsInstance<FolderItem>().associateBy { it.id.toInt() }
        return items.map { i ->
            val c = folders[i.container]?.let { f -> "folder@${f.page},${f.x},${f.y}" } ?: i.container.toString()
            val t = when (i) {
                is AppItem -> "app:${i.title}"
                is ShortcutItem -> "shortcut:${i.title}"
                is FolderItem -> "folder:${i.title}"
                is WidgetItem -> "widget:${i.provider.flattenToShortString()}"
            }
            "$c|${i.page}|${i.x}|${i.y}|${i.w}|${i.h}|${i.rank}|$t"
        }.sorted()
    }

    @Test fun exportClearImport() {
        model.ensureLoaded()   // the test process starts without the home screen
        model.debugSeed(2)
        Thread.sleep(1500)
        val before = normalized(model.debugItems())
        assertTrue(before.size > 20)

        val backup: Backup = await { done -> model.exportBackup { done(it) } }
        val file = File(context.cacheDir, "roundtrip.oneform")
        file.outputStream().use { graph.backupStore.write(backup, it) }

        model.debugClearLayout()
        Thread.sleep(500)
        assertTrue(model.debugItems().size < before.size)

        val read = graph.backupStore.read(file)
        val summary: String = await { done -> model.importBackup(read) { plan, _, err -> done(plan?.summary() ?: "error: $err") } }
        assertTrue(summary, summary.startsWith("Imported"))
        assertEquals(before, normalized(model.debugItems()))
        file.delete()
    }
}
