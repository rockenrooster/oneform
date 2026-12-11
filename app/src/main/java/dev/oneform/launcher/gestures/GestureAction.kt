package dev.oneform.launcher.gestures

/**
 * What a configurable gesture does (DESIGN 5): open the drawer, open search, the notification shade, quick settings,
 * an app or a shortcut, edit mode, or nothing. Stored as text in the settings ([value]); plain Kotlin
 * (`GestureMappingTest`).
 */
sealed class GestureAction(val value: String) {
    object Drawer : GestureAction("drawer")
    object Search : GestureAction("search")
    object Notifications : GestureAction("notifications")
    object QuickSettings : GestureAction("quick_settings")
    object Edit : GestureAction("edit")
    /** Lock the screen and open recent apps: through the optional accessibility service ([ActionService]). */
    object LockScreen : GestureAction("lock_screen")
    object Recents : GestureAction("recents")
    object None : GestureAction("none")
    /** An app's main activity: its flattened component and user serial. */
    class App(val component: String, val serial: Long) : GestureAction("app:$serial:$component")
    /** A shortcut: package, id and user serial (the id last: it may contain any character). */
    class Shortcut(val packageName: String, val id: String, val serial: Long) : GestureAction("shortcut:$serial:$packageName:$id")

    override fun equals(other: Any?) = other is GestureAction && other.value == value
    override fun hashCode() = value.hashCode()
    override fun toString() = value

    /** The gestures that take an action, with their settings key and default (DESIGN 5 table). */
    enum class Gesture(val key: String, val title: String, val default: GestureAction) {
        SWIPE_UP("gestureUp", "Swipe up", Drawer),
        SWIPE_DOWN("gestureDown", "Swipe down", Notifications),
        DOUBLE_TAP("gestureDoubleTap", "Double-tap", None),
        PINCH("gesturePinch", "Pinch in", Edit),
        /** Home pressed on the default page with nothing open; None keeps Android's "nothing". */
        HOME("gestureHome", "Home button on home", None),
    }

    companion object {
        /**
         * The fixed actions a chooser offers, in its order; App and Shortcut come from the user's apps. A getter, not a
         * stored list: the companion is initialised while the first object (say [Drawer]) is still being initialised,
         * and a stored list would hold null for it.
         */
        val FIXED: List<GestureAction> get() = listOf(Drawer, Search, Notifications, QuickSettings, LockScreen, Recents, Edit, None)

        /** Actions that need the optional accessibility service. */
        fun needsService(a: GestureAction?) = a == LockScreen || a == Recents

        fun parse(v: String): GestureAction? {
            FIXED.firstOrNull { it.value == v }?.let { return it }
            if (v.startsWith("app:")) {
                val rest = v.removePrefix("app:")
                val serial = rest.substringBefore(':').toLongOrNull() ?: return null
                val comp = rest.substringAfter(':', "")
                if (!comp.contains('/') || comp.startsWith('/') || comp.endsWith('/')) return null
                return App(comp, serial)
            }
            if (v.startsWith("shortcut:")) {
                val parts = v.removePrefix("shortcut:").split(':', limit = 3)
                if (parts.size != 3) return null
                val serial = parts[0].toLongOrNull() ?: return null
                if (parts[1].isEmpty() || parts[2].isEmpty()) return null
                return Shortcut(parts[1], parts[2], serial)
            }
            return null
        }

        /** The chooser's label for a fixed action; apps and shortcuts are labelled by the caller. */
        fun label(a: GestureAction): String = when (a) {
            Drawer -> "Open the app drawer"
            Search -> "Open search"
            Notifications -> "Open notifications"
            QuickSettings -> "Open quick settings"
            Edit -> "Edit the home screen"
            LockScreen -> "Lock the screen"
            Recents -> "Recent apps"
            None -> "Nothing"
            is App -> "Open an app"
            is Shortcut -> "Open a shortcut"
        }
    }
}
