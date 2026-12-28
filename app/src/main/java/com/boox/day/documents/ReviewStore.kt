package com.boox.day.documents

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.boox.day.data.db.AppDatabase
import com.boox.day.data.db.Notebook
import com.boox.day.data.db.Page
import com.boox.day.data.db.Stroke
import com.boox.day.data.db.TextAnnotation
import com.boox.day.data.ensureBackgroundsFolder
import com.boox.day.editor.tools.BuiltInPalettes
import com.boox.day.editor.tools.InkColors
import com.boox.day.editor.tools.ToolDefaults
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.util.Date
import java.util.UUID

/** A PDF kept on the tablet for review. [driveId], [driveVersion]: where it came from; null for a file added from the tablet. */
data class ReviewDocument(
    val id: String, val title: String, val file: File, val driveId: String?, val driveVersion: String?, val updatedAt: Long
)

/** What is on one page: pen and highlighter strokes, and text highlights and comments. */
data class Marks(val strokes: List<Stroke> = emptyList(), val notes: List<TextAnnotation> = emptyList()) {
    val isEmpty: Boolean get() = strokes.isEmpty() && notes.isEmpty()

    fun changed(removed: Marks, added: Marks): Marks {
        val strokeIds = removed.strokes.mapTo(HashSet()) { it.id }
        val noteIds = removed.notes.mapTo(HashSet()) { it.id }
        return Marks(strokes.filterNot { it.id in strokeIds } + added.strokes, notes.filterNot { it.id in noteIds } + added.notes)
    }
}

/** One change to a page, for undo and redo. */
data class Edit(val page: Int, val removed: Marks, val added: Marks) {
    fun inverse() = Edit(page, added, removed)
}

/** Undo and redo for one document. */
class EditHistory(private val limit: Int = 200) {
    private val done = ArrayList<Edit>()
    private val undone = ArrayList<Edit>()
    val canUndo: Boolean get() = done.isNotEmpty()
    val canRedo: Boolean get() = undone.isNotEmpty()

    fun add(edit: Edit) {
        done += edit
        if (done.size > limit) done.removeAt(0)
        undone.clear()
    }

    /** The edit to apply to undo the last one, or null. */
    fun undo(): Edit? = last(done)?.also { undone += it }?.inverse()
    fun redo(): Edit? = last(undone)?.also { done += it }

    private fun last(edits: ArrayList<Edit>): Edit? = if (edits.isEmpty()) null else edits.removeAt(edits.lastIndex)
}

/** The outline of highlighted text: four corners (x, y) for each line, in page units. */
@Serializable
internal data class TextQuads(val quads: List<List<Float>>)

/**
 * Documents being reviewed (Dec 2026, owner), in the tables the app already has, so backup and
 * device sync carry the marks: a document is a Notebook, a page with marks on it a Page, pen marks
 * are Strokes, and comments and text highlights are TextAnnotations. A Page is made at its first
 * mark, so a long PDF adds nothing until it is written on. The PDF itself is never changed.
 *
 * Page units: every PDF page is [PAGE_WIDTH] wide, whatever its size on paper or screen.
 */
class ReviewStore(context: Context) {
    private val app = context.applicationContext
    private val db = AppDatabase.getDatabase(app)
    private val prefs = app.getSharedPreferences("documents", Context.MODE_PRIVATE)

    suspend fun documents(): List<ReviewDocument> = withContext(Dispatchers.IO) {
        db.notebookDao().getAllNotebooks().filter { it.defaultBackgroundType == TYPE }.map { it.toDocument() }
            .sortedByDescending { it.updatedAt }
    }

    suspend fun document(id: String): ReviewDocument? = withContext(Dispatchers.IO) {
        db.notebookDao().getById(id)?.takeIf { it.defaultBackgroundType == TYPE }?.toDocument()
    }

    private fun Notebook.toDocument(): ReviewDocument {
        val own = fileFor(id)
        val source = parseSource(linkedExternalUri)
        // Another tablet's copy (device sync) can be under its own path
        return ReviewDocument(id, title, if (own.isFile) own else File(defaultBackground), source?.first, source?.second, updatedAt.time)
    }

    private fun fileFor(id: String) = File(File(ensureBackgroundsFolder(app), "pdfs").apply { mkdirs() }, "$id.pdf")

