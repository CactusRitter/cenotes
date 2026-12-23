package com.cenotes.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.DocumentsProvider
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.NetworkType
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import com.ce.kit.CeAppConfig
import com.ce.kit.CeKit
import com.ce.kit.backup.AutoBackup
import com.ce.kit.backup.AutoBackupProblem
import com.ce.kit.backup.AutoBackupSource
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.io.FileNotFoundException

/** A cloud's folder: files on disk, given through Android's own way of sharing folders. */
class FakeCloud : DocumentsProvider() {
    override fun onCreate() = true
    override fun queryRoots(projection: Array<out String>?): Cursor = MatrixCursor(emptyArray())
    private fun file(id: String) = if (id == ROOT) dir else File(dir, id)
    private fun row(c: MatrixCursor, id: String) {
        val f = file(id)
        if (!f.exists()) throw FileNotFoundException(id)
        val values = mapOf<String, Any?>(Document.COLUMN_DOCUMENT_ID to id, Document.COLUMN_DISPLAY_NAME to (if (id == ROOT) "Copias" else f.name), Document.COLUMN_FLAGS to (Document.FLAG_DIR_SUPPORTS_CREATE or if (trashed) 0 else Document.FLAG_SUPPORTS_RENAME))
        c.addRow(c.columnNames.map { values[it] })
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?) = MatrixCursor(projection ?: Columns).also { row(it, documentId) }
    override fun queryChildDocuments(parentDocumentId: String, projection: Array<out String>?, sortOrder: String?): Cursor {
        if (!dir.exists()) throw FileNotFoundException("gone")
        return MatrixCursor(projection ?: Columns).also { c -> dir.list().orEmpty().sorted().forEach { row(c, it) } }
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        if (!dir.exists()) throw FileNotFoundException("gone")
        // The clock of the tests does not move: two copies of the same minute, as some clouds name them.
        var name = displayName
        var n = 1
        while (File(dir, name).exists()) name = displayName.removeSuffix(".zip") + " (${n++}).zip"
        File(dir, name).writeBytes(ByteArray(0))
        return name
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        if (full && 'w' in mode) throw FileNotFoundException("no space")
        return ParcelFileDescriptor.open(file(documentId), ParcelFileDescriptor.parseMode(mode))
    }

    override fun deleteDocument(documentId: String) { file(documentId).delete() }
    override fun isChildDocument(parentDocumentId: String, documentId: String) = true

    companion object {
        const val AUTHORITY = "test.cloud.documents"
        const val ROOT = "root"
        private val Columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_FLAGS)
        lateinit var dir: File
        var full = false
        /** As Drive: a folder in the trash still takes files, but cannot be renamed. */
        var trashed = false
    }
}

