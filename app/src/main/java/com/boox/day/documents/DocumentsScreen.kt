package com.boox.day.documents

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Icon
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.boox.day.R
import com.boox.day.diagnostics.Log
import com.boox.day.ui.ScreenTopLeft
import com.boox.day.ui.components.EinkPrimaryButton
import com.boox.day.ui.components.EinkSecondaryButton
import com.boox.day.ui.noRippleClickable
import com.boox.day.ui.theme.EInkTheme
import com.boox.day.ui.theme.InkaTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The Documents page (Dec 2026, owner): PDFs and Google Docs to read and mark up. MainScreen knows it only through AppOverlays. */
object DocumentsUi {
    /** An open document; [page] null: where it was left. [alone]: opened from a task, so closing it goes back there. */
    data class Open(val documentId: String, val page: Int?, val alone: Boolean)

    var isOpen by mutableStateOf(false)
        private set
    var document by mutableStateOf<Open?>(null)
        private set

    fun open() { document = null; isOpen = true }
    fun show(documentId: String) { document = Open(documentId, null, alone = false); isOpen = true }
    fun openAt(target: DocumentLink.Target) { document = Open(target.documentId, target.page, alone = true); isOpen = true }
    fun closeDocument() { if (document?.alone == true) close() else document = null }
    fun close() { isOpen = false; document = null }
}

@Composable
fun DocumentsHost() {
    if (!DocumentsUi.isOpen) return
    InkaTheme {
        when (val open = DocumentsUi.document) {
            null -> DocumentsPage()
            else -> androidx.compose.runtime.key(open) { ReviewPage(open) }
        }
    }
}

/** The list: what is on the tablet, then what else is in the Drive folder. */
internal class DocumentList(val onTablet: List<Row>, val inFolder: List<DriveItem>) {
    /** [newer]: the version now in the folder, when nobody has fetched it yet. */
    class Row(val document: ReviewDocument, val newer: DriveItem?)

    companion object {
        fun of(local: List<ReviewDocument>, remote: List<DriveItem>): DocumentList {
            val versions = local.filter { it.driveId != null }.groupBy({ it.driveId }, { it.driveVersion })
            val newestCopy = local.filter { it.driveId != null }.groupBy { it.driveId }.mapValues { (_, copies) -> copies.first().id }
            return DocumentList(
                local.map { doc ->
                    Row(doc, remote.firstOrNull { it.id == doc.driveId && it.version !in versions[doc.driveId].orEmpty() && newestCopy[doc.driveId] == doc.id })
                },
                remote.filter { it.id !in versions }
            )
        }
    }
}

