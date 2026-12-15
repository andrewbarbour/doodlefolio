package com.boox.day.data.db

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.boox.day.editor.utils.Pen
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Date

/** v38: a task's notes and the notes last synced with Google Tasks. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class Migration37To38Test {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var dbFile: File
    private var room: AppDatabase? = null

    @Before
    fun setUp() {
        dbFile = File(context.filesDir, "migration-37-38.db")
        deleteDbFiles()
    }

    @After
    fun tearDown() {
        room?.close()
        room = null
        deleteDbFiles()
    }

    private fun deleteDbFiles() {
        listOf("", "-wal", "-shm", "-journal").forEach { File(dbFile.path + it).delete() }
    }

    @Test
    fun migrate37To38AddsEmptyNotesAndReadsGoogleListsAgain() {
        createAtVersion(37) { db ->
            db.execSQL(
                "INSERT INTO Page (id, scroll, notebookId, background, backgroundType, parentFolderId, linkedEventId, createdAt, updatedAt) " +
                    "VALUES ('task-page', 0, NULL, 'blank', 'native', NULL, NULL, 1000, 2000)"
            )
            db.execSQL(
                "INSERT INTO task (id, dayDate, taskPageIndex, rowIndex, pageId, isCompleted, priority, typedText, " +
                    "recognizedText, convertedText, parentTaskId, migrationCount, originalDate, lastMigratedAt, " +
                    "estimatedMinutes, dueDate, templateId, dueDay, reminderMinuteOfDay, syncTaskId, createdAt, updatedAt) " +
                    "VALUES ('task-1', '2026-12-15', 0, 1, 'task-page', 0, 'A', 'Call Ana', NULL, NULL, NULL, 0, " +
                    "NULL, NULL, NULL, NULL, NULL, '2026-12-15', 540, 'sync-task-1', 1000, 2000)"
            )
            db.execSQL(
                "INSERT INTO task_sync_link (taskId, provider, accountEmail, serverUrl, listId, remoteId, remoteVersion, syncedTitle, " +
                    "syncedCompleted, syncedDueDay, contentHash, remoteUndated, syncedAt, keptOnTablet) " +
                    "VALUES ('task-1', 'GOOGLE_TASKS', 'me@gmail.com', '', 'list-g', 'r-1', 'v1', 'Call Ana', 0, '2026-12-15', 'h', 0, 1, 0)"
            )
            db.execSQL(
                "INSERT INTO task_sync_list (provider, accountEmail, serverUrl, listId, title, isDefaultForNew, pullCursor) " +
                    "VALUES ('GOOGLE_TASKS', 'me@gmail.com', '', 'list-g', 'My Tasks', 1, '2026-12-14T10:00:00Z')"
            )
            db.execSQL(
                "INSERT INTO task_sync_list (provider, accountEmail, serverUrl, listId, title, isDefaultForNew, pullCursor) " +
                    "VALUES ('CALDAV', 'me', 'https://dav.example', 'list-c', 'Home', 0, 'ctag-7')"
            )
        }

        val migrated = openMigrated(MIGRATION_37_38)

        // Everything stays; the task has no notes yet, and its link has none synced (unknown)
        val task = migrated.taskDao().getById("task-1")!!
        assertEquals("Call Ana", task.typedText)
        assertEquals(540, task.reminderMinuteOfDay)
        assertNull(task.notes)
        val link = migrated.taskSyncDao().getLink("task-1")!!
        assertEquals("v1", link.remoteVersion)
        assertNull(link.syncedNotes)
        // Google lists are read from the start once, so notes already there come in; others keep their place
        val lists = migrated.taskSyncDao().getListsFor("GOOGLE_TASKS", "me@gmail.com", "") +
            migrated.taskSyncDao().getListsFor("CALDAV", "me", "https://dav.example")
        assertEquals(mapOf("list-g" to null, "list-c" to "ctag-7"), lists.associate { it.listId to it.pullCursor })

        // Notes can be written and read back
        migrated.taskDao().setNotes("task-1", "Ask about Sunday")
        assertEquals("Ask about Sunday", migrated.taskDao().getById("task-1")!!.notes)
    }

    @Test
    fun migrate29Through38EndToEndMatchesTheEntities() {
        createAtVersion(29) { db ->
            db.execSQL(
                "INSERT INTO Page (id, scroll, notebookId, background, backgroundType, parentFolderId, linkedEventId, createdAt, updatedAt) " +
                    "VALUES ('legacy-page', 0, NULL, 'blank', 'native', NULL, NULL, 100, 200)"
            )
        }

        // Room checks every table against its entity when it opens the migrated file
        val migrated = openMigrated(
            MIGRATION_29_30, MIGRATION_30_31, MIGRATION_31_32, MIGRATION_32_33,
            MIGRATION_33_34, MIGRATION_34_35, MIGRATION_35_36, MIGRATION_36_37, MIGRATION_37_38
        )

        assertNotNull(migrated.pageDao().getById("legacy-page"))
    }

    private fun createAtVersion(version: Int, seed: (SupportSQLiteDatabase) -> Unit) {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(dbFile.absolutePath)
            .callback(object : SupportSQLiteOpenHelper.Callback(version) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    schemaStatements(version).forEach(db::execSQL)
                    if (version >= 30) TaskSyncSchema.createTriggers(db)
                    if (version >= 36) DeviceSyncSchema.createTriggers(db)
                }

                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()
        FrameworkSQLiteOpenHelperFactory().create(config).use { helper ->
            seed(helper.writableDatabase)
        }
    }

    private fun openMigrated(vararg migrations: androidx.room.migration.Migration): AppDatabase =
        Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(*migrations)
            .addCallback(TaskSyncSchema.CALLBACK)
            .addCallback(BooxNoteLinkSchema.CALLBACK)
            .addCallback(DeviceSyncSchema.CALLBACK)
            .addCallback(TaskInkSchema.CALLBACK)
            .allowMainThreadQueries()
            .build()
            .also {
                room = it
                it.openHelper.writableDatabase
            }

    private fun schemaStatements(version: Int): List<String> {
        val path = "schemas/com.boox.day.data.db.AppDatabase/$version.json"
        val file = listOf(File(path), File("app/$path")).first { it.exists() }
        val database = Json.parseToJsonElement(file.readText()).jsonObject.getValue("database").jsonObject
        val statements = mutableListOf<String>()
        for (entity in database.getValue("entities").jsonArray) {
            val e = entity as JsonObject
            val table = e.getValue("tableName").jsonPrimitive.content
            statements += e.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
            e["indices"]?.jsonArray?.forEach { index ->
                statements += index.jsonObject.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table)
            }
        }
        database["views"]?.jsonArray?.forEach { view ->
            val v = view.jsonObject
            statements += v.getValue("createSql").jsonPrimitive.content.replace("\${VIEW_NAME}", v.getValue("viewName").jsonPrimitive.content)
        }
        database.getValue("setupQueries").jsonArray.forEach { statements += it.jsonPrimitive.content }
        return statements
    }
}
