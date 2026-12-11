package dev.oneform.launcher.ui

import android.view.animation.PathInterpolator

/** Sizes in dp from DESIGN 2.2 and 2.3. Convert with [dp]. */
object Dimens {
    // Workspace and bottom stack (DESIGN 2.3, mockup .ws/.pi/.dock/.pill)
    const val WORKSPACE_SIDE = 8f
    const val WORKSPACE_TOP_GAP = 8f
    const val BOTTOM_GAP = 8f
    const val SEARCH_PILL_H = 48f
    const val SEARCH_PILL_SIDE = 16f
    const val DOCK_H = 76f
    const val INDICATOR_H = 24f

    // Icons and labels
    const val ICON = 54f
    const val ICON_LABEL_GAP = 6f
    const val LABEL_LINE = 16f
    const val LABEL_SIDE = 4f            // label width = cell - 8
    const val ICON_CORNER_FRACTION = 17f / 54f

    // Page indicator
    const val DOT = 6f
    const val DOT_GAP = 6f
    const val DOT_ACTIVE_W = 16f

    // Radii
    const val R_SM = 8f
    const val R_MD = 12f
    const val R_LG = 20f
    const val R_XL = 28f

    // Drawer (DESIGN 8, mockup .field/.dw)
    const val DRAWER_FIELD_H = 48f
    const val DRAWER_FIELD_SIDE = 16f
    const val DRAWER_GRID_GAP = 8f
    const val DRAWER_SIDE = 8f
    const val DRAWER_RAIL = 20f
    const val DRAWER_ROW_H = 92f
    const val DRAWER_COLUMNS = 5

    // States (DESIGN 2.7)
    const val RING = 2f
    const val RING_GAP = 2f
    const val TOUCH_SLOP = 8f
    const val MIN_TOUCH = 48f
}

/** Text sizes in sp (DESIGN 2.1). */
object TypeScale {
    const val LABEL_ICON = 12f
    const val LABEL_SMALL = 11f
    const val BODY = 14f
    const val TITLE = 16f
    const val HEADLINE = 22f
    const val DISPLAY = 32f
    /** Icon labels follow the font scale up to 130%, then stop growing (DESIGN 10). */
    const val LABEL_MAX_FONT_SCALE = 1.3f
}

/** Easings, springs and durations (DESIGN 4). */
object Motion {
    val EASE_OUT = PathInterpolator(0.05f, 0.7f, 0.1f, 1f)
    val EASE_IN = PathInterpolator(0.3f, 0f, 0.8f, 0.15f)
    val EASE_STD = PathInterpolator(0.2f, 0f, 0f, 1f)

    const val SETTLE_STIFFNESS = 380f
    const val SETTLE_DAMPING = 0.9f
    const val DROP_STIFFNESS = 600f
    const val DROP_DAMPING = 0.7f

    const val PRESS_IN_MS = 80L
    const val PRESS_OUT_MS = 150L
    const val PRESS_SCALE = 0.92f
    const val PRESS_DARKEN = 0.18f

    const val DRAWER_OPEN_MS = 300L
    const val DRAWER_CLOSE_MS = 220L
    /** Drawer drag: progress = distance / (this fraction of the screen height). */
    const val DRAWER_DRAG_FRACTION = 0.6f
    const val DRAWER_COMMIT_PROGRESS = 0.4f
    const val DRAWER_FLING_DP_S = 800f
    const val DRAWER_RISE_FRACTION = 0.3f
    const val DRAWER_FADE_IN_END = 0.3f
    const val WORKSPACE_FADE_OUT_END = 0.6f
    const val WORKSPACE_MIN_SCALE = 0.94f

    const val PAGE_FLING_DP_S = 500f
    const val PAGE_OVERSCROLL_RESISTANCE = 0.3f

    /** Reduced motion: cross-fades only, at most this long (DESIGN 4). */
    const val REDUCED_MS = 100L

    // Drag and drop (DESIGN 4 and 6)
    const val DRAG_SCALE = 1.12f
    const val DRAG_TARGET_SCALE = 0.9f
    const val PICKUP_MS = 120L
    const val REORDER_DWELL_MS = 120L
    const val REORDER_MS = 180L
    const val REORDER_RETURN_MS = 150L
    const val DOCK_SWAP_DWELL_MS = 200L
    const val DROP_MS = 160L
    const val RETURN_MS = 220L
    const val EDGE_ZONE_DP = 24f
    const val EDGE_FIRST_MS = 500L
    const val EDGE_REPEAT_MS = 700L
    const val TARGET_BAR_MS = 200L

    // Edit mode (DESIGN 4 "Edit mode in / out", 6)
    const val EDIT_SCALE = 0.88f
    const val EDIT_IN_MS = 260L
    const val EDIT_OUT_MS = 200L
    const val GRID_CHANGE_MS = 220L

    // Folders and popup (DESIGN 4)
    const val FOLDER_OPEN_MS = 240L
    const val FOLDER_CLOSE_MS = 180L
    const val FOLDER_RING_DWELL_MS = 200L
    const val FOLDER_RING_MS = 150L
    const val FOLDER_ZONE = 0.35f
    const val FOLDER_EXIT_DWELL_MS = 300L
    const val POPUP_IN_MS = 140L
    const val POPUP_OUT_MS = 100L

    // Snackbar (DESIGN 3, 4)
    const val SNACKBAR_MS = 5000L
    const val SNACKBAR_IN_MS = 180L
    const val SNACKBAR_OUT_MS = 120L
    /** A notice for something that happened while home was away (new app placed) waits for the return to settle. */
    const val RESUME_NOTICE_DELAY_MS = 300L

    // Drop on Remove or Uninstall (DESIGN 6): the item shrinks and fades where it was dropped.
    const val REMOVE_MS = 150L

    // Settings and onboarding (DESIGN 4 "Settings navigation": platform shared axis)
    const val SETTINGS_NAV_MS = 250
    const val SETTINGS_EXIT_FADE_MS = 150
    /** State layers fade out (DESIGN 2.7); in Compose, as an Int. */
    const val STATE_FADE_MS = PRESS_OUT_MS.toInt()
    /** The settings preview recaptures home after a grid change's item moves have ended. */
    const val PREVIEW_RECAPTURE_MS = GRID_CHANGE_MS + 100
}