@Composable
private fun DocumentsPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { ReviewStore(context) }
    val account = remember { DriveDocsAuth.account(context) }
    var folder by remember { mutableStateOf(store.folder) }
    var local by remember { mutableStateOf<List<ReviewDocument>?>(null) }
    var remote by remember { mutableStateOf(store.folderList) }
    var refresh by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf<String?>(null) }
    var picking by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ReviewDocument?>(null) }

    LaunchedEffect(refresh) { local = store.documents() }
    LaunchedEffect(folder, refresh) {
        val from = folder ?: return@LaunchedEffect
        val email = account ?: return@LaunchedEffect
        try {
            val listed = DriveDocuments(context, email).documents(from.id)
            store.folderList = listed
            remote = listed
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("Documents", "Folder not listed: ${e.javaClass.simpleName}")
            message = DriveDocuments.explain(e)
        }
    }

    /** Runs one job at a time, saying [what] while it goes on and what went wrong after. */
    fun run(what: String, job: suspend () -> Unit) {
        if (working != null) return
        working = what
        message = null
        scope.launch {
            try {
                job()
            } catch (e: CancellationException) {
                throw e
            } catch (e: UnreadablePdf) {
                message = e.message
            } catch (e: Exception) {
                Log.w("Documents", "$what failed: ${e.javaClass.simpleName}")
                message = DriveDocuments.explain(e)
            } finally {
                working = null
            }
        }
    }

    fun fetch(item: DriveItem) {
        val email = account ?: return
        run("Getting “${item.title}”…") {
            val document = store.add(item.title, item.id, item.version) { DriveDocuments(context, email).download(item, it) }
            DocumentsUi.show(document.id)
        }
    }

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        when (val status = DriveDocsAuth.consentResult(context, result.data)) {
            is DriveDocsAuth.Status.Granted -> picking = true
            is DriveDocsAuth.Status.Failed -> message = "${status.reason}."
            else -> message = "Google Drive wasn't allowed."
        }
    }
    fun connect() {
        val email = account
        if (email == null) {
            message = "Sign in to Google first: Settings, then Calendar accounts."
            return
        }
        run("Connecting to Google…") {
            when (val status = DriveDocsAuth.check(context, email)) {
                is DriveDocsAuth.Status.Granted -> picking = true
                is DriveDocsAuth.Status.NeedsConsent -> consent.launch(IntentSenderRequest.Builder(status.pendingIntent).build())
                is DriveDocsAuth.Status.Failed -> message = "${status.reason}."
            }
        }
    }

    val addFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) run("Adding the PDF…") { DocumentsUi.show(store.addFromTablet(uri).id) }
    }

    val window = rememberWindowSize()
    Popup(
        popupPositionProvider = ScreenTopLeft, onDismissRequest = DocumentsUi::close,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = false, clippingEnabled = false)
    ) {
        Column(window.background(Color.White).padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Documents", fontSize = EInkTheme.Typography.titleLarge, fontWeight = FontWeight.Bold,
                    color = EInkTheme.Colors.primary, modifier = Modifier.weight(1f)
                )
                EinkSecondaryButton(text = "Add PDF", onClick = { addFile.launch(arrayOf(DriveItem.PDF)) })
                Spacer(Modifier.width(8.dp))
                IconTap(rememberVectorPainter(Icons.Default.Close), "Close", onClick = DocumentsUi::close)
            }
            Line()
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val from = folder
                Text(
                    if (from == null) "Choose a Google Drive folder, and its PDFs and Google Docs are listed here."
                    else "Google Drive folder: ${from.name}",
                    fontSize = EInkTheme.Typography.bodyMedium, color = EInkTheme.Colors.primary,
                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                )
                if (from != null) {
                    EinkSecondaryButton(text = "Refresh", onClick = { message = null; refresh++ })
                    Spacer(Modifier.width(8.dp))
                }
                EinkSecondaryButton(text = if (from == null) "Choose Folder" else "Change Folder", onClick = ::connect, width = 140.dp)
            }
            (working ?: message)?.let {
                Text(it, fontSize = EInkTheme.Typography.bodyMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary, modifier = Modifier.padding(bottom = 8.dp))
            }
            val list = local?.let { DocumentList.of(it, if (folder == null) emptyList() else remote) } ?: return@Column
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                if (list.onTablet.isNotEmpty()) item { Heading("On this tablet") }
                items(list.onTablet, key = { it.document.id }) { row ->
                    val doc = row.document
                    val count = store.pageCount(doc.id)
                    DocumentRow(
                        title = doc.title,
                        note = listOfNotNull(
                            if (count > 0) "Page ${store.lastPage(doc.id) + 1} of $count" else null,
                            "last opened or marked ${day(doc.updatedAt)}".takeIf { count > 0 } ?: "Added ${day(doc.updatedAt)}"
                        ).joinToString(", "),
                        onOpen = { if (working == null) DocumentsUi.show(doc.id) },
                    ) {
                        IconTap(rememberVectorPainter(Icons.Default.Delete), "Remove ${doc.title}") { removing = doc }
                    }
                    row.newer?.let { newer ->
                        Row(Modifier.fillMaxWidth().padding(start = 48.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "This has changed in Google Drive since you got it. Your marks stay on this copy.",
                                fontSize = EInkTheme.Typography.bodySmall, color = EInkTheme.Colors.primary, modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            EinkSecondaryButton(text = "Get New Version", onClick = { fetch(newer) }, width = 160.dp)
                        }
                    }
                }
                if (list.inFolder.isNotEmpty()) item { Heading("In ${folder?.name}") }
                items(list.inFolder, key = { it.id }) { item ->
                    DocumentRow(
                        title = item.title,
                        note = (if (item.isGoogleDoc) "Google Doc" else "PDF") + ", changed ${day(item.modified)}. Tap to open and keep a copy here.",
                        onOpen = { fetch(item) }
                    ) {}
                }
                if (list.onTablet.isEmpty() && list.inFolder.isEmpty() && working == null) item {
                    Text(
                        if (folder == null) "No documents yet. Choose a folder, or tap Add PDF for a file already on this tablet."
                        else "There are no PDFs or Google Docs in this folder.",
                        fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary, modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            }
        }
    }

    // Beside the page's Popup, not in it: a Popup inside a Popup gets its position counted twice
    if (picking && account != null) FolderPicker(
        drive = remember { DriveDocuments(context, account) },
        onPick = { picked ->
            picking = false
            message = null
            store.folder = picked
            remote = emptyList()
            folder = picked
        },
        onClose = { picking = false }
    )
    removing?.let { doc ->
        Card(onClose = { removing = null }) {
            Text("Remove “${doc.title}”?", fontSize = EInkTheme.Typography.titleMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary)
            Text(
                "This deletes the tablet's copy and every mark on it. It can't be undone." +
                    if (doc.driveId != null) " The file in Google Drive stays." else "",
                fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary
            )
            Buttons {
                EinkSecondaryButton(text = "Cancel", onClick = { removing = null })
                EinkPrimaryButton(text = "Remove", onClick = {
                    removing = null
                    scope.launch { store.remove(doc.id); refresh++ }
                })
            }
        }
    }
}

