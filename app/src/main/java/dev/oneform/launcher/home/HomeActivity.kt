package dev.oneform.launcher.home

import android.app.Activity
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.TextView
import dev.oneform.launcher.BuildConfig

/** Phase 00 placeholder: proves the HOME activity resolves and starts. */
class HomeActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(TextView(this).apply {
            text = "OneForm ${BuildConfig.VERSION_NAME} (build ${BuildConfig.BUILD_NUMBER})"
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            textSize = 18f
        })
    }
}
