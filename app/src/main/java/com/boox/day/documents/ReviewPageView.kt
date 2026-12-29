package com.boox.day.documents

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import androidx.compose.ui.geometry.Offset
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.StrokePoint
import com.boox.day.data.db.TextAnnotation
import com.boox.day.data.model.SimplePointF
import com.boox.day.editor.drawing.drawStroke
import com.boox.day.editor.drawing.highlighterInk
import com.boox.day.editor.state.ONE_FINGER_TOUCH_TAP_TIME
import com.boox.day.editor.state.PAN_PEN_GUARD_MS
import com.boox.day.editor.state.PanAxis
import com.boox.day.editor.state.SWIPE_THRESHOLD
import com.boox.day.editor.state.TAP_MOVEMENT_TOLERANCE
import com.boox.day.editor.state.constrain
import com.boox.day.editor.state.isTwoFingerPan
import com.boox.day.editor.state.panAxis
import com.boox.day.editor.state.panStartPx
import com.boox.day.editor.tools.NibUse
import com.boox.day.editor.tools.writtenWith
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PreciseEraser
import java.util.Date
import java.util.UUID
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

enum class ReviewTool(val label: String) {
    PEN("Pen"), TEXT("Highlight text"), COMMENT("Comment"), ERASER("Eraser"), LASSO("Lasso")
}

/** A tool's colour and its width in page units. */
data class MarkStyle(val color: Int, val width: Float, val nib: NibUse? = null)

/**
 * One PDF page to write on (Dec 2026). The pen uses the tool in hand. Fingers follow the Memos page's
 * rules: two moving together move the page (apart, they zoom it), one swipes to turn a page that fits
 * or taps a comment. A finger never draws, and a hand resting next to the pen does nothing.
 * A comment held for a moment is picked up and dragged somewhere else, whatever the tool.
 *
 * The page and its saved marks are drawn once into [content], as big as the view; while the pen is
 * down only the new line is drawn over it, so writing stays quick however full the page is.
 */
@SuppressLint("ViewConstructor")
class ReviewPageView(context: Context, private val events: Events) : View(context) {
    interface Events {
        fun onEdit(removed: Marks, added: Marks)
        /** The pen dragged over text from (ax, ay) to (bx, by); [done]: it was lifted. */
        fun onTextDrag(ax: Float, ay: Float, bx: Float, by: Float, done: Boolean)
        fun onCommentAt(x: Float, y: Float)
        fun onOpenNote(note: TextAnnotation)
        /** A comment was held and let go where it was: it can be moved, but wasn't. */
        fun onCommentHeld()
        fun onSelection(marks: Marks)
        fun onTurn(by: Int)
        /** Where the page is now: a mark at y is drawn at y * [scale] + [top], in this view's pixels. */
        fun onPlace(scale: Float, top: Float)
        /** The page needs its part [clip] (pixels), with the whole page [width] pixels wide. */
        fun onNeedPicture(width: Float, clip: Rect, whole: Boolean)
    }

    private val density = resources.displayMetrics.density
    private val panStart = panStartPx()
    private fun dp(v: Float) = v * density

    var tool = ReviewTool.PEN
        set(value) {
            if (field != value) { field = value; select(Marks()) }
        }
    /** The drawing tool [ReviewTool.PEN] draws with, and its look. */
    var inkPen = Pen.BALLPEN
    var style = MarkStyle(Color.BLACK, 5f)

    /** Lines of text under the pen, not saved yet. */
    var textPreview: List<List<Float>> = emptyList()
        set(value) { field = value; invalidate() }
    var previewColor = Color.YELLOW

    private var marks = Marks()
    private var pageHeight = 0f
    private var base: Bitmap? = null
    private var baseWidth = 0f
    private var detail: Bitmap? = null
    private val detailOnPage = RectF()

    // Screen = page * scale + (panX, panY)
    private var scale = 1f
    private var panX = 0f
    private var panY = 0f

    private var content: Bitmap? = null
    private var contentScale = 1f
    private var contentX = 0f
    private var contentY = 0f

    private var selection = Marks()
    private val selectionBox = RectF()
    private var moveX = 0f
    private var moveY = 0f
    private var resize = 1f

    // ── What to show ──

    /** Shows a page: its size first, then its picture when it comes ([picture]). */
    fun show(height: Float, onPage: Marks) {
        pageHeight = height
        marks = onPage
        base = null; baseWidth = 0f; detail = null
        textPreview = emptyList()
        selection = Marks()
        letGo()
        pen = null
        if (width > 0) fitPage()
    }

