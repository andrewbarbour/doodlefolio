package com.boox.day.compat

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.Context
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import android.widget.FrameLayout
import androidx.compose.ui.platform.AbstractComposeView
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.boox.day.data.datastore.GlobalAppSettings

/**
 * "Pen only" (Dec 2026, LCD tablets): finger touches are ignored everywhere in the app, so a hand
 * resting on the screen can't press buttons or close a popup. The keyboard is the system's own
 * window and keeps working with fingers.
 *
 * It only starts once the pen has touched the screen since the app started, so a tablet whose pen
 * is lost is never locked out: restart the app and fingers work until the pen is used.
 *
 * Three places see touches:
 * - the main window: [MainActivity.dispatchTouchEvent] runs [Filter];
 * - Compose popups (the task card, menus): [windowManager] puts each one in a [Frame] that filters;
 * - dialogs: their window's callback is wrapped once they show ([hookDialogs]).
 */
object PenOnlyTouch {

    @Volatile private var stylusSeen = false

    /** The setting, whether or not the pen has been seen yet. */
    val wanted: Boolean get() = GlobalAppSettings.current.penOnlyTouch

    val on: Boolean get() = stylusSeen && wanted

    fun noteEvent(e: MotionEvent) {
        if (stylusSeen) return
        for (i in 0 until e.pointerCount) if (isPen(e.getToolType(i))) { stylusSeen = true; return }
    }

    private fun isPen(tool: Int) = tool == MotionEvent.TOOL_TYPE_STYLUS || tool == MotionEvent.TOOL_TYPE_ERASER

    private fun allowed(tool: Int) = tool != MotionEvent.TOOL_TYPE_FINGER

    // ── Settings stay usable by finger (15 Dec 2026) ──
    // The gear takes fingers; once it is tapped, every popup and dialog that opens (its menu, the
    // dialogs the menu opens, theirs) takes fingers too, until all of them have closed.

    /** The gear's area in the main window, or null when it isn't on screen. */
    @Volatile var gearBounds: android.graphics.RectF? = null

    /** The selected text box (with its corners) in the main window: a finger may move it too (18 Dec 2026). */
    @Volatile var textBoxBounds: android.graphics.RectF? = null

    /** The open document's page, on the screen: two fingers move and zoom it, one does nothing (Dec 2026). */
    @Volatile var documentPage: android.graphics.RectF? = null

    /** The open document's Home and Documents buttons, on the screen: a finger may press them too (Dec 2026). */
    @Volatile var documentExit: android.graphics.RectF? = null

    /** The app's own keyboard, on the screen: fingers type on it, as on the system's (28 Dec 2026). */
    @Volatile var cardKeyboard: android.graphics.RectF? = null

    private var settingsSession = false
    private val sessionWindows = ArrayList<java.lang.ref.WeakReference<View>>()

    /** The gear was tapped: what opens from here on is part of settings. */
    fun startSettings() { settingsSession = true }

    private fun settingsOpen() = settingsSession

    private fun sessionWindowShowing(): Boolean {
        sessionWindows.removeAll { it.get()?.isAttachedToWindow != true }
        return sessionWindows.isNotEmpty()
    }

    /** The main window's exemption: a touch on the gear or the selected text box. A touch elsewhere with no settings window left ends the session. */
    fun mainWindowExempt(e: MotionEvent): Boolean {
        val gear = gearBounds
        if (gear != null && gear.contains(e.x, e.y)) return true
        if (textBoxBounds?.contains(e.x, e.y) == true) return true
        if (e.actionMasked == MotionEvent.ACTION_DOWN && settingsSession && !sessionWindowShowing()) settingsSession = false
        return false
    }

    /**
     * Turns one window's touch stream into the same stream without finger pointers. Returns the
     * event itself, a new event (the caller recycles it) or null (nothing to deliver).
     */
    class Filter(private val exempt: (MotionEvent) -> Boolean = { false }) {
        private var delivering = false
        private var downTime = 0L
        private var passAll = false

