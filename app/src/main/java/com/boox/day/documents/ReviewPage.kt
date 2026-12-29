package com.boox.day.documents

import android.graphics.Rect
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Icon
import androidx.compose.material.OutlinedTextField
import androidx.compose.material.Text
import androidx.compose.material.TextFieldDefaults
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Comment
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.TabletAndroid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.R
import com.boox.day.ai.ConvertedTask
import com.boox.day.data.datastore.GlobalAppSettings
import com.boox.day.data.db.TaskRepository
import com.boox.day.data.db.TextAnnotation
import com.boox.day.diagnostics.Log
import com.boox.day.editor.tools.nibFor
import com.boox.day.editor.tools.strokeColor
import com.boox.day.editor.ui.CardTyping
import com.boox.day.editor.ui.KeyboardToggle
import com.boox.day.editor.ui.LocalCardTyping
import com.boox.day.editor.ui.TaskDatePickerDialog
import com.boox.day.editor.ui.TypingTarget
import com.boox.day.editor.ui.dictateInto
import com.boox.day.editor.ui.typeInto
import com.boox.day.editor.ui.typingField
import com.boox.day.editor.utils.Pen
import com.boox.day.editor.utils.PenSetting
import com.boox.day.io.FileShare
import com.boox.day.ui.FullScreenState
import com.boox.day.ui.MainScreenRequest
import com.boox.day.ui.MainScreenRequests
import com.boox.day.ui.ScreenTopLeft
import com.boox.day.ui.components.EinkPrimaryButton
import com.boox.day.ui.components.EinkSecondaryButton
import com.boox.day.ui.components.keyboardHeight
import com.boox.day.ui.dialogs.VoiceInputDialog
import com.boox.day.ui.components.disabledButtonLook
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate

