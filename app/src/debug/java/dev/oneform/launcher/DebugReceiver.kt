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
 * Commands: `dump`; `open_drawer`, `close` (then dump); `bootlog` (the boot log's last lines).
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd") ?: "dump"
        val graph = (context.applicationContext as OneFormApp).graph
        val state = JSONObject()
        when (cmd) {
            "dump" -> dump(context, graph, state)
            "bootlog" -> state.put("bootlog", graph.bootLog.read().takeLast(20).joinToString("\n"))
            else -> {
                val home = graph.home?.get()
                if (home == null || !home.debugCommand(cmd)) state.put("error", "unknown or unavailable: $cmd")
                dump(context, graph, state)
            }
        }
        val json = state.toString()
        Log.i("OFSTATE", json)
        resultData = json
    }

    private fun dump(context: Context, graph: AppGraph, out: JSONObject) {
        out.put("build", BuildConfig.BUILD_NUMBER)
        out.put("version", BuildConfig.VERSION_NAME)
        out.put("unlocked", context.getSystemService(UserManager::class.java).isUserUnlocked)
        out.put("roleHeld", context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME))
        out.put("pid", android.os.Process.myPid())
        graph.home?.get()?.debugDump(out) ?: out.put("home", false)
    }
}
