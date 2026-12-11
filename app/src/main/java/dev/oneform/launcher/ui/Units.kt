package dev.oneform.launcher.ui

import android.content.Context
import android.view.View

fun Context.dp(value: Float): Float = value * resources.displayMetrics.density
fun View.dp(value: Float): Float = value * resources.displayMetrics.density
fun View.dpi(value: Float): Int = (value * resources.displayMetrics.density + 0.5f).toInt()