/** The copy that makes itself: it is made when it must, it can be restored, and it says so when it cannot be made. */
@RunWith(RobolectricTestRunner::class)
class AutoBackupFolderTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val db = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build()
    private val dao = db.noteDao()
    private val images = ImageStore(context)
    private val settings = SettingsRepository(context)
    private val backup = Backup(context, dao, images, settings)
    private val folder: Uri = DocumentsContract.buildTreeDocumentUri(FakeCloud.AUTHORITY, FakeCloud.ROOT)
    private var damaged = false

    private val source = AutoBackupSource(
        icon = 0,
        write = { file ->
            val r = backup.export(Uri.fromFile(file), includeNotes = true, includeImages = true, includeSettings = true)
            if (damaged) file.writeBytes(file.readBytes().copyOf(40))
            "${r.notes} notes"
        },
        check = { file -> check(backup.inspect(Uri.fromFile(file)).notes) },
        signature = backup::signature,
        isEmpty = backup::isEmpty,
    )

    @Before fun start() {
        CeKit.init(context, CeAppConfig("Cenotes", "0", 0, ""))
        FakeCloud.dir = File(context.cacheDir, "cloud").apply { deleteRecursively(); mkdirs() }
        FakeCloud.full = false
        FakeCloud.trashed = false
        Robolectric.buildContentProvider(FakeCloud::class.java).create(
            ProviderInfo().apply {
                authority = FakeCloud.AUTHORITY
                exported = true
                grantUriPermissions = true
                readPermission = "android.permission.MANAGE_DOCUMENTS"
                writePermission = "android.permission.MANAGE_DOCUMENTS"
            },
        )
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
        AutoBackup.init(context, source)
        AutoBackup.turnOff()
    }

    private fun daily() = WorkManager.getInstance(context).getWorkInfosForUniqueWork("auto_backup").get().filterNot { it.state.isFinished }

    @After fun close() = db.close()

    private fun note(text: String) = runBlocking { dao.insert(Note(title = text, content = text)) }
    private fun run(force: Boolean = false) = runBlocking { AutoBackup.run(force) }
    private fun files() = FakeCloud.dir.list().orEmpty().sorted()
    private fun on() { assertTrue(AutoBackup.turnOn(folder)) }

    @Test fun offUntilAFolderIsChosen() {
        note("a")
        assertTrue(run(force = true))
        assertEquals(emptyList<String>(), files())
        assertFalse(AutoBackup.state.value.on)
    }

    @Test fun theCopyCanBeRestored() = runBlocking {
        images.file("a.jpg").writeText("foto")
        note("uno\n![](a.jpg)"); note("dos")
        on()
        assertTrue(run(force = true))
        val state = AutoBackup.state.value
        assertEquals("Copias", state.folderName)
        assertEquals("2 notes", state.lastWhat)
        assertTrue(state.lastAt > 0 && !state.running && state.problem == null)
        assertFalse(File(context.cacheDir, "auto-backup.zip").exists())
        // On another phone.
        images.file("a.jpg").delete()
        val other = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build()
        val r = Backup(context, other.noteDao(), images, settings).import(Uri.fromFile(File(FakeCloud.dir, files().single())), notes = true, settings = true)
        assertEquals(listOf(2, 1), listOf(r.added, r.images))
        assertEquals("foto", images.file("a.jpg").readText())
        other.close()
    }

    @Test fun onlyWhenSomethingChanged() = runBlocking {
        val id = note("a")
        on()
        run(); run(); run()
        assertEquals(1, files().size)
        assertTrue(AutoBackup.state.value.checkedAt >= AutoBackup.state.value.lastAt)
        for (change in listOf<suspend () -> Unit>(
            { dao.update(dao.get(id)!!.copy(content = "otra cosa")) },
            { dao.update(dao.get(id)!!.copy(pinned = true)) },
            { dao.setLabelColor(dao.labelIdFor("Casa"), 5) },
            { settings.setTransparency(12) },
        )) {
            val before = backup.signature()
            change()
            assertFalse(before == backup.signature())
        }
        run()
        assertEquals(2, files().size)
        run(force = true)
        assertEquals(3, files().size)
    }

    @Test fun nothingToKeepMakesNoCopy() {
        on()
        assertTrue(run(force = true))
        assertEquals(emptyList<String>(), files())
        assertEquals(0L, AutoBackup.state.value.lastAt)
    }

    @Test fun onlyItsOwnOldCopiesGo() {
        val old = (1..9).map { "Cenotes-auto-2025-01-0$it-0300.zip" }
        val others = listOf("Cemail-auto-2025-01-01-0300.zip", "Cenotes-copia-2025-01-01.zip", "foto.jpg")
        (old + others).forEach { File(FakeCloud.dir, it).writeText("x") }
        note("a")
        on(); run(force = true)
        // The six most recent of the old ones and today's.
        assertEquals((others + old.takeLast(6)).sorted(), files().filter { it in old || it in others })
        assertEquals(others.size + AutoBackup.DAYS, files().size)
    }

    @Test fun aFolderThatIsGoneSaysSoEvenIfNothingChanged() {
        note("a")
        on(); run(force = true)
        FakeCloud.dir.deleteRecursively()
        assertFalse(run())
        assertEquals(AutoBackupProblem.NO_FOLDER, AutoBackup.state.value.problem)
        // Seen again after Android closed the app, and gone once the folder is back.
        AutoBackup.init(context, source)
        assertEquals(AutoBackupProblem.NO_FOLDER, AutoBackup.state.value.problem)
        FakeCloud.dir.mkdirs()
        assertTrue(run())
        assertNull(AutoBackup.state.value.problem)
    }

    @Test fun aFolderInTheTrashIsNoFolder() {
        note("a")
        on(); run(force = true)
        FakeCloud.trashed = true
        assertFalse(run(force = true))
        assertEquals(AutoBackupProblem.NO_FOLDER, AutoBackup.state.value.problem)
        assertEquals(1, files().size)
        FakeCloud.trashed = false
        assertTrue(run())
        // A place that never let itself be renamed (the top of a cloud) is not taken for the trash.
        FakeCloud.trashed = true
        on()
        assertTrue(run(force = true))
        assertNull(AutoBackup.state.value.problem)
    }

    @Test fun withoutThePermissionItAsksForTheFolderAgain() {
        note("a")
        on()
        context.contentResolver.releasePersistableUriPermission(folder, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        assertFalse(run(force = true))
        assertEquals(AutoBackupProblem.NO_FOLDER, AutoBackup.state.value.problem)
        on()
        assertNull(AutoBackup.state.value.problem)
        assertTrue(run(force = true))
    }

    @Test fun aCopyThatIsNotWholeNeitherStaysNorCounts() {
        note("a")
        on(); run(force = true)
        val good = files()
        val at = AutoBackup.state.value.lastAt
        note("b")
        FakeCloud.full = true
        assertFalse(run())
        assertEquals(AutoBackupProblem.FAILED, AutoBackup.state.value.problem)
        assertEquals(good, files())
        FakeCloud.full = false
        damaged = true
        assertFalse(run())
        assertEquals(good, files())
        assertEquals(at, AutoBackup.state.value.lastAt)
        // The next day it works again, and the change is still to be copied.
        damaged = false
        assertTrue(run())
        assertEquals(2, files().size)
        assertNull(AutoBackup.state.value.problem)
    }

    @Test fun offKeepsTheCopiesAndForgetsTheFolder() {
        note("a")
        on(); run(force = true)
        AutoBackup.turnOff()
        assertFalse(AutoBackup.state.value.on)
        assertEquals(1, files().size)
        assertTrue(context.contentResolver.persistedUriPermissions.isEmpty())
        AutoBackup.init(context, source)
        assertFalse(AutoBackup.state.value.on)
    }

    @Test fun onceADayWithWifiWhileItIsOn() {
        assertTrue(daily().isEmpty())
        on(); on()
        val work = daily().single()
        assertEquals(24 * 3_600_000L, work.periodicityInfo!!.repeatIntervalMillis)
        assertEquals(NetworkType.UNMETERED, work.constraints.requiredNetworkType)
        AutoBackup.turnOff()
        assertTrue(daily().isEmpty())
    }

    @Test fun theFolderIsNotInTheCopyOfTheSettings() {
        on()
        assertFalse(settings.exportJson().contains(FakeCloud.AUTHORITY))
    }
}
