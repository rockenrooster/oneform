package dev.oneform.launcher.core.folder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderRulesTest {
    @Test fun outcomes() {
        assertEquals(FolderRules.Outcome.DELETE, FolderRules.outcome(0))
        assertEquals(FolderRules.Outcome.DISSOLVE, FolderRules.outcome(1))
        assertEquals(FolderRules.Outcome.KEEP, FolderRules.outcome(2))
    }

    @Test fun reorderKeepsRanksDense() {
        assertEquals(listOf(2L, 1L, 3L), FolderRules.reorder(listOf(1L, 2L, 3L), 2L, 0))
        assertEquals(listOf(1L, 3L, 2L), FolderRules.reorder(listOf(1L, 2L, 3L), 2L, 9))
        // An item coming from outside the folder is inserted.
        assertEquals(listOf(1L, 4L, 2L, 3L), FolderRules.reorder(listOf(1L, 2L, 3L), 4L, 1))
    }

    @Test fun nameSuggestionNeedsOneSharedCategory() {
        assertEquals(0, FolderRules.sharedCategory(listOf(0, 0)))
        assertNull(FolderRules.sharedCategory(listOf(0, 4)))
        assertNull(FolderRules.sharedCategory(listOf(-1, -1)))
        assertNull(FolderRules.sharedCategory(emptyList()))
    }
}
