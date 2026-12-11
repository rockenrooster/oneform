package dev.oneform.launcher.data

import android.content.Context
import android.os.UserHandle
import android.os.UserManager
import java.util.concurrent.ConcurrentHashMap

/** User handles are stored as `UserManager` serial numbers (stable across reboots). Cached: each lookup is IPC. */
class UserSerials(context: Context) {
    private val um = context.getSystemService(UserManager::class.java)
    private val serials = ConcurrentHashMap<UserHandle, Long>()
    private val users = ConcurrentHashMap<Long, UserHandle>()

    fun serial(user: UserHandle): Long = serials.getOrPut(user) { um.getSerialNumberForUser(user) }

    fun user(serial: Long): UserHandle? = users[serial] ?: um.getUserForSerialNumber(serial)?.also { users[serial] = it }
}
