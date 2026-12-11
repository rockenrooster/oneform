package dev.oneform.launcher.core.folder

/** Folder rules (DESIGN 6 "Folders"), pure Kotlin so they are JVM-tested. */
object FolderRules {
    enum class Outcome { KEEP, DELETE, DISSOLVE }

    /** A folder with no item is deleted; one left with a single item becomes that item (DESIGN 6). */
    fun outcome(childCount: Int): Outcome = when {
        childCount <= 0 -> Outcome.DELETE
        childCount == 1 -> Outcome.DISSOLVE
        else -> Outcome.KEEP
    }

    /** [ids] in rank order with [moveId] moved to [toRank]; the result's index is the new, dense rank. */
    fun reorder(ids: List<Long>, moveId: Long, toRank: Int): List<Long> {
        val out = ids.filter { it != moveId }.toMutableList()
        out.add(toRank.coerceIn(0, out.size), moveId)
        return out
    }

    /**
     * A name suggestion when every app shares one `ApplicationInfo.category` (values as in the platform: 0 game,
     * 1 audio, 2 video, 3 image, 4 social, 5 news, 6 maps, 7 productivity, 8 accessibility); null otherwise or for
     * "undefined" (-1).
     */
    fun sharedCategory(categories: List<Int>): Int? {
        val first = categories.firstOrNull() ?: return null
        if (first < 0 || categories.any { it != first }) return null
        return first
    }
}
