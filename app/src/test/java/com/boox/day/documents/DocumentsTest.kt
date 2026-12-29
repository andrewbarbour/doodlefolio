package com.boox.day.documents

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.Notebook
import com.boox.day.data.db.StrokePoint
import com.boox.day.editor.utils.Pen
import com.boox.day.sync.GoogleAuthManager
import com.google.android.gms.common.api.Scope
import com.google.api.services.drive.DriveScopes
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Marking up documents (Dec 2026): what is kept, what the tools do, and what is asked of Google. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class DocumentsTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val store = ReviewStore(context)
    private val style = MarkStyle(0xFF2459C4.toInt(), 5f)

    @After
    fun closeDatabase() = AppDatabase.closeDatabase()

    private fun line(x1: Float, x2: Float, y: Float, pen: Pen = Pen.BALLPEN) =
        ReviewPageView.strokeOf((0..20).map { StrokePoint(x1 + (x2 - x1) * it / 20f, y, 2000f) }, pen, style)

    private fun square(l: Float, t: Float, r: Float, b: Float) =
        listOf(StrokePoint(l, t), StrokePoint(r, t), StrokePoint(r, b), StrokePoint(l, b))

    private val words = listOf(listOf(100f, 100f, 300f, 100f, 300f, 130f, 100f, 130f))

    private fun notebook(id: String = "doc-a", source: String? = null) = Notebook(
        id = id, title = "Contract", defaultBackground = "/none/$id.pdf", defaultBackgroundType = ReviewStore.TYPE, linkedExternalUri = source
    ).also { AppDatabase.getDatabase(context).notebookDao().create(it) }

    @Test
    fun `marks are kept per page and undone exactly`() = runBlocking {
        notebook()
        val stroke = line(100f, 500f, 200f)
        val note = ReviewStore.comment("Check this", 400f, 300f)
        val highlight = ReviewStore.highlight("some words", words, 0xFFFFEB3B.toInt())
        val edit = Edit(3, Marks(), Marks(listOf(stroke), listOf(note, highlight)))

        store.apply("doc-a", edit, 2263f)

        val saved = store.marks("doc-a", 3)
        assertEquals(listOf(stroke.id), saved.strokes.map { it.id })
        assertEquals(stroke.points.size, saved.strokes.single().points.size)
        assertEquals(setOf(note.id, highlight.id), saved.notes.map { it.id }.toSet())
        assertEquals(words, ReviewStore.quadsOf(saved.notes.single { it.sourceType == ReviewStore.TEXT_HIGHLIGHT }))
        assertTrue(store.marks("doc-a", 2).isEmpty)
        assertEquals(listOf(3), store.markedPages("doc-a"))

        store.apply("doc-a", edit.inverse(), 2263f)
        assertTrue(store.marks("doc-a", 3).isEmpty)
        assertEquals(emptyList<Int>(), store.markedPages("doc-a"))
    }

    @Test
    fun `pages stay in page order, not the order they were marked in`() = runBlocking {
        notebook()
        for (page in listOf(10, 2)) store.apply("doc-a", Edit(page, Marks(), Marks(listOf(line(0f, 90f, 50f)))), 2000f)
        assertEquals(listOf("doc-a-p2", "doc-a-p10"), AppDatabase.getDatabase(context).notebookDao().getById("doc-a")!!.pageIds)
        assertEquals(listOf(2, 10), store.markedPages("doc-a"))
    }

    @Test
    fun `each pen keeps its own colour and width in documents`() {
        assertEquals(Pen.BALLPEN, store.pen)
        val brush = store.penSettings.getValue(Pen.BRUSH.penName).copy(color = 0xFF2459C4.toInt(), strokeSize = 12f)
        val red = store.penSettings.getValue(Pen.BALLPEN.penName)
        store.penSettings = store.penSettings + (Pen.BRUSH.penName to brush)
        store.pen = Pen.BRUSH

        val later = ReviewStore(context)
        assertEquals(Pen.BRUSH, later.pen)
        assertEquals(brush, later.penSettings.getValue(Pen.BRUSH.penName))
        assertEquals(red, later.penSettings.getValue(Pen.BALLPEN.penName))
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `a drawn line's width is measured, crossed or long`() {
        fun drawn(vararg at: Pair<Float, Float>) = ReviewPdf.drawnWidth(ReviewPageView.strokeOf(at.map { StrokePoint(it.first, it.second, 2000f) }, Pen.BALLPEN, style))!!
        assertEquals(5f, drawn(0f to 50f, 90f to 50f), 0.3f)
        // Back and forth over itself, and longer than one measured piece
        assertEquals(5f, drawn(0f to 50f, 90f to 50f, 0f to 50f, 90f to 50f), 0.3f)
        assertEquals(5f, drawn(*(0..60).map { it * 100f to 50f }.toTypedArray()), 0.3f)
    }

    @Test
    fun `an exported line is as wide as its pen drew it`() {
        assertEquals(5f, ReviewPdf.inkWidth(line(0f, 90f, 50f)), 0.01f)
        val brush = ReviewPdf.inkWidth(line(0f, 90f, 50f, Pen.BRUSH))
        assertTrue("$brush", brush > 3f && brush < 5f)
    }

    @Test
    fun `removing a document removes its marks`() = runBlocking {
        notebook()
        store.apply("doc-a", Edit(0, Marks(), Marks(listOf(line(0f, 90f, 50f)), listOf(ReviewStore.comment("x", 1f, 1f)))), 2000f)
        store.remove("doc-a")
        assertTrue(store.documents().isEmpty())
        assertTrue(store.marks("doc-a", 0).isEmpty)
    }

    @Test
    fun `comments don't turn up in the app's note search`() = runBlocking {
        notebook()
        store.apply("doc-a", Edit(0, Marks(), Marks(notes = listOf(ReviewStore.comment("zebra", 1f, 1f)))), 2000f)
        assertTrue(AppDatabase.getDatabase(context).textAnnotationDao().searchText("zebra").isEmpty())
    }

    @Test
    fun `a file that isn't a PDF leaves nothing behind`() = runBlocking {
        val result = runCatching { store.add("Bad", null, null) { throw java.io.IOException("no connection") } }
        assertTrue(result.isFailure)
        assertTrue(store.documents().isEmpty())
        assertTrue(context.cacheDir.listFiles().orEmpty().none { it.name.startsWith("document-") })
    }

    @Test
    fun `undo and redo, and a new mark forgets what was undone`() {
        val history = EditHistory()
        val first = Edit(0, Marks(), Marks(listOf(line(0f, 9f, 5f))))
        val second = Edit(1, Marks(), Marks(listOf(line(0f, 9f, 8f))))
        history.add(first); history.add(second)
        assertEquals(second.inverse(), history.undo())
        assertEquals(second, history.redo())
        history.undo()
        history.add(first)
        assertFalse(history.canRedo)
        assertTrue(history.canUndo)
    }

    @Test
    fun `the eraser cuts lines, takes text highlights whole and leaves comments`() {
        val stroke = line(100f, 500f, 115f)
        val away = line(100f, 500f, 900f)
        val highlight = ReviewStore.highlight("some words", words, 1)
        val note = ReviewStore.comment("Keep", 200f, 115f)
        val marks = Marks(listOf(stroke, away), listOf(highlight, note))

        val (removed, added) = ReviewPageView.eraseMarks(marks, listOf(StrokePoint(200f, 90f), StrokePoint(200f, 115f), StrokePoint(200f, 140f)), 10f)

        assertEquals(listOf(stroke.id), removed.strokes.map { it.id })
        assertEquals(listOf(highlight.id), removed.notes.map { it.id })
        assertEquals(2, added.strokes.size)
        assertEquals(setOf(away.id, note.id) + added.strokes.map { it.id }, marks.changed(removed, added).let { m -> (m.strokes.map { it.id } + m.notes.map { it.id }).toSet() })
    }

    private fun lineOf(l: Float, r: Float, t: Float) = listOf(l, t, r, t, r, t + 30f, l, t + 30f)

    @Test
    fun `text gone over again is highlighted already, also by two highlights together`() {
        val two = listOf(ReviewStore.highlight("a", listOf(lineOf(100f, 295f, 100f)), 1), ReviewStore.highlight("b", listOf(lineOf(305f, 500f, 100f)), 1))
        assertTrue(TextHighlights.covers(two, listOf(lineOf(100f, 500f, 100f))))
        assertTrue(TextHighlights.covers(two, listOf(lineOf(150f, 200f, 102f))))
        assertFalse(TextHighlights.covers(two, listOf(lineOf(400f, 700f, 100f)))) // it goes on: more to highlight
        assertFalse(TextHighlights.covers(two, listOf(lineOf(100f, 500f, 135f)))) // the next line
        assertFalse(TextHighlights.covers(emptyList(), listOf(lineOf(100f, 500f, 100f))))
    }

    @Test
    fun `only the words gone over lose their highlight`() {
        val lines = listOf(lineOf(100f, 900f, 100f), lineOf(100f, 900f, 140f), lineOf(100f, 400f, 180f))
        assertEquals(emptyList<Any>(), TextHighlights.remaining(lines, lines))
        assertNull(TextHighlights.remaining(lines, listOf(lineOf(100f, 900f, 300f))))
        // From the middle of a line: what is before it, and what is after it
        assertEquals(
            listOf(listOf(lines[0], lineOf(100f, 300f, 140f)), listOf(lineOf(500f, 900f, 140f), lines[2])),
            TextHighlights.remaining(lines, listOf(lineOf(300f, 500f, 140f)))
        )
        // From one line into the next
        assertEquals(
            listOf(listOf(lineOf(100f, 600f, 100f)), listOf(lineOf(300f, 900f, 140f), lines[2])),
            TextHighlights.remaining(lines, listOf(lineOf(600f, 900f, 100f), lineOf(100f, 300f, 140f)))
        )
    }

    @Test
    fun `a highlight on text turned on its side is cut along the text`() {
        val upwards = listOf(100f, 500f, 100f, 100f, 130f, 100f, 130f, 500f)
        val cut = listOf(100f, 300f, 100f, 200f, 130f, 200f, 130f, 300f)
        assertEquals(
            listOf(listOf(listOf(100f, 500f, 100f, 300f, 130f, 300f, 130f, 500f)), listOf(listOf(100f, 200f, 100f, 100f, 130f, 100f, 130f, 200f))),
            TextHighlights.remaining(listOf(upwards), listOf(cut))
        )
    }

    @Test
    fun `the lasso takes what is mostly inside, but not text highlights`() {
        val inside = line(100f, 200f, 100f)
        val across = line(150f, 900f, 120f)
        val note = ReviewStore.comment("In", 150f, 150f)
        val marks = Marks(listOf(inside, across), listOf(note, ReviewStore.highlight("w", words, 1)))
        val chosen = ReviewPageView.inside(square(50f, 50f, 250f, 250f), marks)
        assertEquals(listOf(inside.id), chosen.strokes.map { it.id })
        assertEquals(listOf(note.id), chosen.notes.map { it.id })
    }

    @Test
    fun `a closed loop is not a tap`() {
        val loop = square(50f, 50f, 250f, 250f) + StrokePoint(51f, 51f)
        assertFalse(ReviewPageView.isTap(loop, 10f))
        assertTrue(ReviewPageView.isTap(listOf(StrokePoint(50f, 50f), StrokePoint(53f, 51f)), 10f))
    }

    @Test
    fun `moving and resizing keep the corner and scale the line`() {
        val stroke = line(100f, 200f, 100f)
        val moved = ReviewPageView.transformed(Marks(listOf(stroke)), 100f, 100f, 10f, 20f, 2f).strokes.single()
        assertEquals(110f, moved.points.first().x, 0.01f)
        assertEquals(310f, moved.points.last().x, 0.01f)
        assertEquals(120f, moved.points.first().y, 0.01f)
        assertEquals(10f, moved.size, 0.01f)
        assertTrue(moved.id != stroke.id)
    }

    @Test
    fun `the list offers a newer version once, and never lists a fetched file twice`() {
        fun doc(id: String, version: String) = ReviewDocument(id, "T", File("x"), "d1", version, 0)
        fun item(id: String, version: String) = DriveItem(id, "T.pdf", DriveItem.PDF, version, 0)
        val remote = listOf(item("d1", "v2"), item("d2", "v1"))

        val changed = DocumentList.of(listOf(doc("a", "v1")), remote)
        assertEquals("v2", changed.onTablet.single().newer?.version)
        assertEquals(listOf("d2"), changed.inFolder.map { it.id })

        val fetched = DocumentList.of(listOf(doc("b", "v2"), doc("a", "v1")), remote)
        assertTrue(fetched.onTablet.all { it.newer == null })
    }

    @Test
    fun `a task's notes lead back to the page`() {
        val id = "0b9f6a52-3d1c-4f7e-9a55-0123456789ab"
        val notes = "All of it\n\n" + DocumentLink.line("Q3 [doc] page 9", id, 11)
        assertEquals(DocumentLink.Target(id, 11), DocumentLink.find(notes))
        assertNull(DocumentLink.find("See page 4 of the doc"))
        assertNull(DocumentLink.find(null))
    }

    @Test
    fun `long text becomes a short title, with all of it in the notes`() {
        assertEquals("Short" to "", taskWords(" Short ", 60))
        val long = "Ask the supplier to confirm the delivery date for the second batch of parts"
        val (title, rest) = taskWords(long, 60)
        assertTrue(title.length <= 60 && title.endsWith("…"))
        assertEquals(long, rest)
    }

    @Test
    fun `where a document came from survives being saved`() {
        assertEquals("abc" to "v|1", ReviewStore.parseSource(ReviewStore.source("abc", "v|1")))
        assertNull(ReviewStore.parseSource("content://other"))
        assertNull(ReviewStore.parseSource(null))
    }

    @Test
    fun `names`() {
        assertEquals("Plan", documentTitle("Plan.PDF"))
        assertEquals("Document", documentTitle(".pdf"))
        assertTrue(ReviewShare.fileName("Plan", LocalDate.of(2026, 12, 28)).endsWith(".pdf"))
    }

    @Test
    fun `Drive reading is asked for on its own, never at sign-in`() {
        val request = DriveDocsAuth.request("me@example.com")
        assertEquals(listOf(Scope(DriveScopes.DRIVE_READONLY), Scope(DriveScopes.DRIVE_FILE)), request.requestedScopes)
        assertEquals("me@example.com", request.account?.name)
        assertFalse(DriveScopes.DRIVE_READONLY in GoogleAuthManager.CALENDAR_SCOPES)
    }

    @Test
    fun `Documents shows the list, also from a page a task opened, and Home closes everything`() {
        DocumentsUi.openAt(DocumentLink.Target("doc-a", 2))
        DocumentsUi.open()
        assertTrue(DocumentsUi.isOpen)
        assertNull(DocumentsUi.document)

        DocumentsUi.show("doc-a")
        DocumentsUi.close()
        assertFalse(DocumentsUi.isOpen)
        assertNull(DocumentsUi.document)
    }

    @Test
    fun `only PDFs and Google Docs in the chosen folder are listed`() {
        val query = DriveDocuments.documentsQuery("a'b")
        assertTrue(query.startsWith("'a\\'b' in parents and "))
        assertTrue("application/pdf" in query && "google-apps.document" in query && "trashed=false" in query)
        assertTrue(DriveDocuments.foldersQuery(DriveDocuments.SHARED).startsWith("sharedWithMe=true"))
    }
}