        fun filter(e: MotionEvent): MotionEvent? {
            noteEvent(e)
            val am = e.actionMasked
            if (on && (am == MotionEvent.ACTION_DOWN || am == MotionEvent.ACTION_OUTSIDE)) passAll = exempt(e)
            if (!on || passAll) {
                when (am) {
                    MotionEvent.ACTION_DOWN -> delivering = true
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> delivering = false
                }
                return e
            }
            // A touch outside a popup that watches for them (it closes the popup): only the pen's counts
            if (am == MotionEvent.ACTION_OUTSIDE) {
                return if ((0 until e.pointerCount).any { allowed(e.getToolType(it)) }) e else null
            }
            if (am !in TOUCH_ACTIONS) return e
            val keep = (0 until e.pointerCount).filter { allowed(e.getToolType(it)) }
            val ai = e.actionIndex

            if (keep.size == e.pointerCount) {
                return when (am) {
                    MotionEvent.ACTION_DOWN -> { delivering = true; downTime = e.downTime; e }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (delivering) { delivering = false; e } else null
                    else -> if (delivering) e else null
                }
            }

            return when (am) {
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> when {
                    ai !in keep -> null
                    !delivering -> { delivering = true; downTime = e.eventTime; build(e, listOf(ai), MotionEvent.ACTION_DOWN) }
                    else -> build(e, keep, MotionEvent.ACTION_POINTER_DOWN or (keep.indexOf(ai) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> when {
                    ai !in keep || !delivering -> null
                    keep.size == 1 -> { delivering = false; build(e, keep, MotionEvent.ACTION_UP) }
                    else -> build(e, keep, MotionEvent.ACTION_POINTER_UP or (keep.indexOf(ai) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT))
                }
                MotionEvent.ACTION_MOVE -> if (!delivering || keep.isEmpty()) null else build(e, keep, MotionEvent.ACTION_MOVE, history = true)
                MotionEvent.ACTION_CANCEL -> when {
                    !delivering -> null
                    keep.isEmpty() -> { delivering = false; MotionEvent.obtain(e).also { it.action = MotionEvent.ACTION_CANCEL } }
                    else -> { delivering = false; build(e, keep, MotionEvent.ACTION_CANCEL) }
                }
                else -> e
            }
        }

        /** [e] with only the pointers at [idx]: same screen position (raw) and window position. */
        private fun build(e: MotionEvent, idx: List<Int>, action: Int, history: Boolean = false): MotionEvent {
            val n = idx.size
            val dx = e.rawX - e.getX(0)
            val dy = e.rawY - e.getY(0)
            val props = Array(n) { MotionEvent.PointerProperties().also { p -> e.getPointerProperties(idx[it], p) } }
            fun coords(h: Int): Array<MotionEvent.PointerCoords> = Array(n) {
                MotionEvent.PointerCoords().also { c ->
                    if (h < 0) e.getPointerCoords(idx[it], c) else e.getHistoricalPointerCoords(idx[it], h, c)
                    c.x += dx
                    c.y += dy
                }
            }
            val hs = if (history) e.historySize else 0
            val out = MotionEvent.obtain(
                downTime, if (hs > 0) e.getHistoricalEventTime(0) else e.eventTime, action, n, props,
                coords(if (hs > 0) 0 else -1), e.metaState, e.buttonState, e.xPrecision, e.yPrecision,
                e.deviceId, e.edgeFlags, e.source, e.flags
            )
            for (h in 1 until hs) out.addBatch(e.getHistoricalEventTime(h), coords(h), e.metaState)
            if (hs > 0) out.addBatch(e.eventTime, coords(-1), e.metaState)
            out.offsetLocation(-dx, -dy)
            return out
        }

        private companion object {
            val TOUCH_ACTIONS = setOf(
                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_CANCEL,
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP
            )
        }
    }

    // ── Compose popups ──

    /**
     * The window manager handed to popups while the setting is on. Never to a dialog: its window
     * needs the system's own (it casts it), so a dialog asking gets [base].
     */
    fun windowManager(base: WindowManager): WindowManager {
        if (!wanted) return base
        if (Throwable().stackTrace.any { it.className == "android.app.Dialog" || it.className == "android.view.Window" }) return base
        return Manager(base)
    }

    private class Manager(private val base: WindowManager) : WindowManager by base {
        private val frames = HashMap<View, Frame>()

        override fun addView(view: View, params: ViewGroup.LayoutParams) {
            if (view !is AbstractComposeView || frames.containsKey(view)) return base.addView(view, params)
            val frame = Frame(view.context, view, settingsOpen())
            if (frame.exempt) sessionWindows += java.lang.ref.WeakReference(frame)
            frame.addView(view, FrameLayout.LayoutParams(childSize(params.width), childSize(params.height)))
            frames[view] = frame
            base.addView(frame, params)
            frame.post { hookDialogs() }
        }

        override fun updateViewLayout(view: View, params: ViewGroup.LayoutParams) =
            base.updateViewLayout(frames[view] ?: view, params)

        override fun removeView(view: View) {
            val frame = frames.remove(view) ?: return base.removeView(view)
            base.removeView(frame)
            frame.removeAllViews()
        }

        override fun removeViewImmediate(view: View) {
            val frame = frames.remove(view) ?: return base.removeViewImmediate(view)
            base.removeViewImmediate(frame)
            frame.removeAllViews()
        }

        private fun childSize(size: Int) =
            if (size == ViewGroup.LayoutParams.MATCH_PARENT) ViewGroup.LayoutParams.MATCH_PARENT else ViewGroup.LayoutParams.WRAP_CONTENT
    }

    /** A popup's window root: every touch goes to the popup (outside touches too) without fingers. */
    @SuppressLint("ViewConstructor")
    private class Frame(context: Context, private val content: View, val exempt: Boolean) : FrameLayout(context) {
        private val filter = Filter { exempt || documentPage?.contains(it.rawX, it.rawY) == true || documentExit?.contains(it.rawX, it.rawY) == true ||
            cardKeyboard?.contains(it.rawX, it.rawY) == true }

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val e = filter.filter(ev) ?: return true
            try {
                return content.dispatchTouchEvent(e)
            } finally {
                if (e !== ev) e.recycle()
            }
        }

        override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
            super.onWindowFocusChanged(hasWindowFocus)
            if (!hasWindowFocus) post { hookDialogs() }
        }
    }

    // ── Dialogs ──

    /** Wraps the touch handling of every dialog window that is showing. Called when a window loses focus. */
    fun hookDialogs() {
        if (!wanted || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        val roots = runCatching { WindowInspector.getGlobalWindowViews() }.getOrNull() ?: return
        for (root in roots) {
            val window = (root.findViewTreeLifecycleOwner() as? Dialog)?.window ?: continue
            val callback = window.callback ?: continue
            if (callback is DialogCallback) continue
            val exempt = settingsOpen()
            if (exempt) sessionWindows += java.lang.ref.WeakReference(root)
            window.callback = DialogCallback(callback, exempt)
        }
    }

    private class DialogCallback(private val base: Window.Callback, exempt: Boolean) : Window.Callback by base {
        private val filter = Filter { exempt }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            val e = filter.filter(event) ?: return true
            try {
                return base.dispatchTouchEvent(e)
            } finally {
                if (e !== event) e.recycle()
            }
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            base.onWindowFocusChanged(hasFocus)
            if (!hasFocus) hookDialogs()
        }
    }
}
