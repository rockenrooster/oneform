package dev.oneform.launcher.home

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.app.Activity
import android.os.Build
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.animation.LinearInterpolator
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.annotation.RequiresApi
import androidx.dynamicanimation.animation.FloatValueHolder
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import dev.oneform.launcher.drawer.DrawerView
import dev.oneform.launcher.gestures.GestureRouter
import dev.oneform.launcher.ui.Compat
import dev.oneform.launcher.ui.Motion
import dev.oneform.launcher.ui.dp
import kotlin.math.min

/**
 * Home states (PLAN 6.1): HOME and DRAWER in phase 01; EDIT and FOLDER come later. Owns the drawer transition
 * (DESIGN 4): finger-tracked with progress = distance / 60% of the height, settled by the `settle` spring, committed
 * past 0.4 or by a fling over 800 dp/s; tap, Home and Back animate it (open 300 ms `ease-out`, close 220 ms
 * `ease-in`); predictive back scrubs it on API 34+.
 */
class StateController(
    private val activity: Activity,
    private val dragLayer: DragLayer,
    private val home: HomeContent,
    private val workspace: Workspace,
    private val scrim: View,
    private val drawer: DrawerView,
    private val onProgress: (Float) -> Unit,
) : DragLayer.TouchHandler {
    enum class State { HOME, DRAWER }

    var state = State.HOME
        private set
    var progress = 0f
        private set
    var defaultPage = 0

    /** Edit mode blocks the drawer gesture; taps that reach this controller (outside the pages) are reported. */
    var drawerBlocked: () -> Boolean = { false }
    var onTapOutside: (() -> Unit)? = null

    /** Back in the drawer: true when the drawer consumed it (search text cleared, DESIGN 8). */
    var drawerBack: () -> Boolean = { false }
    var onStateChanged: ((State) -> Unit)? = null

    /**
     * Gestures (DESIGN 5, PLAN 10 T2): swipe up tracks the drawer when its action is the drawer; otherwise swipes up
     * and down on home are flicks that run [onFlick] on release (at least 48 dp, or a fling).
     */
    var swipeUpOpensDrawer = true
    var swipeUpEnabled = true
    var swipeDownEnabled = true
    var onFlick: ((up: Boolean) -> Unit)? = null
    private var flicking = false
    private var flickUp = false

    private var dragging = false
    private var dragStartY = 0f
    private var dragStartProgress = 0f
    private var velocity: VelocityTracker? = null
    private var animator: ValueAnimator? = null
    private var spring: SpringAnimation? = null
    private var layersOn = false
    private var backCallback: OnBackInvokedCallback? = null

    init {
        apply(0f)
    }

    // ---- public transitions ------------------------------------------------------------------------------------

    fun openDrawer(animate: Boolean = true) {
        if (!animate) jumpTo(1f) else animateTo(1f, Motion.DRAWER_OPEN_MS, Motion.EASE_OUT)
    }

    fun closeDrawer(animate: Boolean = true) {
        if (!animate) jumpTo(0f) else animateTo(0f, Motion.DRAWER_CLOSE_MS, Motion.EASE_IN)
    }

    /**
     * HOME intent (DESIGN 5): close whatever is open, then go to the default page. [alreadyOnHome]: the user pressed
     * Home while looking at the home screen (animate); otherwise they are returning from an app (no animation).
     */
    fun onHomeIntent(alreadyOnHome: Boolean) {
        if (state != State.HOME || progress > 0f || isSettling()) {
            closeDrawer(animate = alreadyOnHome)
            return
        }
        if (alreadyOnHome) workspace.snapToPage(defaultPage, animate = true)
    }

    /** Back below API 33. True when it closed something. */
    fun handleBack(): Boolean {
        if (state == State.HOME && progress == 0f) return false
        if (!drawerBack()) closeDrawer()
        return true
    }

    fun isSettling() = animator?.isRunning == true || spring?.isRunning == true

    // ---- touch -------------------------------------------------------------------------------------------------

    override fun onInterceptTouch(ev: MotionEvent): Boolean {
        trackVelocity(ev)
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            if (isSettling() && progress > 0f) {
                beginDrag(ev)   // catch the moving drawer
                return true
            }
            return false
        }
        if (dragging || flicking) return true
        if (shouldStartDrag()) {
            beginDrag(ev)
            return true
        }
        if (shouldStartFlick()) {
            beginFlick()
            return true
        }
        return false
    }

    private fun shouldStartFlick(): Boolean {
        if (state != State.HOME || progress != 0f || drawerBlocked() || onFlick == null) return false
        return when (dragLayer.router.decision) {
            GestureRouter.Decision.UP -> !swipeUpOpensDrawer && swipeUpEnabled
            GestureRouter.Decision.DOWN -> swipeDownEnabled
            else -> false
        }
    }

    private fun beginFlick() {
        flicking = true
        flickUp = dragLayer.router.decision == GestureRouter.Decision.UP
    }

    private fun endFlick(ev: MotionEvent, cancelled: Boolean) {
        flicking = false
        if (cancelled) return
        val vt = velocity
        vt?.computeCurrentVelocity(1000)
        val vy = vt?.yVelocity ?: 0f
        val dy = ev.y - dragLayer.router.downY
        val fling = dragLayer.dp(Motion.DRAWER_FLING_DP_S)
        val far = dragLayer.dp(48f)
        val done = if (flickUp) dy < -far || vy < -fling else dy > far || vy > fling
        if (done) onFlick?.invoke(flickUp)
    }

    override fun onTouch(ev: MotionEvent): Boolean {
        trackVelocity(ev)
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> return true
            MotionEvent.ACTION_MOVE -> {
                if (!dragging && !flicking) {
                    if (shouldStartDrag()) beginDrag(ev) else if (shouldStartFlick()) beginFlick()
                }
                if (dragging) setProgress((dragStartProgress + (dragStartY - ev.y) / dragRange()).coerceIn(0f, 1f))
            }
            MotionEvent.ACTION_UP -> if (dragging) {
                endDrag(cancelled = false)
            } else if (flicking) {
                endFlick(ev, cancelled = false)
            } else if (dragLayer.router.decision == GestureRouter.Decision.NONE) {
                onTapOutside?.invoke()
            }
            MotionEvent.ACTION_CANCEL -> if (dragging) endDrag(cancelled = true) else if (flicking) endFlick(ev, cancelled = true)
        }
        return true
    }

    private fun shouldStartDrag(): Boolean {
        val d = dragLayer.router.decision
        return when (state) {
            State.HOME -> d == GestureRouter.Decision.UP && swipeUpOpensDrawer && progress == 0f && !drawerBlocked()
            State.DRAWER -> d == GestureRouter.Decision.DOWN && !drawer.canScrollUp()
        }
    }

    private fun dragRange() = (dragLayer.height * Motion.DRAWER_DRAG_FRACTION).coerceAtLeast(1f)

    private fun beginDrag(ev: MotionEvent) {
        stopSettling()
        dragging = true
        dragStartY = ev.y
        dragStartProgress = progress
        setLayers(true)
    }

    private fun endDrag(cancelled: Boolean) {
        dragging = false
        val vt = velocity
        vt?.computeCurrentVelocity(1000)
        val vy = vt?.yVelocity ?: 0f
        val fling = dragLayer.dp(Motion.DRAWER_FLING_DP_S)
        val opening = dragStartProgress < 0.5f
        val target = when {
            cancelled -> if (opening) 0f else 1f
            vy < -fling -> 1f
            vy > fling -> 0f
            opening -> if (progress > Motion.DRAWER_COMMIT_PROGRESS) 1f else 0f
            else -> if (progress < 1f - Motion.DRAWER_COMMIT_PROGRESS) 0f else 1f
        }
        settle(target, -vy / dragRange())
    }

    private fun trackVelocity(ev: MotionEvent) {
        if (ev.actionMasked == MotionEvent.ACTION_DOWN) {
            velocity?.recycle()
            velocity = VelocityTracker.obtain()
        }
        velocity?.addMovement(ev)
    }

    // ---- animation ---------------------------------------------------------------------------------------------

    private fun reduced() = Compat.reducedMotion(activity)

    private fun settle(target: Float, velocityPerSecond: Float) {
        stopSettling()
        if (reduced()) {
            animateTo(target, Motion.REDUCED_MS, LinearInterpolator())
            return
        }
        setLayers(true)
        val holder = FloatValueHolder(progress)
        spring = SpringAnimation(holder).apply {
            spring = SpringForce(target).apply {
                stiffness = Motion.SETTLE_STIFFNESS
                dampingRatio = Motion.SETTLE_DAMPING
            }
            setStartVelocity(velocityPerSecond)
            setMinimumVisibleChange(0.002f)
            addUpdateListener { _, value, _ -> setProgress(value.coerceIn(0f, 1f)) }
            addEndListener { _, canceled, _, _ -> if (!canceled) onSettled(target) }
            start()
        }
    }

    private fun animateTo(target: Float, durationMs: Long, easing: TimeInterpolator) {
        stopSettling()
        if (progress == target) {
            onSettled(target)
            return
        }
        setLayers(true)
        val reduced = reduced()
        animator = ValueAnimator.ofFloat(progress, target).apply {
            duration = if (reduced) min(durationMs, Motion.REDUCED_MS) else durationMs
            interpolator = if (reduced) LinearInterpolator() else easing
            addUpdateListener { setProgress(it.animatedValue as Float) }
            addListener(object : AnimatorListenerAdapter() {
                private var canceled = false
                override fun onAnimationCancel(animation: Animator) { canceled = true }
                override fun onAnimationEnd(animation: Animator) { if (!canceled) onSettled(target) }
            })
            start()
        }
    }

    private fun jumpTo(target: Float) {
        stopSettling()
        setProgress(target)
        onSettled(target)
    }

    private fun stopSettling() {
        animator?.cancel()
        animator = null
        spring?.cancel()
        spring = null
    }

    private fun onSettled(target: Float) {
        setLayers(false)
        val before = state
        state = if (target >= 1f) State.DRAWER else State.HOME
        if (state == State.HOME) drawer.scrollToTop()
        updateBackCallback()
        if (before != state) onStateChanged?.invoke(state)
    }

    private fun setProgress(p: Float) {
        progress = p
        apply(p)
    }

    /** The choreography of DESIGN 4 "Drawer open by drag". */
    private fun apply(p: Float) {
        val homeAlpha = 1f - min(1f, p / Motion.WORKSPACE_FADE_OUT_END)
        val scale = 1f - (1f - Motion.WORKSPACE_MIN_SCALE) * p
        home.scaleX = scale
        home.scaleY = scale
        home.alpha = homeAlpha
        home.visibility = if (homeAlpha <= 0f) View.INVISIBLE else View.VISIBLE
        drawer.translationY = Motion.DRAWER_RISE_FRACTION * dragLayer.height * (1f - p)
        drawer.alpha = min(1f, p / Motion.DRAWER_FADE_IN_END)
        drawer.visibility = if (p <= 0f) View.INVISIBLE else View.VISIBLE
        scrim.alpha = p
        scrim.visibility = if (p <= 0f) View.INVISIBLE else View.VISIBLE
        onProgress(p)
    }

    /** Hardware layers while the transition runs: alpha and scale then cost a texture draw, not a re-render. */
    private fun setLayers(on: Boolean) {
        if (on == layersOn) return
        layersOn = on
        val type = if (on) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE
        home.setLayerType(type, null)
        drawer.setLayerType(type, null)
    }

    // ---- back --------------------------------------------------------------------------------------------------

    private fun updateBackCallback() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val dispatcher = activity.onBackInvokedDispatcher
        val needed = state != State.HOME
        if (needed && backCallback == null) {
            val cb = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) animatedBack() else simpleBack()
            backCallback = cb
            dispatcher.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, cb)
        } else if (!needed && backCallback != null) {
            dispatcher.unregisterOnBackInvokedCallback(backCallback!!)
            backCallback = null
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private fun simpleBack() = OnBackInvokedCallback { if (!drawerBack()) closeDrawer() }

    /** Predictive back (API 34+): the gesture scrubs the drawer down to 60% open; release closes it. */
    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun animatedBack(): OnBackInvokedCallback = object : OnBackAnimationCallback {
        override fun onBackStarted(backEvent: BackEvent) {
            stopSettling()
            setLayers(true)
        }

        override fun onBackProgressed(backEvent: BackEvent) {
            setProgress(1f - 0.4f * backEvent.progress)
        }

        override fun onBackCancelled() = openDrawer()

        override fun onBackInvoked() {
            if (drawerBack()) openDrawer() else closeDrawer()
        }
    }
}