@Composable
private fun DocumentRow(title: String, note: String, onOpen: () -> Unit, trailing: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f).noRippleClickable(onClick = onOpen).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(R.drawable.ic_file_document), null, Modifier.size(32.dp), tint = EInkTheme.Colors.primary)
            Column(Modifier.padding(start = 16.dp)) {
                Text(title, fontSize = EInkTheme.Typography.bodyLarge, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(note, fontSize = EInkTheme.Typography.bodySmall, color = EInkTheme.Colors.primary)
            }
        }
        trailing()
    }
}

/** Walks through the Drive's folders to the one to list. */
@Composable
private fun FolderPicker(drive: DriveDocuments, onPick: (DriveFolder) -> Unit, onClose: () -> Unit) {
    val myDrive = remember { DriveFolder(DriveDocuments.ROOT, "My Drive") }
    val shared = remember { DriveFolder(DriveDocuments.SHARED, "Shared with me") }
    val path = remember { mutableStateListOf<DriveFolder>() }
    var folders by remember { mutableStateOf<List<DriveFolder>?>(null) }
    var problem by remember { mutableStateOf<String?>(null) }
    val here = path.lastOrNull()
    LaunchedEffect(here) {
        folders = null
        problem = null
        folders = if (here == null) listOf(myDrive, shared) else try {
            drive.folders(here.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            problem = DriveDocuments.explain(e)
            emptyList()
        }
    }
    Card(onClose) {
        Text(here?.name ?: "Choose a folder", fontSize = EInkTheme.Typography.titleMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary)
        Line()
        LazyColumn(Modifier.fillMaxWidth().height(340.dp)) {
            val shown = folders
            if (shown == null || shown.isEmpty()) item {
                Text(
                    problem ?: if (shown == null) "Loading…" else "No folders in here.",
                    fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary, modifier = Modifier.padding(vertical = 12.dp)
                )
            }
            items(shown.orEmpty(), key = { it.id }) { folder ->
                Text(
                    folder.name, fontSize = EInkTheme.Typography.bodyLarge, color = EInkTheme.Colors.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().noRippleClickable { path += folder }.padding(vertical = 12.dp)
                )
            }
        }
        Line()
        Buttons {
            EinkSecondaryButton(text = if (here == null) "Cancel" else "Back", onClick = { if (here == null) onClose() else path.removeAt(path.lastIndex) })
            EinkPrimaryButton(
                text = "Use This Folder", width = 160.dp, enabled = here != null && here != shared,
                onClick = { if (here != null) onPick(here) }
            )
        }
    }
}

private fun day(millis: Long): String =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()).format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))