/** One open document: its page, its marks and its undo, between [ReviewPageView] and the store. */
internal class ReviewSession(
    val store: ReviewStore, val document: ReviewDocument, val pdf: ReviewPdf, startPage: Int, private val scope: CoroutineScope
) : ReviewPageView.Events {
    var page by mutableStateOf(startPage.coerceIn(0, pdf.pageCount - 1))
        private set
    var tool by mutableStateOf(ReviewTool.PEN)
    var pen by mutableStateOf(store.pen)
        private set
    private var penSettings by mutableStateOf(store.penSettings)
    var selection by mutableStateOf(Marks())
        private set
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
    var card by mutableStateOf<Card?>(null)

    sealed interface Card {
        data class NewComment(val x: Float, val y: Float) : Card
        data class Note(val note: TextAnnotation) : Card
        data class NewTask(val text: String) : Card
        data object Export : Card
        data object GoTo : Card
    }

    private val history = EditHistory()
    private var marks = Marks()
        set(value) {
            field = value
            comments = value.notes.filter { it.sourceType == ReviewStore.COMMENT }.sortedBy { it.y }
        }
    /** The page's comments, from the top down. */
    var comments by mutableStateOf<List<TextAnnotation>>(emptyList())
        private set
    var showComments by mutableStateOf(store.showComments)
        private set
    /** Where the page is on the screen: see [ReviewPageView.Events.onPlace]. */
    var pageScale by mutableStateOf(1f)
        private set
    var pageTop by mutableStateOf(0f)
        private set
    private var height = 0f
    private var view: ReviewPageView? = null
    private var turning: Job? = null
    private var drawing: Job? = null
    private var finding: Job? = null

    /** The pen whose colour the toolbar shows: the Highlighter's also marks printed text. */
    val inkPen: Pen get() = if (tool == ReviewTool.TEXT) Pen.HIGHLIGHTER else pen
    val style: MarkStyle get() = settingOf(pen).let { MarkStyle(it.strokeColor(), it.strokeSize, it.nibFor(pen)) }

    fun settingOf(pen: Pen): PenSetting = penSettings.getValue(pen.penName)

    fun usePen(pen: Pen) {
        this.pen = pen
        store.pen = pen
    }

    fun choose(pen: Pen, setting: PenSetting) {
        penSettings = penSettings + (pen.penName to setting)
        store.penSettings = penSettings
    }

    fun attach(view: ReviewPageView) {
        this.view = view
        turnTo(page)
    }

    fun turnTo(target: Int, then: Edit? = null) {
        val next = target.coerceIn(0, pdf.pageCount - 1)
        turning?.cancel()
        turning = scope.launch {
            val h = pdf.height(next)
            val onPage = store.marks(document.id, next)
            drawing?.cancel(); finding?.cancel()
            page = next
            height = h
            marks = onPage
            store.rememberPage(document.id, next, pdf.pageCount)
            view?.show(h, onPage)
            then?.let(::put)
        }
    }

    /** Applies [edit] to the page on screen and saves it. */
    private fun put(edit: Edit) {
        marks = marks.changed(edit.removed, edit.added)
        view?.setMarks(marks)
        save(edit)
    }

    private fun save(edit: Edit) {
        val h = height
        canUndo = history.canUndo
        canRedo = history.canRedo
        ReviewStore.saving.launch {
            try {
                store.apply(document.id, edit, h)
            } catch (e: Exception) {
                Log.e("Documents", "Mark not saved", e)
                withContext(Dispatchers.Main) { message = "That change couldn't be saved. Check the tablet's free space." }
            }
        }
    }

    fun change(removed: Marks = Marks(), added: Marks = Marks()) {
        val edit = Edit(page, removed, added)
        history.add(edit)
        put(edit)
    }

    fun undo() = history.undo()?.let(::replay)
    fun redo() = history.redo()?.let(::replay)

    /** Undo on another page goes there first, so the user sees what changed. */
    private fun replay(edit: Edit) {
        if (edit.page == page) put(edit) else turnTo(edit.page, then = edit)
        canUndo = history.canUndo
        canRedo = history.canRedo
    }

    fun clearSelection() = view?.clearSelection()

    fun toggleComments() {
        showComments = !showComments
        store.showComments = showComments
    }

    override fun onEdit(removed: Marks, added: Marks) {
        val edit = Edit(page, removed, added)
        history.add(edit)
        marks = marks.changed(removed, added)
        save(edit)
    }

    override fun onTextDrag(ax: Float, ay: Float, bx: Float, by: Float, done: Boolean) {
        // While dragging, one look at a time; the last one, on lifting, always counts
        if (!done && finding?.isActive == true) return
        val onPage = page
        val color = settingOf(Pen.HIGHLIGHTER).color
        val before = finding
        finding = scope.launch {
            before?.join()
            val found = pdf.select(onPage, ax, ay, bx, by)
            if (onPage != page) return@launch
            val highlights = marks.notes.filter { it.sourceType == ReviewStore.TEXT_HIGHLIGHT }
            val again = found != null && TextHighlights.covers(highlights, found.quads)
            view?.previewColor = if (again) REMOVING else color
            view?.textPreview = if (done) emptyList() else found?.quads.orEmpty()
            if (!done) return@launch
            if (found == null) message = "There's no printed text there. On a scanned page, use the highlighter."
            else if (again) unhighlight(onPage, highlights, found.quads)
            else change(added = Marks(notes = listOf(ReviewStore.highlight(found.text, found.quads, color))))
        }
    }

    /** Takes the highlight off the text at [selected]; the rest of each highlight it is in stays, in its colour. */
    private suspend fun unhighlight(onPage: Int, highlights: List<TextAnnotation>, selected: List<List<Float>>) {
        val removed = ArrayList<TextAnnotation>()
        val left = ArrayList<TextAnnotation>()
        for (note in highlights) {
            val runs = TextHighlights.remaining(ReviewStore.quadsOf(note), selected) ?: continue
            removed += note
            for (run in runs) pdf.within(onPage, run)?.let { left += ReviewStore.highlight(it.text, it.quads, note.backgroundColor) }
        }
        if (onPage == page && marks.notes.containsAll(removed)) change(Marks(notes = removed), Marks(notes = left))
    }

    override fun onCommentAt(x: Float, y: Float) { card = Card.NewComment(x, y) }
    override fun onOpenNote(note: TextAnnotation) { card = Card.Note(note) }
    override fun onCommentHeld() { message = "To move a comment, hold it, then drag it before you lift." }
    override fun onPlace(scale: Float, top: Float) { pageScale = scale; pageTop = top }
    override fun onSelection(marks: Marks) { selection = marks }
    override fun onTurn(by: Int) { if (page + by in 0 until pdf.pageCount) turnTo(page + by) }

    override fun onNeedPicture(width: Float, clip: Rect, whole: Boolean) {
        val onPage = page
        val job = scope.launch {
            val bitmap = pdf.render(onPage, width, clip) ?: return@launch
            if (onPage == page) view?.picture(bitmap, width, clip, whole)
        }
        // Only the newest close-up matters; the whole page is always wanted
        if (!whole) { drawing?.cancel(); drawing = job }
    }
}

