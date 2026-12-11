package dev.oneform.launcher.settings

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import dev.oneform.launcher.OneFormApp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Settings on the emulator (phase 07 acceptance 2 to 4): the filter jumps to the row, a switch changes the model at
 * once, the root summary follows, every page opens. Runs with OneForm as the home app (no onboarding redirect).
 */
@RunWith(AndroidJUnit4::class)
class SettingsFlowTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val model get() = (context as OneFormApp).graph.model

    @Before fun open() {
        context.startActivity(
            Intent(context, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        assertNotNull(device.wait(Until.findObject(By.text("Home screen")), 5000))
    }

    @After fun close() {
        device.pressBack()
        device.pressBack()
        device.pressHome()
    }

    @Test fun filterJumpsAndSwitchApplies() {
        device.findObject(By.desc("Search settings")).click()
        device.waitForIdle()
        device.executeShellCommand("input text subgrid")
        device.wait(Until.findObject(By.text("Subgrid positioning")), 3000).click()
        assertNotNull(device.wait(Until.findObject(By.text("Place items at half-cell steps")), 3000))

        val before = model.currentSettings.subgrid
        device.findObject(By.text("Subgrid positioning")).click()
        waitUntil { model.currentSettings.subgrid != before }
        assertEquals(!before, model.currentSettings.subgrid)
        device.findObject(By.text("Subgrid positioning")).click()
        waitUntil { model.currentSettings.subgrid == before }
        assertEquals(before, model.currentSettings.subgrid)

        device.findObject(By.desc("Back")).click()
        device.wait(Until.findObject(By.desc("Clear")), 3000)?.click()
        val s = model.currentSettings
        val summary = "${s.cols} x ${s.rows}, subgrid ${if (s.subgrid) "on" else "off"}"
        assertNotNull(device.wait(Until.findObject(By.text(summary)), 3000))
    }

    @Test fun everyPageOpens() {
        for (page in SettingsIndex.Page.values()) {
            val row = device.wait(Until.findObject(By.text(page.title)), 3000)
            assertNotNull(page.title, row)
            row.click()
            assertNotNull(page.title, device.wait(Until.findObject(By.desc("Back")), 3000))
            device.findObject(By.desc("Back")).click()
            device.wait(Until.findObject(By.text("Settings")), 3000)
        }
    }

    private fun waitUntil(condition: () -> Boolean) {
        val end = System.currentTimeMillis() + 3000
        while (!condition() && System.currentTimeMillis() < end) Thread.sleep(50)
    }
}
