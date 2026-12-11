package dev.oneform.launcher

import android.app.Activity
import android.app.PendingIntent
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Bundle

/**
 * Debug builds only (phase 04 tests): publishes two dynamic shortcuts for OneForm itself and, with `--ez pin true`,
 * asks the home app to pin a third through `requestPinShortcut`; the callback reaches [DebugReceiver] as
 * `pin_callback` (logged as OFSTATE).
 */
class DebugShortcutActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val sm = getSystemService(ShortcutManager::class.java)
        val open = Intent(this, DebugShortcutActivity::class.java).setAction(Intent.ACTION_VIEW)
        fun shortcut(id: String, label: String) = ShortcutInfo.Builder(this, id)
            .setShortLabel(label)
            .setIcon(Icon.createWithResource(this, R.mipmap.ic_launcher))
            .setIntent(open)
            .build()
        sm.dynamicShortcuts = listOf(shortcut("debug-one", "Debug one"), shortcut("debug-two", "Debug two"))
        if (intent.getBooleanExtra("pin", false) && sm.isRequestPinShortcutSupported) {
            val callback = PendingIntent.getBroadcast(
                this, 0,
                Intent(this, DebugReceiver::class.java).setAction("of.CMD").putExtra("cmd", "pin_callback"),
                PendingIntent.FLAG_IMMUTABLE,
            )
            sm.requestPinShortcut(shortcut("debug-pinned", "Pinned debug"), callback.intentSender)
        }
        finish()
    }
}
