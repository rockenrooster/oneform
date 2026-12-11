package dev.oneform.launcher

import android.app.role.RoleManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import android.util.Log
import org.json.JSONObject

/**
 * Debug commands for scripts (scripts\device.ps1). The state comes back as the broadcast's result data, and as a
 * log line tagged OFSTATE for builds whose log lines get dropped. Runs on the main thread.
 *
 * Commands: `dump` (`--ez items true` adds the item list); `bootlog`; `open_drawer`, `close`, `page --ei page N`;
 * `seed --ei pages N`; `set_grid --ei cols C --ei rows R`; `set --es key K --es value V`;
 * `place --es pkg P --ei page N --ei x X --ei y Y`; `clear_layout`. Model commands are asynchronous: dump again
 * (device.ps1 -WaitMs) to see their result.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd") ?: "dump"
        val graph = (context.applicationContext as? OneFormApp ?: return).graph
        val state = JSONObject()
        when (cmd) {
            "dump" -> dump(context, graph, state, intent.getBooleanExtra("items", false))
            "bootlog" -> state.put("bootlog", graph.bootLog.read().takeLast(20).joinToString("\n"))
            "publish_shortcuts", "pin_request" -> {
                context.startActivity(
                    Intent(context, DebugShortcutActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        .putExtra("pin", cmd == "pin_request"),
                )
                state.put("started", cmd)
            }
            "pin_callback" -> state.put("pinAccepted", true)
            "pin_widget" -> {
                val cb = android.app.PendingIntent.getBroadcast(
                    context, 1, Intent(context, DebugReceiver::class.java).setAction("of.CMD").putExtra("cmd", "pin_callback"),
                    android.app.PendingIntent.FLAG_IMMUTABLE,
                )
                val ok = android.appwidget.AppWidgetManager.getInstance(context).requestPinAppWidget(
                    android.content.ComponentName(context, DebugWidgetProvider::class.java), null, cb,
                )
                state.put("requested", ok)
            }
            "widget_cancel_next" -> { DebugWidgetConfigureActivity.cancelNext = true; state.put("cancelNext", true) }
            // PLAN 10 acceptance 6: what LauncherApps shows this app right now (home or not).
            "profiles_now" -> state.put("profilesNow", org.json.JSONArray(
                context.getSystemService(android.content.pm.LauncherApps::class.java).profiles.map { u ->
                    "${graph.appsRepository.profileOf(u)}:${graph.userSerials.serial(u)}"
                },
            ))
            else -> {
                val home = graph.home?.get()
                if (home == null || !home.debugCommand(cmd, intent)) state.put("error", "unknown or unavailable: $cmd")
                dump(context, graph, state, false)
            }
        }
        val json = state.toString()
        Log.i("OFSTATE", json)
        resultData = json
    }

    private fun dump(context: Context, graph: AppGraph, out: JSONObject, items: Boolean) {
        out.put("build", BuildConfig.BUILD_NUMBER)
        out.put("version", BuildConfig.VERSION_NAME)
        out.put("unlocked", context.getSystemService(UserManager::class.java).isUserUnlocked)
        out.put("roleHeld", context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME))
        out.put("pid", android.os.Process.myPid())
        graph.home?.get()?.debugDump(out, items) ?: out.put("home", false)
    }
}
