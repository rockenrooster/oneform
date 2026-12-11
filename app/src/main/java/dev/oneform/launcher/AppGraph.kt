package dev.oneform.launcher

import android.content.Context

/** Manual wiring: one instance per process, every member `lazy` so nothing is built before it is used. */
class AppGraph(val app: Context)