@Composable
internal fun ReviewPage(open: DocumentsUi.Open) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ReviewStore(context) }
    var session by remember { mutableStateOf<ReviewSession?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    var missing by remember { mutableStateOf<ReviewDocument?>(null) }
    var attempt by remember { mutableStateOf(0) }

    LaunchedEffect(attempt) {
        val document = store.document(open.documentId)
        missing = null
        problem = when {
            document == null -> "This document isn't on this tablet any more."
            !document.file.isFile -> {
                missing = document
                "The PDF itself isn't on this tablet. Your marks are safe."
            }
            else -> try {
                session = ReviewSession(store, document, ReviewPdf.open(document.file), open.page ?: store.lastPage(document.id), scope)
                null
            } catch (e: UnreadablePdf) {
                e.message
            }
        }
    }
    // Closed after the page has gone, on a scope that outlives it
    DisposableEffect(Unit) { onDispose { session?.let { ReviewStore.saving.launch { it.pdf.close() } } } }

    val window = rememberWindowSize()
    Popup(
        popupPositionProvider = ScreenTopLeft, onDismissRequest = DocumentsUi::closeDocument,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = false, clippingEnabled = false)
    ) {
        BoxWithConstraints(window.background(Color.White)) {
            val now = session
            if (now == null) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(problem ?: "Opening…", fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary)
                    if (problem != null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        EinkSecondaryButton(text = "Home", onClick = DocumentsUi::close)
                        EinkSecondaryButton(text = "Documents", width = 130.dp, onClick = DocumentsUi::open)
                        val lost = missing
                        val email = remember { DriveDocsAuth.account(context) }
                        if (lost?.driveId != null && email != null) EinkPrimaryButton(text = "Get It Again", width = 130.dp, onClick = {
                            problem = null
                            scope.launch {
                                try {
                                    store.fetchAgain(lost, DriveDocuments(context, email))
                                    attempt++
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: UnreadablePdf) {
                                    problem = e.message
                                } catch (e: Exception) {
                                    problem = DriveDocuments.explain(e)
                                }
                            }
                        })
                    }
                }
            } else {
                val wide = maxWidth > maxHeight
                Column(Modifier.fillMaxSize()) {
                    if (wide) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TitlePart(now, Modifier.weight(1f)) { Tools(now) }
                    } else {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { TitlePart(now, Modifier.weight(1f)) {} }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) { Tools(now) }
                    }
                    Line()
                    Box(Modifier.fillMaxWidth().weight(1f).clipToBounds()) {
                        Row(Modifier.fillMaxSize()) {
                            AndroidView(
                                factory = { ReviewPageView(it, now).also(now::attach) },
                                update = {
                                    it.tool = now.tool
                                    it.inkPen = now.pen
                                    it.style = now.style
                                },
                                modifier = Modifier.weight(1f).fillMaxHeight()
                            )
                            if (now.showComments) CommentMargin(now)
                        }
                        BottomBar(now, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }

    session?.let { Cards(it) }
}

/** What the pen goes over in this colour loses its highlight. */
private const val REMOVING = 0xFF9E9E9E.toInt()