    fun setMarks(value: Marks) {
        letGo()
        marks = value
        select(Marks())
        compose()
    }

    fun picture(bitmap: Bitmap, pageWidth: Float, clip: Rect, whole: Boolean) {
        if (whole) {
            base = bitmap; baseWidth = pageWidth
        } else {
            if (abs(pageWidth - pageWidthPx()) > 1f) return // zoomed again since: another is coming
            detail = bitmap
            val k = ReviewStore.PAGE_WIDTH / pageWidth
            detailOnPage.set(clip.left * k, clip.top * k, clip.right * k, clip.bottom * k)
        }
        compose()
    }

    private fun pageWidthPx() = ReviewStore.PAGE_WIDTH * scale
    private fun wholeScale() = min(width / ReviewStore.PAGE_WIDTH, height / pageHeight)
    private fun fitScale(w: Int, h: Int) = if (w > h) w / ReviewStore.PAGE_WIDTH else min(w / ReviewStore.PAGE_WIDTH, h / pageHeight)

    /** The whole page upright; the full width on its side, where a whole page would be too small to read. */
    private fun fitPage() {
        if (pageHeight <= 0f || width == 0 || height == 0) return
        scale = fitScale(width, height)
        panX = 0f; panY = 0f
        clampPan()
        // The whole page first, at a size that fits in memory however long the page is; sharper where it is seen
        val w = min(pageWidthPx(), sqrt(MAX_PICTURE * ReviewStore.PAGE_WIDTH / pageHeight))
        baseWidth = 0f; detail = null
        events.onNeedPicture(w, Rect(0, 0, w.toInt(), (w * pageHeight / ReviewStore.PAGE_WIDTH).toInt()), true)
        if (w < pageWidthPx() * 0.98f) askForPicture()
        compose()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        content = null
        // Only the height changed (a system bar came or went): the page stays where it was
        if (w == oldw && oldh > 0 && pageHeight > 0f && baseWidth > 0f) {
            scale = scale.coerceAtLeast(wholeScale())
            clampPan()
            settle()
        } else if (h == oldh && oldw > 0 && pageHeight > 0f && baseWidth > 0f) {
            // The comments came or went beside the page: the same part of it stays in view, as far zoomed in
            val zoom = scale / fitScale(oldw, h)
            val middle = (oldw / 2f - panX) / scale
            val top = -panY / scale
            fitPage()
            scale = (scale * zoom).coerceIn(wholeScale(), wholeScale() * MAX_ZOOM)
            panX = w / 2f - middle * scale
            panY = -top * scale
            clampPan()
            settle()
        } else fitPage()
        post { shareBounds() }
    }

    /** Two fingers move the page even while the app only takes the pen: nothing else reaches its lower half. */
    private fun shareBounds() {
        if (!isAttachedToWindow) return
        val at = IntArray(2).also(::getLocationOnScreen)
        PenOnlyTouch.documentPage = RectF(at[0].toFloat(), at[1].toFloat(), (at[0] + width).toFloat(), (at[1] + height).toFloat())
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        letGo()
        PenOnlyTouch.documentPage = null
    }

    private fun clampPan() {
        val w = pageWidthPx()
        val h = pageHeight * scale
        panX = if (w <= width) (width - w) / 2f else panX.coerceIn(width - w, 0f)
        panY = if (h <= height) (height - h) / 2f else panY.coerceIn(height - h, 0f)
    }

    private fun askForPicture() {
        val w = pageWidthPx()
        val all = Rect(0, 0, w.toInt(), (pageHeight * scale).toInt())
        // The whole-page picture is sharp enough until the page is bigger than it
        if (baseWidth >= w * 0.98f) { detail = null; return }
        val seen = Rect((-panX).toInt(), (-panY).toInt(), (width - panX).toInt(), (height - panY).toInt())
        if (seen.intersect(all)) events.onNeedPicture(w, seen, false)
    }