    /** Keeps the PDF [write] makes; it joins the list only once it is whole and opens as a PDF. */
    suspend fun add(title: String, driveId: String?, driveVersion: String?, write: suspend (File) -> Unit): ReviewDocument =
        withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val temp = File(app.cacheDir, "document-$id.pdf")
            val target = fileFor(id)
            try {
                write(temp)
                ReviewPdf.requireReadable(temp)
                temp.copyTo(target, overwrite = true)
                val notebook = Notebook(
                    id = id, title = title, defaultBackground = target.absolutePath, defaultBackgroundType = TYPE,
                    linkedExternalUri = driveId?.let { source(it, driveVersion.orEmpty()) }
                )
                db.notebookDao().create(notebook)
                notebook.toDocument()
            } catch (e: Throwable) {
                target.delete()
                throw e
            } finally {
                temp.delete()
            }
        }

    /** Downloads the document's PDF again when it is missing (a restored backup holds the marks only). */
    suspend fun fetchAgain(document: ReviewDocument, drive: DriveDocuments) = withContext(Dispatchers.IO) {
        val temp = File(app.cacheDir, "document-${document.id}.pdf")
        try {
            val item = drive.item(requireNotNull(document.driveId))
            // The marks belong to the version they were made on
            if (item.version != document.driveVersion) throw UnreadablePdf("The file has changed in Google Drive, so your marks may no longer line up with it. Open the new version from the list.")
            drive.download(item, temp)
            ReviewPdf.requireReadable(temp)
            temp.copyTo(fileFor(document.id), overwrite = true)
        } finally {
            temp.delete()
        }
    }

    suspend fun addFromTablet(uri: Uri): ReviewDocument {
        val name = withContext(Dispatchers.IO) {
            app.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { if (it.moveToFirst()) it.getString(0) else null }
        }
        return add(documentTitle(name ?: "Document"), null, null) { file ->
            val input = app.contentResolver.openInputStream(uri) ?: throw IOException("Can't read the file")
            input.use { from -> file.outputStream().use { from.copyTo(it) } }
        }
    }

    /** Removes the PDF and every mark on it from the tablet. Drive keeps its file. */
    suspend fun remove(id: String) = withContext(writer) {
        db.notebookDao().delete(id)
        fileFor(id).delete()
        prefs.edit().remove("page_$id").remove("count_$id").apply()
    }

    private fun pageId(documentId: String, page: Int) = "$documentId-p$page"

    suspend fun marks(documentId: String, page: Int): Marks = withContext(writer) {
        val id = pageId(documentId, page)
        order.withLock {
            Marks(
                db.strokeDao().getAllForPage(id).filter { it.points.isNotEmpty() }.sortedBy { it.createdAt },
                db.textAnnotationDao().getByPageId(id)
            )
        }
    }

    /** The pages (from 0) with marks on them. */
    suspend fun markedPages(documentId: String): List<Int> = withContext(writer) {
        val ids = db.notebookDao().getById(documentId)?.pageIds.orEmpty()
        val used = if (ids.isEmpty()) emptyList() else db.strokeDao().getPagesWithStrokes(ids) + db.textAnnotationDao().getPagesWithTextAnnotations(ids)
        used.distinct().mapNotNull { it.substringAfterLast("-p").toIntOrNull() }.sorted()
    }

    suspend fun apply(documentId: String, edit: Edit, pageHeight: Float) = withContext(writer) { order.withLock { write(documentId, edit, pageHeight) } }

    private suspend fun write(documentId: String, edit: Edit, pageHeight: Float) {
        val id = pageId(documentId, edit.page)
        db.runInTransaction {
            val notebook = db.notebookDao().getById(documentId) ?: return@runInTransaction
            if (db.pageDao().getById(id) == null) {
                db.pageDao().create(
                    Page(
                        id = id, notebookId = documentId, background = notebook.defaultBackground, backgroundType = "pdf${edit.page}",
                        authorCanvasWidth = PAGE_WIDTH.toInt(), authorCanvasHeight = pageHeight.toInt(), authorDpi = 300
                    )
                )
            }
            val pageIds = if (id in notebook.pageIds) notebook.pageIds
            else (notebook.pageIds + id).sortedBy { it.substringAfterLast("-p").toIntOrNull() ?: 0 }
            db.notebookDao().update(notebook.copy(pageIds = pageIds, updatedAt = Date()))
            db.strokeDao().replaceOnPage(id, edit.removed.strokes.map { it.id }, edit.added.strokes.map { it.copy(pageId = id) })
        }
        db.textAnnotationDao().deleteByIds(edit.removed.notes.map { it.id })
        if (edit.added.notes.isNotEmpty()) db.textAnnotationDao().insertAll(edit.added.notes.map { it.copy(pageId = id) })
    }

    fun lastPage(id: String): Int = prefs.getInt("page_$id", 0)
    fun pageCount(id: String): Int = prefs.getInt("count_$id", 0)
    fun rememberPage(id: String, page: Int, count: Int) = prefs.edit().putInt("page_$id", page).putInt("count_$id", count).apply()

    // The Drive folder, and its last list so the page opens offline

    var folder: DriveFolder?
        get() = prefs.getString("folder_id", null)?.let { DriveFolder(it, prefs.getString("folder_name", null).orEmpty()) }
        set(value) = prefs.edit().putString("folder_id", value?.id).putString("folder_name", value?.name).remove("folder_list").apply()

    var folderList: List<DriveItem>
        get() = prefs.getString("folder_list", null)
            ?.let { runCatching { json.decodeFromString<List<DriveItem>>(it) }.getOrNull() }.orEmpty()
        set(value) = prefs.edit().putString("folder_list", json.encodeToString(value)).apply()

    /** Whether the comments are shown in the margin beside the page. */
    var showComments: Boolean
        get() = prefs.getBoolean("show_comments", false)
        set(value) = prefs.edit().putBoolean("show_comments", value).apply()

    /** The pen last drawn with in a document, and each pen's colour and width here: apart from the planner's. */
    var pen: Pen
        get() = Pen.fromString(prefs.getString("pen", null))
        set(value) = prefs.edit().putString("pen", value.penName).apply()

    var penSettings: Map<String, PenSetting>
        get() = ToolDefaults.withDefaults(
            STARTING_PENS + prefs.getString("pen_settings", null)
                ?.let { runCatching { json.decodeFromString<Map<String, PenSetting>>(it) }.getOrNull() }.orEmpty()
        )
        set(value) = prefs.edit().putString("pen_settings", json.encodeToString(value)).apply()

    companion object {
        const val PAGE_WIDTH = 1600f
        internal const val TYPE = "autoPdf"
        const val COMMENT = "pdf_comment"
        const val TEXT_HIGHLIGHT = "pdf_highlight"
        private val json = Json { ignoreUnknownKeys = true }

        /** Reviewing starts with a red pen and a highlighter as high as a line of print. */
        private val STARTING_PENS: Map<String, PenSetting> = mapOf(
            Pen.BALLPEN.penName to PenSetting(5f, InkColors.RED.argb), Pen.HIGHLIGHTER.penName to PenSetting(30f, BuiltInPalettes.HIGHLIGHTER.colors.first().argb)
        )

        /** One at a time and in order, and it goes on after the page closes: the last mark is always saved. */
        @OptIn(ExperimentalCoroutinesApi::class)
        internal val writer = Dispatchers.IO.limitedParallelism(1)
        /** One change is written whole before the next, or a read, begins. */
        private val order = Mutex()
        internal val saving = CoroutineScope(SupervisorJob() + writer)

        internal fun source(driveId: String, version: String) = "drive:$driveId|$version"

        internal fun parseSource(source: String?): Pair<String, String>? =
            source?.takeIf { it.startsWith("drive:") }?.removePrefix("drive:")?.let { it.substringBefore('|') to it.substringAfter('|', "") }

        internal fun encodeQuads(quads: List<List<Float>>): String = json.encodeToString(TextQuads(quads))

        internal fun quadsOf(note: TextAnnotation): List<List<Float>> =
            note.spans?.let { runCatching { json.decodeFromString<TextQuads>(it).quads }.getOrNull() }.orEmpty().filter { it.size == 8 }

        fun comment(text: String, x: Float, y: Float) = TextAnnotation(
            content = text, x = x, y = y, width = 0f, height = 0f, pageId = "", sourceType = COMMENT
        )

        fun highlight(text: String, quads: List<List<Float>>, color: Int): TextAnnotation {
            val xs = quads.flatMap { q -> q.filterIndexed { i, _ -> i % 2 == 0 } }
            val ys = quads.flatMap { q -> q.filterIndexed { i, _ -> i % 2 == 1 } }
            return TextAnnotation(
                content = text, x = xs.min(), y = ys.min(), width = xs.max() - xs.min(), height = ys.max() - ys.min(),
                backgroundColor = color, spans = encodeQuads(quads), pageId = "", sourceType = TEXT_HIGHLIGHT
            )
        }
    }
}
