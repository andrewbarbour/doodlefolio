package com.boox.day.editor.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.AndroidUiFrameClock
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.boox.day.compat.PenOnlyTouch
import com.boox.day.data.datastore.AppSettings
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.RecurringTaskDraft
import com.boox.day.data.db.RecurringTaskTemplate
import com.boox.day.data.db.Task
import com.boox.day.documents.CommentCard
import com.boox.day.ui.dialogs.VoiceTextResultDialog
import com.boox.day.ui.theme.InkaTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.android.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowChoreographer
import java.io.File
import java.time.Duration

/** The app's keyboard in a real card window: touches at the keys' places on the screen, and pictures in build/keyboard-previews. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w800dp-h1280dp-port-mdpi")
class DockedKeyboardTest {
    private lateinit var activity: ActivityController<out ComponentActivity>
    private lateinit var scope: CoroutineScope
    private var closed = false
    private val penReady = CardTyping.penReady
    private val readPen = CardTyping.readPen
    private var savedTitle: String? = null
    private var savedNotes: String? = null

    @Before
    fun typeFirst() {
        CardTyping.load(org.robolectric.RuntimeEnvironment.getApplication())  // or the saved mode would replace this one
        CardTyping.writes = false
    }

    @After
    fun close() {
        if (::activity.isInitialized) {
            activity.pause().stop().destroy()
            scope.cancel()
        }
        PenOnlyTouch.cardKeyboard = null
        CardTyping.penReady = penReady
        CardTyping.readPen = readPen
        CardTyping.writes = true
        GlobalAppSettings.update(AppSettings(version = 1))
    }

    /** Popups get their window manager from PenOnlyTouch, as in MainActivity. */
    class PenOnlyActivity : ComponentActivity() {
        override fun getSystemService(name: String): Any? {
            val service = super.getSystemService(name)
            return if (name == WINDOW_SERVICE && service is WindowManager) PenOnlyTouch.windowManager(service) else service
        }
    }

    private fun show(kind: Class<out ComponentActivity> = ComponentActivity::class.java, content: @Composable () -> Unit) {
        // A popup asks for a frame all the time: frames follow the clock, or the looper never gets idle
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        activity = Robolectric.buildActivity(kind).setup()
        // Compose's own dispatcher stays tied to the first test in the process: run it on this test's looper
        val context = Handler(Looper.getMainLooper()).asCoroutineDispatcher() + AndroidUiFrameClock(Choreographer.getInstance())
        val recomposer = Recomposer(context)
        scope = CoroutineScope(context).also { it.launch(start = CoroutineStart.UNDISPATCHED) { recomposer.runRecomposeAndApplyChanges() } }
        activity.get().setContent(recomposer) { InkaTheme { content() } }
        idle(500)
    }

    /**
     * Lets [ms] pass in small steps: a window is only laid out in the frame after it is added. Compose
     * tells its screens about changed state through the first test's looper only, so each step does it here.
     */
    private fun idle(ms: Long = 60) = repeat((ms / 20).toInt().coerceAtLeast(1)) {
        Snapshot.sendApplyNotifications()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(20))
    }

    /** The card's window: the newest one. */
    private val window: View get() = WindowInspector.getGlobalWindowViews().last()

    private fun touch(x: Float, y: Float, holdMs: Long = 20, tool: Int = MotionEvent.TOOL_TYPE_FINGER) {
        val down = SystemClock.uptimeMillis()
        fun send(action: Int) {
            val pointer = MotionEvent.PointerProperties().apply { id = 0; toolType = tool }
            val at = MotionEvent.PointerCoords().also { it.x = x; it.y = y; it.pressure = 1f; it.size = 1f }
            val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, 1, arrayOf(pointer), arrayOf(at), 0, 0, 1f, 1f, 0, 0, 0, 0)
            window.dispatchTouchEvent(e)
            e.recycle()
        }
        send(MotionEvent.ACTION_DOWN)
        idle(holdMs)
        send(MotionEvent.ACTION_UP)
        idle()
    }

    /** Touches the key [units] key widths from the left in [row] (0 = digits, 4 = space bar). */
    private fun key(row: Int, units: Float, holdMs: Long = 20) {
        val keys = PenOnlyTouch.cardKeyboard!!
        val pad = 6f
        val bar = PANEL_BAR_HEIGHT.value
        val rowHeight = (keys.height() - bar - 2 * pad) / 5
        touch(keys.left + pad + (keys.width() - 2 * pad) * units / 10, keys.top + bar + pad + rowHeight * (row + 0.5f), holdMs)
    }

    /** The panel opens to write in; each time the pen has written, [reads] gives the next words. */
    private fun writing(vararg reads: String) {
        val left = ArrayList(reads.toList())
        var strokes = 0
        CardTyping.writes = true
        CardTyping.penReady = { true }
        // The same strokes read again give the same words
        CardTyping.readPen = { lines, _, _, _ ->
            if (lines.size <= strokes && left.size > 1) left.removeAt(0)
            strokes = lines.size
            left.first()
        }
    }

    /** The bar; in the writing mode it is all that takes fingers. */
    private val bar get() = PenOnlyTouch.cardKeyboard!!

    private fun write(x: Float = 200f, tool: Int = MotionEvent.TOOL_TYPE_STYLUS) = touch(x, bar.bottom + 100f, tool = tool)

    /** Undo, Delete, Space, Enter: 0 to 3, beside the writing area. */
    private fun pad(button: Int, tool: Int = MotionEvent.TOOL_TYPE_STYLUS, holdMs: Long = 20) =
        touch(window.width - 54f, bar.bottom + 6f + 70f * (button + 0.5f), holdMs, tool)

    private fun letters(words: String) = words.forEach { c ->
        if (c == ' ') return@forEach key(4, 5f)
        val row = LETTER_ROWS.indexOfFirst { c in it }
        key(row + 1, LETTER_ROWS[row].indexOf(c) + listOf(0.5f, 1f, 2f)[row])
    }

    private fun picture(name: String) {
        val view = window
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.LTGRAY)
        view.draw(canvas)
        val file = File(File("build/keyboard-previews").apply { mkdirs() }, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun showCard(
        isNew: Boolean = false, title: String? = "Call the dentist", kind: Class<out ComponentActivity> = ComponentActivity::class.java
    ) = show(kind) {
        TaskCardPopup(
            data = TaskCardData(
                task = Task(id = "t1", dayDate = "2026-10-15", taskPageIndex = 0, rowIndex = 0, pageId = "p1", typedText = title),
                template = null, repeatBlockedReason = null, subtasks = emptyList(), parentWords = null, list = null, isNew = isNew
            ),
            titleText = title, recognizedText = null, defaultReminderMinuteOfDay = 540,
            actions = TaskCardActions(
                onEditText = {}, onConvertToText = null, onPriorityChange = {}, onSaveDue = {}, onClearDue = {}, onShowDay = {},
                onReminderChange = {}, onSaveRepeat = {}, onPauseRepeat = null, onStopRepeat = null, onBreakDown = null,
                onDelete = {}, onMove = {}, onDismiss = { closed = true }, onListChange = null,
                onSaveTitle = { savedTitle = it }, onSaveNotes = { savedNotes = it }
            )
        )
    }

    @Test
    fun aNewTaskOpensTheKeyboardAcrossTheBottomAndTypesItsTitle() {
        showCard(isNew = true, title = null)
        val keys = PenOnlyTouch.cardKeyboard
        assertNotNull("The keyboard is open", keys)
        assertEquals(0f, keys!!.left)
        assertEquals(800f, keys.right)
        assertEquals(window.height.toFloat(), keys.bottom)
        picture("new-task")
        letters("buy oat milk")
        picture("new-task-typed")
        key(4, 9.25f)  // Enter is Done
        assertEquals("Buy oat milk", savedTitle)
        assertFalse("Typing never closes the card", closed)
    }

    @Test
    fun anOpenedTaskShowsNoKeyboardUntilAFieldIsTapped() {
        showCard()
        assertNull(PenOnlyTouch.cardKeyboard)
        touch(400f, window.height / 2f + 110f)  // in the notes
        assertNotNull(PenOnlyTouch.cardKeyboard)
        letters("bring the xray")
        picture("notes")
    }

    @Test
    fun repeatDaysGoOnAndOffWithATap() {
        var days by mutableStateOf(listOf(1))
        var row = Rect.Zero
        show { Box(Modifier.onGloballyPositioned { row = it.boundsInWindow() }) { WeekdayToggles(days) { days = it } } }
        fun tap(day: Int) = touch(row.left + row.width * (day - 0.5f) / 7, row.center.y)
        tap(3)
        assertEquals(listOf(1, 3), days)
        tap(1)
        assertEquals(listOf(3), days)
        tap(3)
        assertEquals(emptyList<Int>(), days)
        tap(5)
        assertEquals(listOf(5), days)
    }

    @Test
    fun savingARepeatFirstSaysWhatIsCopied() {
        var saved: RecurringTaskDraft? = null
        var screen by mutableStateOf(TaskCardScreen.Repeat)
        var card = Rect.Zero
        val task = Task(id = "t1", dayDate = "2026-10-15", taskPageIndex = 0, rowIndex = 0, pageId = "p1", typedText = "Water plants", priority = "A")
        val series = RecurringTaskTemplate(title = "Water plants", recurrenceType = "DAILY", anchorDate = "2026-10-15")
        show {
            Box(Modifier.onGloballyPositioned { card = it.boundsInWindow() }) {
                TaskCardContent(
                    TaskCardData(task, series, null, emptyList(), null), "Water plants", null, 540, screen, { screen = it },
                    TaskCardActions(
                        onEditText = {}, onConvertToText = null, onPriorityChange = {}, onSaveDue = {}, onClearDue = {}, onShowDay = {},
                        onReminderChange = {}, onSaveRepeat = { saved = it }, onPauseRepeat = null, onStopRepeat = {}, onBreakDown = null,
                        onDelete = {}, onMove = {}, onDismiss = {}
                    )
                )
            }
        }
        fun tapSave() = touch(card.right - 80f, card.bottom - 45f)
        tapSave()
        assertEquals(TaskCardScreen.RepeatConfirm, screen)
        assertNull("Nothing is saved before the prompt", saved)
        picture("repeat-confirm")
        tapSave()
        assertEquals("DAILY", saved?.recurrenceType)
        assertEquals(TaskCardScreen.Main, screen)
    }

    @Test
    fun aPenInAFieldOpensThePanel() {
        showCard()
        touch(400f, window.height / 2f + 110f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        assertNotNull(PenOnlyTouch.cardKeyboard)
    }

    @Test
    fun writingBecomesTextAfterAPause() {
        writing("buy", "oat milk")
        showCard(isNew = true, title = null)
        picture("write-empty")
        write()
        write(260f)
        picture("write")
        idle(1200)
        picture("write-read")
        write()
        idle(1200)
        pad(3)  // Enter is Done
        assertEquals("Buy oat milk", savedTitle)
        assertFalse(closed)
    }

    @Test
    fun aHandOnTheWritingAreaLeavesNothing() {
        writing("oops")
        showCard(isNew = true, title = null)
        write(tool = MotionEvent.TOOL_TYPE_FINGER)
        idle(1200)
        pad(2, tool = MotionEvent.TOOL_TYPE_FINGER, holdMs = 900)  // a resting hand on Space
        write()
        idle(1200)
        pad(3)
        assertEquals("Oops", savedTitle)
    }

    @Test
    fun undoAndDeleteTakeWritingBack() {
        writing("call", "Ana", "Bob")
        showCard(isNew = true, title = null)
        write(); pad(1)            // Delete before it is read: gone
        idle(1200)
        write(); idle(1200)        // Call
        write(); idle(1200)        // Call Ana
        pad(0)                     // Undo: Call
        write(); idle(1200)        // Call Bob
        pad(1)                     // Call Bo
        pad(3)
        assertEquals("Call Bo", savedTitle)
    }

    @Test
    fun enterRightAfterWritingWaitsForTheWords() {
        writing("water plants")
        showCard(isNew = true, title = null)
        write()
        pad(3)
        idle(400)
        assertEquals("Water plants", savedTitle)
    }

    @Test
    fun closingTheCardKeepsWhatWasJustWritten() {
        writing("bring the x-ray")
        showCard()
        touch(400f, window.height / 2f + 110f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        write()  // not read yet when the card closes
        touch(400f, 5f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        assertTrue(closed)
        idle(1300)
        assertEquals("Bring the x-ray", savedNotes)
    }

    @Test
    fun theBarChangesModeAndAddsTheDate() {
        val today = panelDate(java.time.LocalDate.now())
        writing("x")
        showCard()
        touch(400f, window.height / 2f + 110f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        assertEquals("Fingers only on the bar", PANEL_BAR_HEIGHT.value, bar.height())
        val height = window.height - bar.top
        touch(170f, bar.centerY())
        assertFalse("Type", CardTyping.writes)
        assertEquals("The card does not move", height, bar.height())
        letters("seen")
        touch(400f, bar.top + 26f)  // the date
        letters("ok")
        idle(1300)
        assertEquals("Seen\n$today - ok", savedNotes)
        touch(60f, bar.top + 26f)
        assertTrue("Write", CardTyping.writes)
        touch(740f, bar.centerY())
        assertNull("Hide", PenOnlyTouch.cardKeyboard)
        touch(400f, window.height / 2f + 110f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        assertNotNull("The next tap opens it again", PenOnlyTouch.cardKeyboard)
        assertFalse(closed)
    }

    @Test
    fun withoutTheReaderThePanelSaysSo() {
        writing("x")
        CardTyping.penReady = { false }
        showCard(isNew = true, title = null)
        picture("write-no-reader")
        write()
        idle(1200)
        pad(3)
        assertNull(savedTitle)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun landscapeWriting() {
        writing("x")
        showCard()
        touch(640f, 580f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        if (PenOnlyTouch.cardKeyboard != null) write()
        picture("write-landscape")
    }

    @Test
    fun writtenWordsFitBetweenTheOthers() {
        fun at(text: String, words: String): String {
            val i = text.indexOf('|')
            val v = writeInto(TextFieldValue(text.replace("|", ""), TextRange(i)), words)
            return v.text.substring(0, v.selection.start) + "|" + v.text.substring(v.selection.start)
        }
        assertEquals("Buy milk|", at("|", "buy milk"))
        assertEquals("Buy oat| milk", at("Buy| milk", "oat"))
        assertEquals("Buy oat| milk", at("Buy |milk", "oat"))
        assertEquals("Done.|", at("Done|", "."))
        assertEquals("Done. Next|", at("Done.|", "next"))
        assertEquals("One\nTwo|", at("One\n|", "two"))
        assertEquals("(see| page)", at("(|page)", "see"))
        assertEquals("Hello|, Ana", at("|, Ana", "hello"))
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun landscapeKeepsTheCardAboveTheKeyboard() {
        showCard(isNew = true, title = null)
        assertTrue(PenOnlyTouch.cardKeyboard!!.height() < 300f)
        picture("landscape")
    }

    @Test
    fun shiftSymbolsAndHeldBackspace() {
        showCard(isNew = true, title = null)
        letters("ab")
        key(3, 0.75f); letters("c")                       // one capital
        key(3, 0.75f); key(3, 0.75f); letters("de")       // locked
        key(3, 0.75f); letters("f")                       // unlocked
        key(4, 0.75f); picture("symbols"); key(1, 0.5f)   // ?123, then @
        key(0, 4.5f)                                      // 5
        key(4, 5f); letters("g")                          // space goes back to the letters
        key(4, 9.25f)
        assertEquals("AbCDEf@5 g", savedTitle)
    }

    @Test
    fun heldBackspaceKeepsDeleting() {
        showCard(isNew = true, title = null)
        letters("abcdefgh")
        key(3, 9.25f, holdMs = 1500)
        letters("z")
        key(4, 9.25f)
        assertEquals("Z", savedTitle)
    }

    @Test
    fun theGlobeKeyChangesToTheSystemKeyboard() {
        showCard(isNew = true, title = null)
        key(4, 2f)
        assertNull(PenOnlyTouch.cardKeyboard)
        assertTrue(CardTyping.useSystem)
        CardTyping().toggle()  // the icon brings the app's keyboard back
        assertFalse(CardTyping.useSystem)
    }

    @Test
    fun turnedOffTheAppsKeyboardStaysShut() {
        GlobalAppSettings.update(AppSettings(version = 1, appKeyboard = false))
        showCard(isNew = true, title = null)
        assertTrue(CardTyping.useSystem)
        assertNull("Not with the card", PenOnlyTouch.cardKeyboard)
        touch(400f, window.height / 2f + 110f)  // in the notes
        assertNull("Nor with a tap in a field", PenOnlyTouch.cardKeyboard)
        GlobalAppSettings.update(AppSettings(version = 1))
        assertFalse("Turned on again", CardTyping.useSystem)
    }

    @Test
    fun turningItOnUndoesTheGlobeKey() {
        showCard(isNew = true, title = null)
        key(4, 2f)
        assertTrue(CardTyping.useSystem)
        CardTyping.bringBack(activity.get())
        assertFalse(CardTyping.useSystem)
    }

    @Test
    fun voiceTranscript() {
        show { VoiceTextResultDialog("Call Ana about the lease", onAction = {}, onDismiss = { closed = true }) }
        assertNull(PenOnlyTouch.cardKeyboard)
        picture("voice-closed")
        touch(400f, window.height / 2f - 65f)  // in the text field
        assertNotNull(PenOnlyTouch.cardKeyboard)
        picture("voice")
        key(4, 9.25f)
        assertFalse(closed)
        touch(400f, 20f)
        assertTrue("A tap beside the card closes it", closed)
    }

    @Test
    fun aMarkupCommentOpensTheKeyboardAndSavesWhatWasTyped() {
        var saved: String? = null
        show { CommentCard("New comment", "", onClose = { closed = true }, onSave = { saved = it }) }
        letters("check this")
        picture("comment")
        assertEquals(null, saved)
        assertFalse(closed)
        assertNotNull(PenOnlyTouch.cardKeyboard)
    }

    @Test
    fun penOnlyStillTakesFingersOnTheKeyboardAndNowhereElse() {
        GlobalAppSettings.update(AppSettings(version = 1, penOnlyTouch = true))
        showCard(isNew = true, title = null, kind = PenOnlyActivity::class.java)
        touch(400f, 400f, tool = MotionEvent.TOOL_TYPE_STYLUS)  // from the pen's first touch, fingers are ignored
        assertTrue(PenOnlyTouch.on)
        letters("hi")
        touch(400f, 20f)
        assertFalse("A finger beside the card does nothing", closed)
        key(4, 9.25f)
        assertEquals("Hi", savedTitle)
        touch(400f, 20f, tool = MotionEvent.TOOL_TYPE_STYLUS)
        assertTrue("The pen closes it", closed)
    }
}