private val SHARE_WIDTH = 80.dp

/** Home and Documents, the title, [middle], the page arrows, the comments and Share. */
@Composable
private fun TitlePart(session: ReviewSession, title: Modifier, middle: @Composable () -> Unit) {
    Row(title, verticalAlignment = Alignment.CenterVertically) {
        ExitButtons(onHome = DocumentsUi::close, onDocuments = DocumentsUi::open)
        Text(
            session.document.title, fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary,
            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 12.dp)
        )
    }
    middle()
    IconTap(rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowLeft), "Previous page", enabled = session.page > 0) { session.onTurn(-1) }
    Text(
        "${session.page + 1} / ${session.pdf.pageCount}", fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary, textAlign = TextAlign.Center,
        modifier = Modifier.noRippleClickable { session.card = ReviewSession.Card.GoTo }.padding(vertical = 12.dp, horizontal = 4.dp)
            .semantics { contentDescription = "Page ${session.page + 1} of ${session.pdf.pageCount}, go to a page" }
    )
    IconTap(rememberVectorPainter(Icons.AutoMirrored.Filled.KeyboardArrowRight), "Next page", enabled = session.page < session.pdf.pageCount - 1) { session.onTurn(1) }
    IconTap(
        rememberVectorPainter(Icons.AutoMirrored.Filled.Comment), if (session.showComments) "Hide comments" else "Show comments",
        selected = session.showComments, onClick = session::toggleComments
    )
    // The whole corner of the bar, up to the screen's edges: easy to hit
    Box(
        Modifier.size(SHARE_WIDTH, REVIEW_BAR_HEIGHT).noRippleClickable { session.card = ReviewSession.Card.Export },
        contentAlignment = Alignment.Center
    ) { Icon(painterResource(R.drawable.share_40px), contentDescription = "Export marked-up copy", tint = EInkTheme.Colors.primary, modifier = Modifier.size(32.dp)) }
}

/** What can be done with the lasso's selection, or a message that goes by itself. */
@Composable
private fun BottomBar(session: ReviewSession, modifier: Modifier) {
    val chosen = session.selection
    val message = session.message
    if (message != null) LaunchedEffect(message) { delay(5000); session.message = null }
    if (chosen.isEmpty && message == null) return
    Row(
        modifier.padding(16.dp).background(EInkTheme.Colors.primary, RoundedCornerShape(8.dp)).padding(1.dp)
            .background(Color.White, RoundedCornerShape(7.dp)).padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        if (chosen.isEmpty) Text(message.orEmpty(), fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary)
        else {
            EinkSecondaryButton(text = "Done", onClick = { session.clearSelection() })
            DeleteButton { session.change(removed = chosen) }
            EinkSecondaryButton(text = "+ Task", onClick = {
                session.card = ReviewSession.Card.NewTask(chosen.notes.joinToString(" ") { it.content })
            })
        }
    }
}

@Composable
private fun Cards(session: ReviewSession) {
    val close = { session.card = null }
    when (val card = session.card) {
        null -> Unit
        is ReviewSession.Card.NewComment -> CommentCard("New comment", "", onClose = close, onSave = { text ->
            session.change(added = Marks(notes = listOf(ReviewStore.comment(text, card.x, card.y))))
            close()
        })
        is ReviewSession.Card.Note -> {
            val note = card.note
            val delete = { session.change(removed = Marks(notes = listOf(note))); close() }
            if (note.sourceType == ReviewStore.COMMENT) CommentCard(
                "Comment", note.content, onClose = close, onDelete = delete,
                onTask = { text -> session.card = ReviewSession.Card.NewTask(text) },
                onSave = { text ->
                    if (text != note.content) session.change(
                        removed = Marks(notes = listOf(note)), added = Marks(notes = listOf(note.copy(content = text, updatedAt = java.util.Date())))
                    )
                    close()
                }
            ) else Card(close) {
                CardTitle("Highlighted text")
                Text(note.content, fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary, maxLines = 10, overflow = TextOverflow.Ellipsis)
                Buttons {
                    EinkSecondaryButton(text = "Close", onClick = close)
                    DeleteButton(delete)
                    EinkPrimaryButton(text = "+ Task", onClick = { session.card = ReviewSession.Card.NewTask(note.content) })
                }
            }
        }
        is ReviewSession.Card.NewTask -> TaskCard(session, card.text, close)
        ReviewSession.Card.Export -> ExportCard(session, close)
        ReviewSession.Card.GoTo -> GoToCard(session, close)
    }
}