    /** Draws the page and its marks, apart from the selected ones, into [content]. */
    private fun compose() {
        if (width == 0 || height == 0 || pageHeight <= 0f) return
        val bitmap = content ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { content = it }
        contentScale = scale; contentX = panX; contentY = panY
        events.onPlace(scale, panY)
        val canvas = Canvas(bitmap)
        canvas.drawColor(DESK)
        canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(scale, scale)
        val page = RectF(0f, 0f, ReviewStore.PAGE_WIDTH, pageHeight)
        canvas.clipRect(page)
        canvas.drawColor(Color.WHITE)
        base?.let { canvas.drawBitmap(it, null, page, picturePaint) }
        detail?.let { canvas.drawBitmap(it, null, detailOnPage, picturePaint) }
        val chosen = selection.strokes.mapTo(HashSet()) { it.id }
        marks.notes.filter { it.sourceType == ReviewStore.TEXT_HIGHLIGHT }.forEach { drawQuads(canvas, ReviewStore.quadsOf(it), it.backgroundColor) }
        marks.strokes.forEach { if (it.id !in chosen) drawStroke(canvas, it, Offset.Zero) }
        val chosenNotes = selection.notes.mapTo(HashSet()) { it.id }
        carry?.let { chosenNotes += it.note.id }
        marks.notes.forEach { if (it.sourceType == ReviewStore.COMMENT && it.id !in chosenNotes) drawComment(canvas, it.x, it.y) }
        canvas.restore()
        invalidate()
    }

    private fun drawQuads(canvas: Canvas, quads: List<List<Float>>, color: Int) {
        quadPaint.color = highlighterInk(color)
        for (q in quads) {
            path.rewind()
            path.moveTo(q[0], q[1]); path.lineTo(q[2], q[3]); path.lineTo(q[4], q[5]); path.lineTo(q[6], q[7]); path.close()
            canvas.drawPath(path, quadPaint)
        }
    }

    /** A speech bubble, the same size on screen at every zoom; [size] times as big while it is carried. */
    private fun drawComment(canvas: Canvas, x: Float, y: Float, size: Float = 1f) {
        val r = dp(COMMENT_DP) / 2f / scale * size
        val box = RectF(x - r, y - r, x + r, y + r * 0.6f)
        path.rewind()
        path.moveTo(x - r * 0.5f, y + r * 0.5f); path.lineTo(x - r * 0.5f, y + r); path.lineTo(x + r * 0.1f, y + r * 0.5f); path.close()
        fill.color = Color.BLACK
        canvas.drawPath(path, fill)
        canvas.drawRoundRect(box, r * 0.3f, r * 0.3f, fill)
        box.inset(r * 0.14f, r * 0.14f)
        fill.color = COMMENT_FILL
        canvas.drawRoundRect(box, r * 0.2f, r * 0.2f, fill)
        fill.color = Color.BLACK
        canvas.drawRect(x - r * 0.55f, y - r * 0.5f, x + r * 0.55f, y - r * 0.36f, fill)
        canvas.drawRect(x - r * 0.55f, y - r * 0.12f, x + r * 0.3f, y + r * 0.02f, fill)
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(DESK)
        val picture = content ?: return
        if (scale == contentScale && panX == contentX && panY == contentY) {
            canvas.drawBitmap(picture, 0f, 0f, null)
        } else {
            // Moving: the last picture follows the fingers, and is drawn again when they lift
            val k = scale / contentScale
            transform.setScale(k, k)
            transform.postTranslate(panX - contentX * k, panY - contentY * k)
            canvas.drawBitmap(picture, transform, picturePaint)
        }
        canvas.save()
        canvas.translate(panX, panY)
        canvas.scale(scale, scale)
        if (textPreview.isNotEmpty()) drawQuads(canvas, textPreview, previewColor)
        drawSelection(canvas)
        val carried = carry
        if (carried != null) drawComment(canvas, carried.x, carried.y, CARRIED_SIZE)
        else pen?.let { drawPen(canvas, it) }
        canvas.restore()
    }

    private fun drawSelection(canvas: Canvas) {
        if (selection.isEmpty) return
        canvas.save()
        canvas.translate(moveX, moveY)
        canvas.scale(resize, resize, selectionBox.left, selectionBox.top)
        selection.strokes.forEach { drawStroke(canvas, it, Offset.Zero, live = true) }
        canvas.restore()
        selection.notes.filter { it.sourceType == ReviewStore.COMMENT }.forEach {
            drawComment(canvas, (it.x - selectionBox.left) * resize + selectionBox.left + moveX, (it.y - selectionBox.top) * resize + selectionBox.top + moveY)
        }
        val box = movedBox()
        dashes.strokeWidth = dp(1.5f) / scale
        dashes.pathEffect = DashPathEffect(floatArrayOf(dp(6f) / scale, dp(4f) / scale), 0f)
        canvas.drawRect(box, dashes)
        if (selection.strokes.isNotEmpty()) {
            fill.color = Color.BLACK
            canvas.drawCircle(box.right, box.bottom, dp(7f) / scale, fill)
        }
    }

