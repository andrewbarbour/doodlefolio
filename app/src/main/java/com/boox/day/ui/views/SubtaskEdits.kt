package com.boox.day.ui.views

import com.boox.day.data.db.Task
import com.boox.day.data.db.TaskRepository
import com.boox.day.data.db.TaskRepository.SubtaskResult
import com.boox.day.editor.TasksCanvasRefresh
import com.boox.day.editor.ui.SubtaskActions
import com.boox.day.ocr.TaskTextIndexer
import com.boox.day.ui.FullScreenState
import com.boox.day.ui.SnackConf
import com.boox.day.ui.SnackState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The task card's Subtasks screen (Dec 2026): add, delete and reorder, one change at a time. Rows are
 * placed on pages of 10, so full screen is left first. [changed] shows the page and the card again;
 * it gets the parent's row id, which is another one when the group had to move up.
 */
internal class SubtaskEdits(
    private val scope: CoroutineScope,
    private val repo: TaskRepository,
    private val canvasHeight: () -> Float,
    private val changed: suspend (oldParentId: String, parentId: String) -> Unit
) {
    private var busy = false

    fun actionsFor(parent: Task) = SubtaskActions(
        onAdd = { words, added ->
            run(parent) {
                val (result, parentId) = repo.addSubtask(parent.id, words, canvasHeight())
                if (result == SubtaskResult.DONE) withContext(Dispatchers.Main) { added() }
                result to parentId
            }
        },
        onMove = { id, up -> run(parent) { repo.moveSubtask(id, up, canvasHeight()) to parent.id } },
        onDelete = { id ->
            run(parent) {
                val subtask = repo.getTaskById(id)?.takeIf { it.parentTaskId == parent.id }
                if (subtask == null) SubtaskResult.FAILED to parent.id
                else {
                    repo.deleteChildTaskAndCompact(subtask, canvasHeight())
                    SubtaskResult.DONE to parent.id
                }
            }
        }
    )

    private fun run(parent: Task, change: suspend () -> Pair<SubtaskResult, String>) {
        if (busy) return
        FullScreenState.exitThen {
            if (busy) return@exitThen  // tapped twice while full screen was closing
            busy = true
            scope.launch {
                try {
                    val (result, parentId) = withContext(Dispatchers.IO) { change() }
                    when (result) {
                        SubtaskResult.DONE -> {
                            TasksCanvasRefresh.request()
                            changed(parent.id, parentId)
                            withContext(Dispatchers.IO) {
                                repo.getTaskById(parentId)?.let {
                                    TaskTextIndexer.getInstanceOrNull()?.indexNow(it.dayDate, it.taskPageIndex, it.pageId)
                                }
                            }
                        }
                        SubtaskResult.PAGE_FULL -> problem("This page is full. Delete or move a task to make room.")
                        SubtaskResult.FAILED -> problem("The tasks changed or are still saving. Please try again.")
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    problem("The subtasks couldn't be changed. Please try again.")
                } finally {
                    busy = false
                }
            }
        }
    }

    private fun problem(text: String) {
        SnackState.globalSnackFlow.tryEmit(SnackConf(text = text, duration = SnackConf.DURATION_ERROR))
    }
}