@Composable
private fun CardTitle(text: String) =
    Text(text, fontSize = EInkTheme.Typography.titleMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary)

/** Delete as a bin, in the shape of the buttons beside it. */
@Composable
private fun DeleteButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(EInkTheme.ModernDialog.PrimaryButton.cornerRadius)
    Box(
        Modifier.size(56.dp, EInkTheme.Button.height).background(EInkTheme.ModernDialog.background, shape)
            .border(EInkTheme.ModernDialog.borderWidth, EInkTheme.ModernDialog.borderColor, shape).noRippleClickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(Icons.Default.Delete, contentDescription = "Delete", tint = EInkTheme.Colors.primary, modifier = Modifier.size(24.dp)) }
}

/** A text field with a microphone, ready to type in; spoken words go where the cursor is. */
@Composable
private fun SpeakableField(state: MutableState<TextFieldValue>, hint: String, minHeight: Int, maxHeight: Int = 220) {
    var value by state
    var listening by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val typing = LocalCardTyping.current
    val target = remember {
        TypingTarget(
            read = { value },
            edit = { op -> value = op(value) },
            focus = { runCatching { focus.requestFocus() } },
            enter = { value = typeInto(value, "\n") }
        )
    }
    val touches = typingField(typing, target, isFallback = true)
    // The app's keyboard opens with the card. The system one, when chosen, opens only for the window in
    // front, and a card that has just appeared isn't that yet: wait for it, then ask until it is up
    val window = LocalWindowInfo.current
    val keyboard = LocalSoftwareKeyboardController.current
    val keyboardUp by rememberUpdatedState(keyboardHeight() > 0.dp)
    LaunchedEffect(Unit) {
        typing?.openFor(target)
        withTimeoutOrNull(1500) { snapshotFlow { window.isWindowFocused }.first { it } }
        runCatching { focus.requestFocus() }
        repeat(4) {
            if (!CardTyping.useSystem || keyboardUp || listening) return@LaunchedEffect
            keyboard?.show()
            delay(200)
        }
    }
    if (listening) VoiceInputDialog(
        onTextReceived = { words -> value = dictateInto(value, words, atCursor = true); listening = false },
        onDismiss = { listening = false }
    )
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value, onValueChange = { value = it }, interactionSource = touches,
            modifier = Modifier.weight(1f).heightIn(min = minHeight.dp, max = maxHeight.dp).focusRequester(focus)
                .onFocusChanged { if (it.isFocused) typing?.cursorIn(target) },
            placeholder = { Text(hint, color = EInkTheme.TextField.hintColor) },
            textStyle = TextStyle(fontSize = EInkTheme.Typography.bodyLarge),
            colors = fieldColors()
        )
        if (typing != null) KeyboardToggle(typing)
        // The panel has its own microphone
        if (typing == null || CardTyping.useSystem) Box(Modifier.size(EInkTheme.Global.touchTarget).noRippleClickable { listening = true }, contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Mic, contentDescription = "Speak", tint = EInkTheme.Colors.primary, modifier = Modifier.size(28.dp))
        }
    }
}

@Composable
private fun fieldColors() = TextFieldDefaults.outlinedTextFieldColors(
    textColor = EInkTheme.TextField.textColor, backgroundColor = EInkTheme.ModernDialog.background, cursorColor = EInkTheme.Colors.primary,
    focusedBorderColor = EInkTheme.TextField.focusedBorderColor, unfocusedBorderColor = EInkTheme.TextField.borderColor
)

