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
 * log line tagged OFSTATE for builds whose log lines get dropped.
 */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val cmd = intent.getStringExtra("cmd") ?: "dump"
        val state = JSONObject()
        when (cmd) {
            "dump" -> dump(context, state)
            else -> state.put("error", "unknown command: $cmd")
        }
        val json = state.toString()
        Log.i("OFSTATE", json)
        resultData = json
    }

    private fun dump(context: Context, out: JSONObject) {
        out.put("build", BuildConfig.BUILD_NUMBER)
        out.put("version", BuildConfig.VERSION_NAME)
        out.put("unlocked", context.getSystemService(UserManager::class.java).isUserUnlocked)
        out.put("roleHeld", context.getSystemService(RoleManager::class.java).isRoleHeld(RoleManager.ROLE_HOME))
        out.put("pid", android.os.Process.myPid())
    }
}
