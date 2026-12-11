package dev.oneform.launcher.core.badges

/**
 * Which notifications make a badge (R9, docs/research/badges.md), and the per-app totals. Plain Kotlin
 * (`BadgeFilterTest`).
 *
 * Counted: the ranking allows a badge (`Ranking.canShowBadge`: the user's channel and app settings), not a group
 * summary (its children are counted instead), not ongoing (media, navigation, foreground services), and with a title
 * or text. Launcher3 filters ongoing notifications only in the legacy default channel; OneForm filters all of them,
 * so a music player or a VPN never leaves a permanent dot.
 */
object BadgeFilter {
    class Flags(
        val canShowBadge: Boolean,
        val groupSummary: Boolean,
        val ongoing: Boolean,
        val hasTitle: Boolean,
        val hasText: Boolean,
    )

    fun counts(f: Flags): Boolean = f.canShowBadge && !f.groupSummary && !f.ongoing && (f.hasTitle || f.hasText)

    /** A notification's weight in count mode: its `number` when the app sets one, else 1 (as Launcher3). */
    fun weight(number: Int): Int = number.coerceIn(1, 999)

    /** The text of a count badge. */
    fun countText(total: Int): String = if (total > 99) "99+" else total.toString()
}

/**
 * The notifications that count, by key, and their totals per app and user. [U] is the user type (a `UserHandle` on
 * the device, anything in tests).
 */
class BadgeTable<U> {
    data class App<U>(val packageName: String, val user: U)

    class Entry<U>(
        val key: String,
        val app: App<U>,
        val number: Int,
        val postTime: Long,
        val title: CharSequence?,
        val text: CharSequence?,
        val counted: Boolean,
    )

    /** One app's badge: [count] (weights summed), [notifications] counted, the newest counted one for the menu. */
    class Badge<U>(val count: Int, val notifications: Int, val newest: Entry<U>)

    private val entries = LinkedHashMap<String, Entry<U>>()

    fun put(e: Entry<U>) { entries[e.key] = e }
    fun remove(key: String) { entries.remove(key) }
    fun clear() = entries.clear()
    fun entries(): Collection<Entry<U>> = entries.values

    fun badges(): Map<App<U>, Badge<U>> {
        val out = HashMap<App<U>, Badge<U>>()
        for (e in entries.values) {
            if (!e.counted) continue
            val b = out[e.app]
            out[e.app] = if (b == null) Badge(BadgeFilter.weight(e.number), 1, e)
            else Badge(b.count + BadgeFilter.weight(e.number), b.notifications + 1, if (e.postTime > b.newest.postTime) e else b.newest)
        }
        return out
    }
}