@Composable
internal fun CommentCard(
    title: String, text: String, onClose: () -> Unit, onSave: (String) -> Unit, onDelete: (() -> Unit)? = null, onTask: ((String) -> Unit)? = null
) {
    val state = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val field by state
    val words = field.text.trim()
    Card(onClose) {
        CardTitle(title)
        SpeakableField(state, "Type or speak your comment", 120)
        Buttons {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (onDelete != null) DeleteButton(onDelete)
                // Saved first, so words just typed aren't lost to the task
                if (onTask != null) EinkSecondaryButton(text = "+ Task", enabled = words.isNotEmpty(), onClick = { onSave(words); onTask(words) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EinkSecondaryButton(text = "Cancel", onClick = onClose)
                EinkPrimaryButton(text = "Save", enabled = words.isNotEmpty(), onClick = { onSave(words) })
            }
        }
    }
}

/** The title's length on the Tasks page; the rest of a long text goes in the task's notes. */
internal fun taskWords(text: String, max: Int): Pair<String, String> {
    val whole = text.replace(Regex("\\s+"), " ").trim()
    if (whole.length <= max) return whole to ""
    val cut = whole.take(max - 1).let { it.substringBeforeLast(' ', it) }.trimEnd()
    return "$cut…" to whole
}

@Composable
private fun TaskCard(session: ReviewSession, text: String, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember { LocalDate.now() }
    val state = remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    val field by state
    var day by remember { mutableStateOf(today) }
    var pickingDay by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun save() {
        saving = true
        val (title, rest) = taskWords(field.text, EInkTheme.TasksTab.typedTextMaxLength)
        val link = DocumentLink.line(session.document.title, session.document.id, session.page)
        FullScreenState.exitThen {
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    val tasks = TaskRepository(context.applicationContext)
                    val result = tasks.addConvertedTasksToDate(
                        tasks = listOf(ConvertedTask(text = title, targetDateOverride = day.toString())),
                        defaultTargetDate = day.toString(), canvasHeight = GlobalAppSettings.tasksCanvasHeight
                    )
                    result.taskIds.firstOrNull()?.takeIf { result.tasksAdded > 0 }
                        ?.also { tasks.setTaskNotes(it, listOf(rest, link).filter { part -> part.isNotEmpty() }.joinToString("\n\n")) } != null
                }
                saving = false
                if (added) {
                    MainScreenRequests.request(MainScreenRequest.ReloadTasks)
                    session.clearSelection()
                    session.message = "Task added. Its card opens this page."
                    onClose()
                } else problem = "The task couldn't be added to that day. Try another day."
            }
        }
    }

    Card(onClose) {
        CardTitle("Make a task")
        SpeakableField(state, "What needs doing?", 72, maxHeight = 160)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((label, date) in listOf("Today" to today, "Tomorrow" to today.plusDays(1))) {
                if (day == date) EinkPrimaryButton(text = label, onClick = { day = date }) else EinkSecondaryButton(text = label, onClick = { day = date })
            }
            val other = day != today && day != today.plusDays(1)
            val label = if (other) java.time.format.DateTimeFormatter.ofPattern("d MMM", java.util.Locale.getDefault()).format(day) else "Pick a Day"
            if (other) EinkPrimaryButton(text = label, onClick = { pickingDay = true }) else EinkSecondaryButton(text = label, onClick = { pickingDay = true })
        }
        problem?.let { Text(it, fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary) }
        Buttons {
            EinkSecondaryButton(text = "Cancel", onClick = onClose)
            EinkPrimaryButton(text = "Add Task", enabled = field.text.isNotBlank() && !saving, onClick = ::save)
        }
    }
    if (pickingDay) TaskDatePickerDialog(
        title = "Task day", currentDate = day.toString(), actionButtonLabel = "Choose",
        onDateSelected = { day = LocalDate.parse(it); pickingDay = false }, onDismiss = { pickingDay = false }
    )
}

