package dev.oneform.launcher.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Real SQLite on the emulator, in a separate file so the launcher's own layout is untouched. */
@RunWith(AndroidJUnit4::class)
class ItemDaoTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var db: LauncherDb
    private lateinit var dao: ItemDao

    @Before fun open() {
        context.deleteDatabase(NAME)
        db = LauncherDb(context, NAME)
        dao = ItemDao(db)
    }

    @After fun close() {
        db.close()
        context.deleteDatabase(NAME)
    }

    private fun app(page: Int, x: Int, y: Int, container: Int = -100) = ItemRow(
        type = ItemRow.TYPE_APP, container = container, page = page, x = x, y = y,
        component = "com.example/.Main", packageName = "com.example", title = "Example",
    )

    @Test fun insertAndLoadRoundTrip() {
        val id = dao.insert(app(1, 3, 4))
        val row = dao.loadAll().single()
        assertEquals(id, row.id)
        assertEquals(1, row.page)
        assertEquals(3, row.x)
        assertEquals(4, row.y)
        assertEquals("com.example/.Main", row.component)
        assertEquals(-1, row.widgetId)
    }

    @Test fun updatePositionAndTitle() {
        val id = dao.insert(app(0, 0, 0))
        dao.updatePosition(id, -101, 0, 4, 0, 2, 2, 0)
        dao.updateTitle(id, "Renamed")
        val row = dao.loadAll().single()
        assertEquals(-101, row.container)
        assertEquals(4, row.x)
        assertEquals("Renamed", row.title)
    }

    @Test fun deleteAndDeleteAll() {
        val a = dao.insert(app(0, 0, 0))
        dao.insert(app(0, 2, 0))
        dao.delete(listOf(a))
        assertEquals(1, dao.loadAll().size)
        dao.deleteAll()
        assertTrue(dao.loadAll().isEmpty())
    }

    @Test fun failedTransactionRollsBack() {
        dao.insert(app(0, 0, 0))
        runCatching {
            dao.inTransaction {
                dao.insert(app(0, 2, 0))
                error("boom")
            }
        }
        assertEquals(1, dao.loadAll().size)
    }

    @Test fun loadOrderIsContainerPageReadingOrder() {
        dao.insert(app(1, 0, 0))
        dao.insert(app(0, 2, 2))
        dao.insert(app(0, 0, 2))
        dao.insert(app(0, 0, 0, container = -101))
        val rows = dao.loadAll()
        assertEquals(listOf(-101, -100, -100, -100), rows.map { it.container })
        assertEquals(listOf(0, 0, 0, 1), rows.map { it.page })
    }

    private companion object {
        const val NAME = "test-oneform.db"
    }
}
