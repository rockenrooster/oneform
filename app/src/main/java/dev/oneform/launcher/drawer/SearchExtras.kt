package dev.oneform.launcher.drawer

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract
import android.provider.Settings

/**
 * Search beyond apps (Settings > Search, RC): Android's settings pages and the owner's contacts. Both are built off
 * the main thread once per drawer session and ranked like apps.
 */
object SearchExtras {
    /** A settings page: its title, extra words it answers to, and the intent (only pages this device has). */
    class SystemSetting(val title: String, val words: String, val intent: Intent)

    class Contact(val name: String, val uri: Uri)

    private fun s(title: String, words: String, action: String) = SystemSetting(title, words, Intent(action))

    /** Background thread: the pages that resolve on this device. */
    fun systemSettings(context: Context): List<SystemSetting> {
        val all = listOf(
            s("Wi-Fi", "wifi wireless internet network", Settings.ACTION_WIFI_SETTINGS),
            s("Bluetooth", "pair headphones", Settings.ACTION_BLUETOOTH_SETTINGS),
            s("Mobile network", "data sim roaming carrier", Settings.ACTION_DATA_ROAMING_SETTINGS),
            s("Airplane mode", "flight", Settings.ACTION_AIRPLANE_MODE_SETTINGS),
            s("Network and internet", "connections", Settings.ACTION_WIRELESS_SETTINGS),
            s("Hotspot and tethering", "share internet", "android.settings.TETHER_SETTINGS"),
            s("VPN", "private network", Settings.ACTION_VPN_SETTINGS),
            s("Display", "brightness screen timeout", Settings.ACTION_DISPLAY_SETTINGS),
            s("Night light", "blue light eye comfort", Settings.ACTION_NIGHT_DISPLAY_SETTINGS),
            s("Sound and vibration", "volume ringtone", Settings.ACTION_SOUND_SETTINGS),
            s("Do not disturb", "silence quiet zen", "android.settings.ZEN_MODE_SETTINGS"),
            s("Notifications", "alerts", "android.settings.NOTIFICATION_SETTINGS"),
            s("Battery", "power usage saver", Intent.ACTION_POWER_USAGE_SUMMARY),
            s("Battery saver", "power", Settings.ACTION_BATTERY_SAVER_SETTINGS),
            s("Apps", "applications installed", Settings.ACTION_APPLICATION_SETTINGS),
            s("Default apps", "home browser", Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            s("Storage", "space files", Settings.ACTION_INTERNAL_STORAGE_SETTINGS),
            s("Location", "gps", Settings.ACTION_LOCATION_SOURCE_SETTINGS),
            s("Security", "lock screen fingerprint face", Settings.ACTION_SECURITY_SETTINGS),
            s("Privacy", "permissions", Settings.ACTION_PRIVACY_SETTINGS),
            s("Accessibility", "talkback magnification", Settings.ACTION_ACCESSIBILITY_SETTINGS),
            s("Date and time", "clock timezone", Settings.ACTION_DATE_SETTINGS),
            s("Languages", "language locale", Settings.ACTION_LOCALE_SETTINGS),
            s("Keyboard", "input method", Settings.ACTION_INPUT_METHOD_SETTINGS),
            s("Accounts", "sync google", Settings.ACTION_SYNC_SETTINGS),
            s("NFC", "tap pay", Settings.ACTION_NFC_SETTINGS),
            s("Cast", "screen mirror", Settings.ACTION_CAST_SETTINGS),
            s("Printing", "printer", Settings.ACTION_PRINT_SETTINGS),
            s("Developer options", "usb debugging", Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            s("About phone", "device info version", Settings.ACTION_DEVICE_INFO_SETTINGS),
            s("Wallpaper", "background", Intent.ACTION_SET_WALLPAPER),
            s("System settings", "settings", Settings.ACTION_SETTINGS),
        )
        val pm = context.packageManager
        return all.filter { runCatching { it.intent.resolveActivity(pm) != null }.getOrDefault(false) }
    }

    /** Background thread, with READ_CONTACTS granted: every contact's name and lookup URI. */
    fun contacts(context: Context): List<Contact> {
        val out = ArrayList<Contact>()
        runCatching {
            context.contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.LOOKUP_KEY, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                null, null, null,
            )?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(2)?.trim().orEmpty()
                    if (name.isEmpty()) continue
                    out += Contact(name, ContactsContract.Contacts.getLookupUri(c.getLong(0), c.getString(1)))
                }
            }
        }
        return out
    }
}
