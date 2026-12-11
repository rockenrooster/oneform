package dev.oneform.launcher.settings

import android.app.Activity
import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.oneform.launcher.AppGraph
import dev.oneform.launcher.data.Settings
import dev.oneform.launcher.update.Installer
import dev.oneform.launcher.update.UpdateState
import kotlin.math.roundToInt

/**
 * The updater's state at the top of Settings (docs/RELEASE_PIPELINE.md): nothing while there is no update; otherwise
 * one state card that downloads, then hands the verified APK to Android's installer (Android asks to confirm).
 */
@Composable
fun UpdateCard(graph: AppGraph) {
    if (!graph.updater.enabled) return
    val context = LocalContext.current
    val state by graph.updater.state.collectAsState()
    // Set when the user asked for the download in this screen: the installer then opens by itself once it is verified.
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state) {
        val s = state
        if (asked && s is UpdateState.Ready) {
            asked = false
            (context as? Activity)?.let { Installer.install(it, s.file) }
        }
    }
    when (val s = state) {
        UpdateState.Idle -> Unit
        is UpdateState.Available -> StateCard(
            "Update available", "${s.release.title}${sizeText(s.release.apkSize)}. Your layout and settings stay.",
            "Download and install",
        ) {
            asked = true
            graph.updater.download(s.release)
        }
        is UpdateState.Downloading -> StateCard("Downloading the update", "${(s.fraction * 100).roundToInt()}%", null) {}
        is UpdateState.Ready -> StateCard("Update downloaded", "${s.release.title}. Android asks you to confirm.", "Install") {
            (context as? Activity)?.let { Installer.install(it, s.file) }
        }
        is UpdateState.Failed -> StateCard("Update not installed", "Because ${s.reason}.", "Try again") {
            val r = s.release
            graph.updater.dismiss()
            if (r != null) {
                asked = true
                graph.updater.download(r)
            } else {
                graph.updater.check(force = true)
            }
        }
    }
}

/** System page > Updates: the switch and "Check now" with the last answer. */
@Composable
fun UpdatesSection(graph: AppGraph, s: Settings, set: (String, Any) -> Unit, hl: String?) {
    val u = graph.updater
    val state by u.state.collectAsState()
    val last by u.lastResult.collectAsState()
    SectionHeader("Updates")
    SwitchRow(
        "Check for updates", "Asks GitHub for a newer OneForm. Nothing else is sent.", s.checkUpdates,
        enabled = u.enabled, highlight = hl == "Check for updates",
    ) { set("checkUpdates", it) }
    val summary = when {
        !u.enabled -> "A development build: only release builds update themselves"
        state is UpdateState.Available -> "${(state as UpdateState.Available).release.title} is available (see the top of Settings)"
        last?.second == true -> "Build ${u.build} is the newest, checked " + last!!.first.let { t ->
            if (System.currentTimeMillis() - t < 60_000) "just now"
            else DateUtils.getRelativeTimeSpanString(t, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)
        }
        else -> "Build ${u.build}"
    }
    ActionRow("Check now", summary, enabled = u.enabled, highlight = hl == "Check now") { u.check(force = true) }
}

private fun sizeText(bytes: Long) = if (bytes > 0) ", ${"%.1f".format(bytes / 1_048_576f)} MB" else ""