@Composable
private fun ExportCard(session: ReviewSession, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val email = remember { DriveDocsAuth.account(context) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    fun export(job: suspend () -> String?) {
        if (working) return
        working = true
        result = null
        scope.launch {
            result = try {
                job()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("Documents", "Export failed", e)
                "The copy couldn't be made. Check the tablet's free space and try again."
            }
            working = false
            if (result == null) onClose()
        }
    }

    Card(onClose, width = 580.dp) {
        CardTitle("Export marked-up copy")
        Text(
            "Makes a new PDF with your marks and comments in it. The original isn't changed.",
            fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (email != null) ExportButton(painterResource(R.drawable.ic_google_drive), "Google Drive", !working) {
                export {
                    val copy = ReviewShare.make(context, session.store, session.document, ReviewShare.UPLOADS)
                    ReviewShare.sendToDrive(context, copy, email)
                    "On its way to the DoodleFolio/Reviewed folder in Google Drive. Without a connection, it goes when there is one."
                }
            }
            ExportButton(rememberVectorPainter(Icons.Default.TabletAndroid), "This tablet", !working) {
                export { "Saved in Documents/DoodleFolio/Reviewed as ${ReviewShare.saveOnTablet(context, ReviewShare.make(context, session.store, session.document))}" }
            }
            ExportButton(painterResource(R.drawable.share_40px), "Share", !working) {
                export {
                    FileShare.share(context, listOf(android.net.Uri.fromFile(ReviewShare.make(context, session.store, session.document))), DriveItem.PDF)
                    null
                }
            }
        }
        (if (working) "Making the copy…" else result)?.let {
            Text(it, fontSize = EInkTheme.Typography.bodyLarge, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary)
        }
        Buttons { EinkSecondaryButton(text = "Close", onClick = onClose) }
    }
}

/** One place for the copy to go: its icon and name. They share the card's width. */
@Composable
private fun RowScope.ExportButton(icon: Painter, text: String, enabled: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(EInkTheme.ModernDialog.PrimaryButton.cornerRadius)
    val color = if (enabled) EInkTheme.Colors.primary else EInkTheme.Button.disabledTextColor
    Row(
        Modifier.weight(1f).height(56.dp)
            .then(
                if (enabled) Modifier.background(EInkTheme.ModernDialog.background, shape).border(EInkTheme.ModernDialog.borderWidth, EInkTheme.ModernDialog.borderColor, shape)
                else Modifier.disabledButtonLook()
            )
            .noRippleClickable(enabled = enabled, onClick = onClick),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(26.dp))
        Text(text, fontWeight = FontWeight.Bold, fontSize = EInkTheme.Button.fontSize, color = color, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
    }
}

@Composable
private fun GoToCard(session: ReviewSession, onClose: () -> Unit) {
    var field by remember { mutableStateOf("") }
    var marked by remember { mutableStateOf<List<Int>?>(null) }
    LaunchedEffect(Unit) { marked = session.store.markedPages(session.document.id) }
    val page = field.toIntOrNull()?.takeIf { it in 1..session.pdf.pageCount }
    fun go(to: Int) { session.turnTo(to); onClose() }
    Card(onClose) {
        CardTitle("Go to page")
        OutlinedTextField(
            value = field, onValueChange = { new -> field = new.filter(Char::isDigit).take(5) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("1 to ${session.pdf.pageCount}", color = EInkTheme.TextField.hintColor) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), colors = fieldColors()
        )
        marked?.takeIf { it.isNotEmpty() }?.let { pages ->
            Text("Pages with marks", fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary)
            Column(Modifier.heightIn(max = 220.dp).verticalScrolling(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                pages.chunked(6).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        row.forEach { EinkSecondaryButton(text = "${it + 1}", onClick = { go(it) }, width = 56.dp) }
                    }
                }
            }
        }
        Buttons {
            EinkSecondaryButton(text = "Cancel", onClick = onClose)
            EinkPrimaryButton(text = "Go", enabled = page != null, onClick = { page?.let { go(it - 1) } })
        }
    }
}

@Composable
private fun Modifier.verticalScrolling(): Modifier =
    this.then(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()))