// ── Pieces the Documents pages share ──

/**
 * Fills the window, also when it grows while the page is open. A page opened as the file picker
 * closes is measured with the system bars still there, and would leave a strip uncovered.
 */
@Composable
internal fun rememberWindowSize(): Modifier {
    val root = androidx.compose.ui.platform.LocalView.current.rootView
    var size by remember { mutableStateOf(root.width to root.height) }
    androidx.compose.runtime.DisposableEffect(root) {
        val listener = android.view.View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> size = v.width to v.height }
        val insets = android.view.ViewTreeObserver.OnGlobalLayoutListener {
            val seen = android.graphics.Rect().also(root::getWindowVisibleDisplayFrame)
            size = seen.width() to seen.height()
        }
        root.addOnLayoutChangeListener(listener)
        root.viewTreeObserver.addOnGlobalLayoutListener(insets)
        onDispose {
            root.removeOnLayoutChangeListener(listener)
            root.viewTreeObserver.removeOnGlobalLayoutListener(insets)
        }
    }
    val now = size
    return Modifier.layout { measurable, constraints ->
        check(now.first >= 0) // a new size makes a new step, which measures the window again
        val placeable = measurable.measure(constraints)
        layout(placeable.width, placeable.height) { placeable.place(0, 0) }
    }.fillMaxSize()
}

@Composable
internal fun IconTap(icon: Painter, label: String, selected: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier.size(EInkTheme.Global.touchTarget)
            .background(if (selected) EInkTheme.Colors.primary else Color.Transparent, RoundedCornerShape(6.dp))
            .noRippleClickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = label, modifier = Modifier.size(28.dp),
            tint = if (selected) Color.White else if (enabled) EInkTheme.Colors.primary else EInkTheme.Disabled.foreground
        )
    }
}

@Composable
internal fun Line() = Box(Modifier.fillMaxWidth().height(1.dp).background(EInkTheme.Colors.primary))

@Composable
private fun Heading(text: String) = Text(
    text, fontSize = EInkTheme.Typography.bodyMedium, fontWeight = FontWeight.Bold, color = EInkTheme.Colors.primary,
    modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
)

/** The middle of the top [room] pixels: the screen without the keyboard. (The window size given may or may not leave the keyboard out.) */
private data class AboveKeyboard(val room: Int) : androidx.compose.ui.window.PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize
    ) = androidx.compose.ui.unit.IntOffset(
        (windowSize.width - popupContentSize.width) / 2, ((minOf(windowSize.height, room) - popupContentSize.height) / 2).coerceAtLeast(0)
    )
}

/** A card in the middle of the screen, clear of the keyboard; Back or a tap outside closes it. */
@Composable
internal fun Card(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val keyboard = with(androidx.compose.ui.platform.LocalDensity.current) { com.boox.day.ui.components.keyboardHeight().roundToPx() }
    val room = androidx.compose.ui.platform.LocalView.current.rootView.height - keyboard
    Popup(popupPositionProvider = AboveKeyboard(room), onDismissRequest = onClose, properties = PopupProperties(focusable = true)) {
        Column(
            Modifier.width(440.dp)
                .background(EInkTheme.PopupOverlay.background, RoundedCornerShape(EInkTheme.ModernDialog.cornerRadius))
                .border(EInkTheme.PopupOverlay.borderWidth, EInkTheme.PopupOverlay.borderColor, RoundedCornerShape(EInkTheme.ModernDialog.cornerRadius))
                .padding(EInkTheme.PopupOverlay.padding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
internal fun Buttons(content: @Composable () -> Unit) =
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) { content() }
