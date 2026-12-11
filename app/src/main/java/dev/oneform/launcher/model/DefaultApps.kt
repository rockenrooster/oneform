package dev.oneform.launcher.model

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Telephony

/**
 * The fresh layout's dock (DESIGN 9 "A fresh layout"): the device's phone, messages, browser and camera apps, then
 * contacts, resolved by intent so each is the user's default where one is set.
 */
object DefaultApps {
    fun dockPackages(context: Context): List<String> {
        val pm = context.packageManager
        val result = LinkedHashSet<String>()
        fun resolve(intent: Intent) {
            val pkg = pm.resolveActivity(intent, PackageManager.MATCH_DEFAULT_ONLY)?.activityInfo?.packageName
                ?.takeIf { it != "android" }
                ?: pm.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                    .firstOrNull()?.activityInfo?.packageName
            if (pkg != null) result += pkg
        }
        resolve(Intent(Intent.ACTION_DIAL))
        val sms = runCatching { Telephony.Sms.getDefaultSmsPackage(context) }.getOrNull()
        if (sms != null) result += sms else resolve(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")))
        resolve(Intent(Intent.ACTION_VIEW, Uri.parse("https://")).addCategory(Intent.CATEGORY_BROWSABLE))
        resolve(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))
        resolve(Intent(Intent.ACTION_VIEW, ContactsContract.Contacts.CONTENT_URI))
        return result.toList()
    }
}