    private fun movedBox() = RectF(
        selectionBox.left + moveX, selectionBox.top + moveY,
        selectionBox.left + moveX + selectionBox.width() * resize, selectionBox.top + moveY + selectionBox.height() * resize
    )

    private fun drawPen(canvas: Canvas, pen: PenDown) {
        when (pen.tool) {
            ReviewTool.PEN -> pen.stroke()?.let { drawStroke(canvas, it, Offset.Zero, live = true) }
            ReviewTool.ERASER, ReviewTool.LASSO -> {
                if (pen.grab != Grab.NONE) return
                path.rewind()
                pen.points.forEachIndexed { i, p -> if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y) }
                if (pen.tool == ReviewTool.ERASER) {
                    trail.strokeWidth = eraserRadius() * 2f
                    canvas.drawPath(path, trail)
                } else {
                    dashes.strokeWidth = dp(1.5f) / scale
                    dashes.pathEffect = DashPathEffect(floatArrayOf(dp(6f) / scale, dp(4f) / scale), 0f)
                    canvas.drawPath(path, dashes)
                }
            }
            else -> Unit
        }
    }

    // ── Moving a comment ──
    // Held for a moment, a comment comes off the page and follows the pen (or the finger) until it lifts.

    private class Carry(val note: TextAnnotation, val fromX: Float, val fromY: Float) {
        var x = note.x
        var y = note.y
    }

    private var carry: Carry? = null
    private val holding = Handler(Looper.getMainLooper())

    /** Whatever is under ([screenX], [screenY]) is picked up if the touch stays there. */
    private fun awaitHold(screenX: Float, screenY: Float) {
        val x = (screenX - panX) / scale
        val y = (screenY - panY) / scale
        val note = commentAt(x, y) ?: return
        holding.postDelayed({
            select(Marks())
            textPreview = emptyList()
            carry = Carry(note, x, y)
            performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            compose()
        }, ViewConfiguration.getLongPressTimeout().toLong())
    }

    private fun stopHold() = holding.removeCallbacksAndMessages(null)

    private fun carryTo(now: Carry, screenX: Float, screenY: Float) {
        now.x = (now.note.x + (screenX - panX) / scale - now.fromX).coerceIn(0f, ReviewStore.PAGE_WIDTH)
        now.y = (now.note.y + (screenY - panY) / scale - now.fromY).coerceIn(0f, pageHeight)
        invalidate()
    }

    /** The touch lifted: the comment stays where it is now. A shaky hold doesn't count as a move. */
    private fun putDown(now: Carry) {
        carry = null
        textPreview = emptyList()
        val note = now.note
        if (hypot(now.x - note.x, now.y - note.y) < dp(4f) / scale) {
            compose()
            events.onCommentHeld()
            return
        }
        val removed = Marks(notes = listOf(note))
        val added = Marks(notes = listOf(note.copy(x = now.x, y = now.y, updatedAt = Date())))
        marks = marks.changed(removed, added)
        compose()
        events.onEdit(removed, added)
    }

    /** No hold and no move: a comment in the air goes back, and its touch does nothing more. */
    private fun letGo() {
        stopHold()
        if (carry == null) return
        carry = null
        pen = null
        finger = null
        fingersSpent = true
        compose()
    }

    // ── Pen ──

    private enum class Grab { NONE, MOVE, RESIZE }

    private inner class PenDown(val tool: ReviewTool, val pointerId: Int, val grab: Grab, private val time: Long) {
        val points = ArrayList<StrokePoint>()
        private var built: Stroke? = null

        fun add(screenX: Float, screenY: Float, pressure: Float, at: Long) {
            val x = ((screenX - panX) / scale).coerceIn(0f, ReviewStore.PAGE_WIDTH)
            val y = ((screenY - panY) / scale).coerceIn(0f, pageHeight)
            points.lastOrNull()?.let { if (it.x == x && it.y == y) return }
            points += StrokePoint(x, y, (pressure.coerceIn(0f, 1f) * MAX_PRESSURE).coerceAtLeast(1f), dt = (at - time).coerceIn(0, 65535).toInt().toUShort())
            built = null
        }

        fun stroke(): Stroke? = built ?: if (points.isEmpty()) null else strokeOf(
            points.toList(), inkPen, style, scale
        ).also { built = it }
    }

    private var pen: PenDown? = null

    private fun eraserRadius() = dp(9f) / scale

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (pageHeight <= 0f) return true
        val i = e.actionIndex
        if (e.actionMasked == MotionEvent.ACTION_DOWN) {
            // Everything has lifted, even if an end was never reported
            if (pen != null) cancelPen(e.eventTime)
            letGo()
            finger = null
            fingersSpent = false
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pen != null) return true
                if (isPen(e.getToolType(i))) {
                    dropFingers() // a palm that landed before the pen
                    penDown(e, i)
                } else fingerDown(e, i)
            }
            MotionEvent.ACTION_MOVE -> pen?.let { penMove(e, it) } ?: fingerMove(e)
            MotionEvent.ACTION_POINTER_UP, MotionEvent.ACTION_UP -> {
                val down = pen
                if (down != null) {
                    if (e.getPointerId(i) == down.pointerId) {
                        // The system took the contact back: no line, as on the Memos page
                        if (e.flags and MotionEvent.FLAG_CANCELED != 0) cancelPen(e.eventTime) else penUp(e, i, down)
                    }
                } else fingerUp(e, i, last = e.actionMasked == MotionEvent.ACTION_UP)
            }
            MotionEvent.ACTION_CANCEL -> {
                if (pen != null) cancelPen(e.eventTime)
                dropFingers()
            }
        }
        return true
    }

    private fun cancelPen(at: Long) {
        letGo()
        pen = null
        penLiftedAt = at
        moveX = 0f; moveY = 0f; resize = 1f
        textPreview = emptyList()
        invalidate()
    }

    private fun isPen(type: Int) = type == MotionEvent.TOOL_TYPE_STYLUS || type == MotionEvent.TOOL_TYPE_ERASER

    private fun penDown(e: MotionEvent, i: Int) {
        requestUnbufferedDispatch(e)
        val x = (e.getX(i) - panX) / scale
        val y = (e.getY(i) - panY) / scale
        val erase = e.getToolType(i) == MotionEvent.TOOL_TYPE_ERASER ||
            e.buttonState and MotionEvent.BUTTON_STYLUS_PRIMARY != 0
        val using = if (erase) ReviewTool.ERASER else tool
        val grab = if (using == ReviewTool.LASSO) grabAt(x, y) else Grab.NONE
        if (grab == Grab.NONE && !selection.isEmpty) select(Marks())
        pen = PenDown(using, e.getPointerId(i), grab, e.eventTime).also { it.add(e.getX(i), e.getY(i), e.getPressure(i), e.eventTime) }
        if (grab == Grab.NONE && using != ReviewTool.ERASER) awaitHold(e.getX(i), e.getY(i))
        invalidate()
    }

    private fun grabAt(x: Float, y: Float): Grab {
        if (selection.isEmpty) return Grab.NONE
        val near = dp(22f) / scale
        return when {
            selection.strokes.isNotEmpty() && hypot(x - selectionBox.right, y - selectionBox.bottom) < near -> Grab.RESIZE
            selectionBox.contains(x, y) -> Grab.MOVE
            else -> Grab.NONE
        }
    }

    private fun penMove(e: MotionEvent, pen: PenDown) {
        val i = e.findPointerIndex(pen.pointerId)
        if (i < 0) return
        carry?.let { return carryTo(it, e.getX(i), e.getY(i)) }
        for (h in 0 until e.historySize) pen.add(e.getHistoricalX(i, h), e.getHistoricalY(i, h), e.getHistoricalPressure(i, h), e.getHistoricalEventTime(h))
        pen.add(e.getX(i), e.getY(i), e.getPressure(i), e.eventTime)
        val from = pen.points.first()
        val to = pen.points.last()
        if (!isTap(pen.points, dp(8f) / scale)) stopHold()
        when (pen.grab) {
            Grab.MOVE -> { moveX = to.x - from.x; moveY = to.y - from.y }
            Grab.RESIZE -> resize = resizeFor(to.x, to.y)
            Grab.NONE -> if (pen.tool == ReviewTool.TEXT) events.onTextDrag(from.x, from.y, to.x, to.y, done = false)
        }
        invalidate()
    }

    private fun resizeFor(x: Float, y: Float): Float {
        val was = hypot(selectionBox.width(), selectionBox.height())
        val now = hypot(max(x - selectionBox.left, 1f), max(y - selectionBox.top, 1f))
        return (now / was.coerceAtLeast(1f)).coerceIn(0.2f, 5f)
    }

    private fun penUp(e: MotionEvent, i: Int, pen: PenDown) {
        stopHold()
        carry?.let {
            carryTo(it, e.getX(i), e.getY(i))
            this.pen = null
            penLiftedAt = e.eventTime
            return putDown(it)
        }
        pen.add(e.getX(i), e.getY(i), e.getPressure(i).coerceAtLeast(0.01f), e.eventTime)
        this.pen = null
        penLiftedAt = e.eventTime
        val from = pen.points.first()
        val to = pen.points.last()
        val tapped = isTap(pen.points, dp(8f) / scale)
        when {
            pen.grab != Grab.NONE -> dropSelection()
            pen.tool == ReviewTool.PEN -> pen.stroke()?.let { stroke ->
                marks = marks.changed(Marks(), Marks(listOf(stroke)))
                addToContent(stroke)
                events.onEdit(Marks(), Marks(listOf(stroke)))
            }
            pen.tool == ReviewTool.ERASER -> erase(pen.points)
            pen.tool == ReviewTool.LASSO -> if (tapped) noteAt(from.x, from.y)?.let(events::onOpenNote) else select(inside(pen.points, marks))
            tapped -> {
                val note = noteAt(from.x, from.y)
                if (note != null) events.onOpenNote(note)
                else if (pen.tool == ReviewTool.COMMENT) events.onCommentAt(from.x, from.y)
            }
            pen.tool == ReviewTool.TEXT -> events.onTextDrag(from.x, from.y, to.x, to.y, done = true)
        }
        invalidate()
    }

    /** One more stroke on the picture, without drawing the rest again. */
    private fun addToContent(stroke: Stroke) {
        val bitmap = content ?: return
        val canvas = Canvas(bitmap)
        canvas.translate(panX, panY)
        canvas.scale(scale, scale)
        canvas.clipRect(0f, 0f, ReviewStore.PAGE_WIDTH, pageHeight)
        drawStroke(canvas, stroke, Offset.Zero)
    }

    private fun erase(points: List<StrokePoint>) {
        val (removed, added) = eraseMarks(marks, points, eraserRadius())
        if (removed.isEmpty) return
        marks = marks.changed(removed, added)
        compose()
        events.onEdit(removed, added)
    }

    private fun commentAt(x: Float, y: Float): TextAnnotation? {
        val near = dp(COMMENT_DP) * 0.7f / scale
        return marks.notes.lastOrNull { it.sourceType == ReviewStore.COMMENT && hypot(it.x - x, it.y - y) < near }
    }

    private fun noteAt(x: Float, y: Float): TextAnnotation? {
        return commentAt(x, y)
            ?: marks.notes.lastOrNull { note -> ReviewStore.quadsOf(note).any { q -> x in min(q[0], q[6])..max(q[2], q[4]) && y in min(q[1], q[3])..max(q[5], q[7]) } }
    }

    // ── Selection ──

    private fun select(chosen: Marks) {
        if (chosen.isEmpty && selection.isEmpty) return
        selection = chosen
        moveX = 0f; moveY = 0f; resize = 1f
        boundsOf(chosen, dp(COMMENT_DP) / 2f / scale)?.let { selectionBox.set(it) }
        compose()
        events.onSelection(chosen)
    }

    fun clearSelection() = select(Marks())

    private fun dropSelection() {
        val was = selection
        if (moveX == 0f && moveY == 0f && resize == 1f) return
        val now = transformed(was, selectionBox.left, selectionBox.top, moveX, moveY, resize)
        moveX = 0f; moveY = 0f; resize = 1f
        marks = marks.changed(was, now)
        events.onEdit(was, now)
        select(now)
    }

    // ── Fingers ──
    // The Memos page's rules (MemoPanGesture, EditorGestureReceiver), so a resting hand does the same
    // here as there: nothing.

    private enum class Moving { NOT_YET, PAN, ZOOM }

    private class Finger(val at: Long) {
        val landed = HashMap<Int, Offset>()
        var several = false
        var moving = Moving.NOT_YET
        var axis = PanAxis.Free
        var centre = Offset.Zero
        var spread = 0f
    }

    private var finger: Finger? = null

    /** The pen came down, or a gesture ended with a finger still down: these fingers do nothing more until all have lifted. */
    private var fingersSpent = false
    private var penLiftedAt = Long.MIN_VALUE / 2

    private fun penAtRest(at: Long) = pen == null && at - penLiftedAt >= PAN_PEN_GUARD_MS

    private fun measure(e: MotionEvent, now: Finger, without: Int = -1) {
        val used = (0 until e.pointerCount).filter { it != without }
        val x = used.map { e.getX(it) }.average().toFloat()
        val y = used.map { e.getY(it) }.average().toFloat()
        now.centre = Offset(x, y)
        now.spread = if (used.size < 2) 0f else used.map { hypot(e.getX(it) - x, e.getY(it) - y) }.average().toFloat()
    }

    private fun fingerDown(e: MotionEvent, i: Int) {
        // A second finger: the page is what moves
        if (finger != null) letGo()
        if (fingersSpent) return
        val now = finger ?: Finger(e.eventTime).also { finger = it }
        now.landed[e.getPointerId(i)] = Offset(e.getX(i), e.getY(i))
        now.several = now.landed.size > 1
        measure(e, now)
        // Where one finger may tap a comment, it may move it too
        if (!now.several && !PenOnlyTouch.on && penAtRest(e.eventTime)) awaitHold(e.getX(i), e.getY(i))
    }

    private fun fingerMove(e: MotionEvent) {
        val now = finger ?: return
        carry?.let { return carryTo(it, e.x, e.y) }
        if (now.landed.values.first().let { hypot(e.x - it.x, e.y - it.y) } >= TAP_MOVEMENT_TOLERANCE) stopHold()
        val from = now.centre
        val spread = now.spread
        measure(e, now)
        if (now.moving == Moving.NOT_YET) {
            startMoving(e, now)
            return
        }
        val delta = now.centre - from
        if (now.moving == Moving.ZOOM && spread > 0f && now.spread > 0f) {
            val next = (scale * now.spread / spread).coerceIn(wholeScale(), wholeScale() * MAX_ZOOM)
            panX = now.centre.x - (from.x - panX) * next / scale
            panY = now.centre.y - (from.y - panY) * next / scale
            scale = next
        } else movePage(now.axis.constrain(delta))
        clampPan()
        events.onPlace(scale, panY)
        invalidate()
    }

    /** Both fingers must have gone [panStartPx], with the pen at rest: together they move the page, apart they zoom it. */
    private fun startMoving(e: MotionEvent, now: Finger) {
        val travels = (0 until e.pointerCount).mapNotNull { p -> now.landed[e.getPointerId(p)]?.let { Offset(e.getX(p), e.getY(p)) - it } }
        if (travels.size != 2 || travels.any { it.getDistance() < panStart } || !penAtRest(e.eventTime)) return
        if (isTwoFingerPan(travels, panStart)) {
            val travel = (travels[0] + travels[1]) / 2f
            now.moving = Moving.PAN
            now.axis = panAxis(travel)
            movePage(now.axis.constrain(travel)) // the page catches up
            clampPan()
            events.onPlace(scale, panY)
            invalidate()
        } else now.moving = Moving.ZOOM
    }

    private fun movePage(by: Offset) { panX += by.x; panY += by.y }

    private fun dropFingers() {
        letGo()
        finger = null
        fingersSpent = true
        if (moved()) settle()
    }

    private fun fingerUp(e: MotionEvent, i: Int, last: Boolean) {
        val now = finger ?: return
        // The system took it back: it was a palm
        if (e.flags and MotionEvent.FLAG_CANCELED != 0) return dropFingers()
        stopHold()
        carry?.let {
            carryTo(it, e.getX(i), e.getY(i))
            finger = null
            return putDown(it)
        }
        if (!last) {
            if (now.moving == Moving.NOT_YET) dropFingers() else measure(e, now, without = i)
            return
        }
        finger = null
        if (moved()) settle()
        // One finger alone only taps and swipes, and with "Pen only" not even that
        if (now.several || now.moving != Moving.NOT_YET || PenOnlyTouch.on || !penAtRest(now.at)) return
        val start = now.landed[e.getPointerId(i)] ?: return
        val dx = e.getX(i) - start.x
        val dy = e.getY(i) - start.y
        if (hypot(dx, dy) < TAP_MOVEMENT_TOLERANCE) {
            if (e.eventTime - now.at < ONE_FINGER_TOUCH_TAP_TIME) noteAt((e.getX(i) - panX) / scale, (e.getY(i) - panY) / scale)?.let(events::onOpenNote)
        } else if (pageWidthPx() <= width + 1f && abs(dx) > SWIPE_THRESHOLD && abs(dx) > abs(dy) * 1.5f) {
            events.onTurn(if (dx < 0) 1 else -1)
        }
    }

    private fun moved() = scale != contentScale || panX != contentX || panY != contentY

    private fun settle() {
        askForPicture()
        compose()
    }

    private val path = Path()
    private val transform = Matrix()
    private val picturePaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val quadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DARKEN) }
    private val trail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; color = 0x66808080; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val dashes = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.DKGRAY }

    companion object {
        private const val DESK = 0xFFE6E6E6.toInt()
        private const val COMMENT_FILL = 0xFFFFEB3B.toInt()
        private const val COMMENT_DP = 26f
        private const val CARRIED_SIZE = 1.5f
        private const val MAX_ZOOM = 6f
        private const val MAX_PICTURE = 16_000_000f // pixels
        internal const val MAX_PRESSURE = 4096f

        /** The pen never left where it came down. (A lasso ends where it began, and isn't one.) */
        internal fun isTap(points: List<StrokePoint>, slop: Float): Boolean =
            points.all { hypot(it.x - points[0].x, it.y - points[0].y) < slop }

        internal fun strokeOf(points: List<StrokePoint>, pen: Pen, style: MarkStyle, zoom: Float = 1f) = Stroke(
            size = style.width, pen = pen, color = style.color, maxPressure = MAX_PRESSURE.toInt(),
            left = points.minOf { it.x } - style.width, right = points.maxOf { it.x } + style.width,
            top = points.minOf { it.y } - style.width, bottom = points.maxOf { it.y } + style.width,
            points = points, pageId = ""
        ).writtenWith(style.nib, zoom)

        /**
         * What an eraser drawn along [points] removes, and what is left in its place. It cuts pen and
         * highlighter lines where it passes and takes a text highlight whole. Comments stay: they
         * are deleted from their own card, so one is never lost by accident.
         */
        internal fun eraseMarks(marks: Marks, points: List<StrokePoint>, radius: Float): Pair<Marks, Marks> {
            val trail = points.map { SimplePointF(it.x, it.y) }
            val eraser = PreciseEraser(trail, radius)
            val removed = ArrayList<Stroke>()
            val left = ArrayList<Stroke>()
            for (stroke in marks.strokes) {
                val pieces = eraser.cut(stroke) ?: continue
                removed += stroke
                left += pieces
            }
            val notes = marks.notes.filter { note ->
                ReviewStore.quadsOf(note).any { q ->
                    points.any { it.x in min(q[0], q[6])..max(q[2], q[4]) && it.y in min(q[1], q[3])..max(q[5], q[7]) }
                }
            }
            return Marks(removed, notes) to Marks(left)
        }

        /** The marks mostly inside the loop [loop]: strokes and comments. Text highlights belong to their words and stay put. */
        internal fun inside(loop: List<StrokePoint>, marks: Marks): Marks {
            if (loop.size < 3) return Marks()
            return Marks(
                marks.strokes.filter { s -> s.points.count { contains(loop, it.x, it.y) } * 2 > s.points.size },
                marks.notes.filter { it.sourceType == ReviewStore.COMMENT && contains(loop, it.x, it.y) }
            )
        }

        internal fun contains(loop: List<StrokePoint>, x: Float, y: Float): Boolean {
            var inside = false
            var j = loop.lastIndex
            for (i in loop.indices) {
                val a = loop[i]
                val b = loop[j]
                if ((a.y > y) != (b.y > y) && x < (b.x - a.x) * (y - a.y) / (b.y - a.y) + a.x) inside = !inside
                j = i
            }
            return inside
        }

        internal fun boundsOf(marks: Marks, commentRadius: Float): RectF? {
            val boxes = marks.strokes.map { RectF(it.left, it.top, it.right, it.bottom) } +
                marks.notes.map { RectF(it.x - commentRadius, it.y - commentRadius, it.x + commentRadius, it.y + commentRadius) }
            return if (boxes.isEmpty()) null
            else RectF(boxes.minOf { it.left }, boxes.minOf { it.top }, boxes.maxOf { it.right }, boxes.maxOf { it.bottom })
        }

        /** [marks] resized by [k] from the corner ([left], [top]), then moved. New strokes get new ids: device sync looks for those. */
        internal fun transformed(marks: Marks, left: Float, top: Float, dx: Float, dy: Float, k: Float): Marks {
            fun x(v: Float) = (v - left) * k + left + dx
            fun y(v: Float) = (v - top) * k + top + dy
            return Marks(
                marks.strokes.map { s ->
                    s.copy(
                        id = UUID.randomUUID().toString(), size = s.size * k, points = s.points.map { it.copy(x = x(it.x), y = y(it.y)) },
                        left = x(s.left), right = x(s.right), top = y(s.top), bottom = y(s.bottom)
                    )
                },
                marks.notes.map { it.copy(x = x(it.x), y = y(it.y)) }
            )
        }
    }
}
