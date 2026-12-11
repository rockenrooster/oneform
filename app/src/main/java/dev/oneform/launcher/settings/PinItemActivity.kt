package dev.oneform.launcher.settings

import android.app.Activity
import android.content.pm.LauncherApps
import android.os.Bundle
import android.widget.Toast
import dev.oneform.launcher.OneFormApp
import dev.oneform.launcher.R

/**
 * `ShortcutManager.requestPinShortcut` from another app (R6): the system asks the default home app to confirm. OneForm
 * accepts at once and places the shortcut in the first free cell from the page after the home page ("Added to
 * home"). The widget variant comes in phase 05. No UI of its own.
 */
class PinItemActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = getSystemService(LauncherApps::class.java).getPinItemRequest(intent)
        val info = request?.shortcutInfo
        if (request == null || !request.isValid || request.requestType != LauncherApps.PinItemRequest.REQUEST_TYPE_SHORTCUT || info == null) {
            finish()
            return
        }
        val graph = (application as OneFormApp).graph
        if (!graph.unlockGate.isUnlocked || !request.accept()) {
            finish()
            return
        }
        graph.model.addPinnedShortcut(info) { placed ->
            if (placed) Toast.makeText(applicationContext, R.string.added_to_home, Toast.LENGTH_SHORT).show()
        }
        finish()
    }
}
