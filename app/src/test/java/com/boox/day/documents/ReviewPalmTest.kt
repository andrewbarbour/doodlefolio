package com.boox.day.documents

import android.app.Application
import android.graphics.Rect
import android.os.Looper
import android.view.InputDevice
import android.view.MotionEvent
import androidx.test.core.app.ApplicationProvider
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.TextAnnotation
import com.boox.day.editor.state.PAN_PEN_GUARD_MS
import com.boox.day.editor.state.SWIPE_THRESHOLD
import com.boox.day.editor.state.panStartPx
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** A hand resting on a document does what it does on the Memos page: nothing (Dec 2026). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ReviewPalmTest {
    private val lines = ArrayList<Marks>()
    private val turns = ArrayList<Int>()
    private val opened = ArrayList<TextAnnotation>()
    private var held = 0
    private var place = 0f to 0f
    private var seen: Rect? = null
    private var pageWidth = 0f

    private val view = ReviewPageView(ApplicationProvider.getApplicationContext(), object : ReviewPageView.Events {
        override fun onEdit(removed: Marks, added: Marks) { lines += added }
        override fun onTextDrag(ax: Float, ay: Float, bx: Float, by: Float, done: Boolean) = Unit
        override fun onCommentAt(x: Float, y: Float) = Unit
        override fun onOpenNote(note: TextAnnotation) { opened += note }
        override fun onCommentHeld() { held++ }
        override fun onPlace(scale: Float, top: Float) { place = scale to top }
        override fun onSelection(marks: Marks) = Unit
        override fun onTurn(by: Int) { turns += by }
        override fun onNeedPicture(width: Float, clip: Rect, whole: Boolean) { if (!whole) { seen = Rect(clip); pageWidth = width } }
    })

    private val far = panStartPx() * 2
    private var now = 10_000L
    private var downTime = 0L
    private val down = LinkedHashMap<Int, Triple<Int, Float, Float>>() // pointer -> tool, x, y

    private fun send(action: Int, id: Int, flags: Int = 0) {
        val ids = down.keys.toList()
        val type = if (action == MotionEvent.ACTION_POINTER_DOWN || action == MotionEvent.ACTION_POINTER_UP)
            action or (ids.indexOf(id) shl MotionEvent.ACTION_POINTER_INDEX_SHIFT) else action
        val props = ids.map { p -> MotionEvent.PointerProperties().apply { this.id = p; toolType = down.getValue(p).first } }.toTypedArray()
        val at = ids.map { p -> MotionEvent.PointerCoords().apply { x = down.getValue(p).second; y = down.getValue(p).third; pressure = 0.5f; size = 1f } }.toTypedArray()
        view.onTouchEvent(MotionEvent.obtain(downTime, now, type, ids.size, props, at, 0, 0, 1f, 1f, 1, 0, InputDevice.SOURCE_TOUCHSCREEN, flags))
        now += 10
    }

    private fun land(id: Int, x: Float, y: Float, tool: Int = FINGER) {
        if (down.isEmpty()) downTime = now
        down[id] = Triple(tool, x, y)
        send(if (down.size == 1) MotionEvent.ACTION_DOWN else MotionEvent.ACTION_POINTER_DOWN, id)
    }

    private fun move(vararg to: Triple<Int, Float, Float>) {
        to.forEach { (id, x, y) -> down[id] = Triple(down.getValue(id).first, x, y) }
        send(MotionEvent.ACTION_MOVE, to[0].first)
    }

    private fun lift(id: Int, flags: Int = 0) {
        send(if (down.size == 1) MotionEvent.ACTION_UP else MotionEvent.ACTION_POINTER_UP, id, flags)
        down.remove(id)
    }

    /** On its side: the page is as wide as the view and longer than it. */
    private fun sideways() { view.layout(0, 0, 1600, 900); view.show(3000f, Marks()); seen = null }
    /** Upright: the whole page fits. */
    private fun upright() { view.layout(0, 0, 900, 1600); view.show(2000f, Marks()); seen = null }

    @Before
    fun start() = sideways()

    @After
    fun settings() { GlobalAppSettings.update(GlobalAppSettings.current.copy(penOnlyTouch = false)) }

    @Test
    fun `one finger or a palm never moves the page`() {
        land(0, 500f, 700f); move(Triple(0, 500f, 700f - far)); move(Triple(0, 500f, 100f)); lift(0)
        assertEquals(null, seen)
    }

    @Test
    fun `two fingers together move the page, straight along an axis`() {
        land(0, 500f, 700f); land(1, 700f, 700f)
        move(Triple(0, 505f, 700f - far), Triple(1, 705f, 700f - far))
        lift(1); lift(0)
        assertEquals(far, seen!!.top.toFloat(), 2f)
    }

    @Test
    fun `a still palm next to a moving finger doesn't move the page`() {
        land(0, 500f, 700f); land(1, 700f, 700f)
        move(Triple(1, 700f, 700f - far)); move(Triple(1, 700f, 100f)); lift(1); lift(0)
        assertEquals(null, seen)
    }

    @Test
    fun `two fingers apart zoom the page`() {
        land(0, 700f, 450f); land(1, 800f, 450f)
        move(Triple(0, 700f - far, 450f), Triple(1, 800f + far, 450f))
        move(Triple(0, 700f - 3 * far, 450f), Triple(1, 800f + 3 * far, 450f))
        lift(1); lift(0)
        assertTrue("$pageWidth", pageWidth > 1700f)
    }

    @Test
    fun `the pen ends what a palm began, and its line is kept`() {
        land(0, 900f, 700f); land(1, 1000f, 700f)
        move(Triple(0, 900f, 700f - panStartPx() / 2), Triple(1, 1000f, 700f - panStartPx() / 2))
        land(2, 200f, 200f, PEN)
        move(Triple(2, 300f, 200f), Triple(0, 900f, 300f), Triple(1, 1000f, 300f))
        lift(2)
        now += PAN_PEN_GUARD_MS * 2
        move(Triple(0, 900f, 100f), Triple(1, 1000f, 100f)) // the same hand, still down
        lift(1); lift(0)
        assertEquals(1, lines.size)
        assertEquals(null, seen)
    }

    @Test
    fun `nothing moves just after the pen lifted`() {
        fun drag() {
            land(0, 500f, 700f); land(1, 700f, 700f)
            move(Triple(0, 500f, 700f - far), Triple(1, 700f, 700f - far)); lift(1); lift(0)
        }
        land(0, 200f, 200f, PEN); move(Triple(0, 300f, 200f)); lift(0)
        drag()
        assertEquals(null, seen)
        now += PAN_PEN_GUARD_MS
        drag()
        assertTrue(seen != null)
    }

    @Test
    fun `a contact the system takes back leaves nothing`() {
        land(0, 200f, 200f, PEN); move(Triple(0, 300f, 200f)); lift(0, MotionEvent.FLAG_CANCELED)
        assertEquals(0, lines.size)
        upright()
        now += PAN_PEN_GUARD_MS
        land(0, 600f, 700f); move(Triple(0, 200f, 700f)); lift(0, MotionEvent.FLAG_CANCELED)
        assertEquals(emptyList<Int>(), turns)
    }

    @Test
    fun `a swipe turns the page, but not beside the pen or with Pen only`() {
        fun swipe() { land(0, 700f, 700f); move(Triple(0, 690f - SWIPE_THRESHOLD, 700f)); lift(0) }
        upright()
        swipe()
        assertEquals(listOf(1), turns)
        land(0, 200f, 200f, PEN); move(Triple(0, 300f, 200f)); lift(0)
        swipe()
        assertEquals(listOf(1), turns)
        now += PAN_PEN_GUARD_MS
        GlobalAppSettings.update(GlobalAppSettings.current.copy(penOnlyTouch = true))
        PenOnlyTouch.noteEvent(MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 1,
            arrayOf(MotionEvent.PointerProperties().apply { toolType = PEN }), arrayOf(MotionEvent.PointerCoords()), 0, 0, 1f, 1f, 1, 0, 0, 0))
        swipe()
        assertEquals(listOf(1), turns)
    }

    @Test
    fun `a quick tap opens a comment, a resting palm doesn't`() {
        val note = ReviewStore.comment("x", ReviewStore.PAGE_WIDTH / 2, 200f)
        view.show(3000f, Marks(emptyList(), listOf(note)))
        val y = 200f * 1600f / ReviewStore.PAGE_WIDTH
        land(0, 800f, y); now += 400; lift(0)
        assertEquals(0, opened.size)
        land(0, 800f, y); lift(0)
        assertEquals(1, opened.size)
    }

    /** A comment at (800, 200) on the screen, and [tool] held on it for [ms]. */
    private fun holdComment(tool: Int, ms: Long = 1000) {
        view.show(3000f, Marks(emptyList(), listOf(ReviewStore.comment("x", 800f, 200f))))
        land(0, 800f, 200f, tool)
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
        now += ms
    }

    @Test
    fun `a comment held and dragged moves, with every tool and with a finger`() {
        for (tool in listOf(ReviewTool.PEN, ReviewTool.TEXT, ReviewTool.COMMENT, ReviewTool.LASSO)) for (hand in listOf(PEN, FINGER)) {
            lines.clear()
            now += PAN_PEN_GUARD_MS
            view.tool = tool
            holdComment(hand); move(Triple(0, 500f, 600f)); lift(0)
            val added = lines.single()
            assertEquals("$tool", 0, added.strokes.size)
            assertEquals("$tool", 500f to 600f, added.notes.single().let { it.x to it.y })
        }
        assertEquals(0, opened.size)
    }

    @Test
    fun `the page keeps its place when the comments open beside it`() {
        view.picture(android.graphics.Bitmap.createBitmap(160, 300, android.graphics.Bitmap.Config.ARGB_8888), 1600f, Rect(0, 0, 1600, 3000), true)
        land(0, 500f, 700f); land(1, 700f, 700f)
        move(Triple(0, 500f, 700f - far), Triple(1, 700f, 700f - far)); lift(1); lift(0)
        val top = -place.second / place.first
        assertTrue(top > 0f)
        view.layout(0, 0, 1200, 900)
        assertEquals(0.75f, place.first, 0.001f)
        assertEquals(top, -place.second / place.first, 1f)
    }

    @Test
    fun `comments sit level with their icons, never over each other or past the bottom`() {
        assertEquals(listOf(100, 400), placeComments(listOf(100, 400), listOf(80, 80), 1000, 10))
        assertEquals(listOf(100, 190, 280), placeComments(listOf(100, 110, 120), listOf(80, 80, 80), 1000, 10))
        assertEquals(listOf(830, 920), placeComments(listOf(900, 950), listOf(80, 80), 1000, 10))
        // More than fits: one under the other from the top, to scroll
        assertEquals(listOf(0, 610), placeComments(listOf(900, 950), listOf(600, 600), 1000, 10))
    }

    @Test
    fun `a comment held but not dragged stays, and nothing is drawn or opened`() {
        holdComment(PEN); lift(0)
        assertEquals(listOf(0, 0, 1), listOf(lines.size, opened.size, held))
    }

    @Test
    fun `writing across a comment draws a line and leaves the comment`() {
        holdComment(PEN, ms = 50); move(Triple(0, 500f, 600f))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        lift(0)
        assertEquals(1, lines.single().strokes.size)
        assertEquals(0, lines.single().notes.size)
    }

    @Test
    fun `a palm on a comment never moves it once the pen or another finger lands`() {
        holdComment(FINGER); land(1, 200f, 600f, PEN); move(Triple(0, 500f, 600f), Triple(1, 300f, 600f)); lift(1); lift(0)
        assertEquals(0, lines.single().notes.size)
        lines.clear()
        now += PAN_PEN_GUARD_MS
        holdComment(FINGER); land(1, 900f, 600f); move(Triple(0, 500f, 600f)); lift(1); lift(0)
        assertEquals(0, lines.size)
    }

    private companion object {
        const val FINGER = MotionEvent.TOOL_TYPE_FINGER
        const val PEN = MotionEvent.TOOL_TYPE_STYLUS
    }
}
