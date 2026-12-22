package com.cenotes.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ce.kit.backup.NotABackupException
import com.ce.kit.backup.TooNewException
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Making a backup and bringing it back: nothing here is lost, nothing deleted comes back, and no file can do harm. */
@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val opened = ArrayList<NotesDatabase>()

    /** A phone of its own: its notes, over the pictures and settings of this test. */
    private inner class Phone {
        val dao = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build().also { opened += it }.noteDao()
        val images = ImageStore(context)
        val settings = SettingsRepository(context)
        val backup = Backup(context, dao, images, settings)

        fun save(notes: Boolean = true, images: Boolean = true, settings: Boolean = false): Uri = runBlocking {
            val f = File(context.cacheDir, "b${System.nanoTime()}.zip")
            Uri.fromFile(f).also { backup.export(it, notes, images, settings) }
        }

        fun restore(uri: Uri, settings: Boolean = false) = runBlocking { backup.import(uri, notes = true, settings = settings) }
    }

    @After fun close() = opened.forEach { it.close() }

    private fun zip(vararg entries: Pair<String, ByteArray>): Uri {
        val f = File(context.cacheDir, "z${System.nanoTime()}.zip")
        ZipOutputStream(f.outputStream()).use { z -> entries.forEach { (name, bytes) -> z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
        return Uri.fromFile(f)
    }

    private fun manifest(app: String = "cenotes", container: Int = 1) = "manifest.json" to JSONObject().put("app", app).put("container", container).toString().toByteArray()
    private fun notes(vararg notes: JSONObject, more: JSONObject.() -> Unit = {}) =
        "notes.json" to JSONObject().put("app", "Cenotes").put("format", 9).put("notes", JSONArray(notes.toList())).apply(more).toString().toByteArray()

    @Test fun everythingOfANoteComesBack() = runBlocking {
        val old = Phone()
        val place = old.dao.insertPlace(Place(name = "Súper", latitude = 47.07, longitude = 15.43))
        val label = old.dao.labelIdFor("Casa").also { old.dao.setLabelColor(it, 0xFF112233.toInt()) }
        old.dao.labelIdFor("Sin notas")
        val note = Note(
            title = "Título", content = "- [ ] uno\n![](a.jpg)", pinned = true, archived = true, color = 7, createdAt = 11, updatedAt = 22, modifiedAt = 33,
            reminderAt = 9_999_999_999_999, reminderRepeat = Reminder(9_999_999_999_999, Repeat.MONTHLY).stored, locked = true, position = 44, placeId = place, placeLeave = true,
        )
        val id = old.dao.insert(note)
        old.dao.setLabels(id, listOf(label))
        old.dao.setModified(id, 33)
        old.images.file("a.jpg").writeText("foto")
        val uri = old.save()
        old.images.file("a.jpg").delete()

        val new = Phone()
        assertEquals(Backup.Contents(notes = true, settings = false), new.backup.inspect(uri))
        val r = new.restore(uri)
        assertEquals(listOf(1, 0, 0, 1), listOf(r.added, r.skipped, r.updated, r.images))
        val back = new.dao.all().single()
        assertEquals(note.copy(id = back.id, placeId = back.placeId), back)
        assertEquals(Triple("Súper", 47.07, 15.43), new.dao.places().single().let { Triple(it.name, it.latitude, it.longitude) })
        assertEquals(new.dao.places().single().id, back.placeId)
        assertEquals(listOf("Casa" to 0xFF112233.toInt(), "Sin notas" to 0), new.dao.labels().map { it.name to it.color })
        assertEquals(1, new.dao.labelIdsOf(back.id).size)
        assertEquals("foto", new.images.file("a.jpg").readText())
    }

    @Test fun theMostRecentCopyOfANoteWins() = runBlocking {
        val phone = Phone()
        val id = phone.dao.insert(Note(title = "t", content = "viejo", modifiedAt = 100))
        val uri = phone.save()
        phone.dao.update(phone.dao.get(id)!!.copy(content = "nuevo"))
        assertEquals(1, phone.restore(uri).skipped)
        assertEquals("nuevo", phone.dao.get(id)!!.content)
        // The other way round: the copy in the file is newer.
        val newer = phone.save()
        phone.dao.update(phone.dao.get(id)!!.copy(content = "otra vez viejo"))
        phone.dao.setModified(id, 100)
        assertEquals(1, phone.restore(newer).updated)
        assertEquals("nuevo", phone.dao.get(id)!!.content)
        assertEquals("the same note, not another", 1, phone.dao.all().size)
    }

    @Test fun whatWasDeletedForGoodStaysDeleted() = runBlocking {
        val phone = Phone()
        val id = phone.dao.insert(Note(title = "borrada", content = "x", modifiedAt = 100))
        phone.dao.insert(Note(title = "queda", content = "x", modifiedAt = 100))
        val before = phone.save()
        phone.dao.deleteNotes(listOf(id))
        val r = phone.restore(before)
        assertEquals(1 to 1, r.kept to r.skipped)
        assertEquals(listOf("queda"), phone.dao.all().map { it.title })
        // The backup made afterwards tells another phone too, which deletes nothing of its own.
        val other = Phone()
        assertEquals(2, other.restore(before).added)
        other.restore(phone.save())
        assertEquals(2, other.dao.all().size)
        assertEquals(1, other.dao.deletedNotes().size)
    }

    @Test fun theTrashStaysOutAndWithoutPicturesTheTextIsClean() = runBlocking {
        val phone = Phone()
        phone.dao.insert(Note(title = "papelera", content = "x", trashedAt = 5))
        phone.dao.insert(Note(title = "foto", content = "antes\n![](a.jpg)\ndespués"))
        phone.images.file("a.jpg").writeText("foto")
        val new = Phone()
        assertEquals(1, new.restore(phone.save(images = false)).added)
        assertEquals("antes\ndespués", new.dao.all().single().content)
    }

    @Test fun labelsAreTheSameWhateverTheirCapitals() = runBlocking {
        val phone = Phone()
        val casa = phone.dao.labelIdFor("casa")
        val note = JSONObject().put("uuid", "u").put("title", "t").put("labels", JSONArray(listOf("CASA", "Trabajo")))
        phone.restore(zip(manifest(), notes(note) { put("labels", JSONArray(listOf("CASA", "Trabajo"))).put("labelColors", JSONObject().put("CASA", 5).put("Trabajo", 6)) }))
        assertEquals(listOf("casa" to 5, "Trabajo" to 6), phone.dao.labels().map { it.name to it.color })
        assertTrue(casa in phone.dao.labelIdsOf(phone.dao.all().single().id))
        // A colour chosen here is not changed.
        phone.dao.setLabelColor(casa, 9)
        phone.restore(zip(manifest(), notes { put("labelColors", JSONObject().put("casa", 5)) }))
        assertEquals(9, phone.dao.labelByName("casa")!!.color)
    }

    @Test fun oldAndPoorNotesAreStillRead() = runBlocking {
        val phone = Phone()
        val r = phone.restore(zip(manifest(), notes(JSONObject().put("title", "solo título"), JSONObject().put("title", " ").put("content", "\n"), JSONObject().put("content", "x").put("updatedAt", 50))))
        assertEquals(2 to 1, r.added to r.skipped)
        val x = phone.dao.all().single { it.content == "x" }
        assertEquals(listOf(50L, 50L, 50L, 50L), listOf(x.updatedAt, x.createdAt, x.modifiedAt, x.position))
        assertNull(x.reminderAt)
    }

    @Test fun aFileThatIsNoBackupChangesNothing() {
        val phone = Phone()
        fun inspect(uri: Uri) = runBlocking { phone.backup.inspect(uri) }
        assertThrows(NotABackupException::class.java) { inspect(zip(manifest("cemail"), notes())) }
        assertThrows(NotABackupException::class.java) { inspect(zip(notes())) }
        assertThrows(NotABackupException::class.java) { inspect(zip(manifest())) }
        assertThrows(TooNewException::class.java) { inspect(zip(manifest(container = 2), notes())) }
        val text = File(context.cacheDir, "carta.txt").apply { writeText("hola") }
        assertThrows(NotABackupException::class.java) { inspect(Uri.fromFile(text)) }
        assertThrows(NotABackupException::class.java) { phone.restore(zip(manifest(), "notes.json" to """{"app":"otra","notes":[]}""".toByteArray())) }
        assertEquals(0, runBlocking { phone.dao.all().size })
    }

    @Test fun aFileCutShortStillGivesItsNotes() = runBlocking {
        val phone = Phone()
        phone.dao.insert(Note(title = "t", content = "![](a.jpg)"))
        phone.images.file("a.jpg").writeBytes(kotlin.random.Random(1).nextBytes(200_000))
        val whole = File(phone.save().path!!)
        phone.images.file("a.jpg").delete()
        val cut = File(context.cacheDir, "cortada.zip").apply { writeBytes(whole.readBytes().copyOf((whole.length() / 2).toInt())) }
        val new = Phone()
        val r = new.restore(Uri.fromFile(cut))
        assertEquals(1 to true, r.added to r.damaged)
        assertFalse("no half picture", new.images.file("a.jpg").exists())
    }

    @Test fun nothingIsWrittenOutsideThePictures() {
        val phone = Phone()
        phone.restore(zip(manifest(), notes(), "images/../../fuera.txt" to byteArrayOf(1), "images/sub/x.jpg" to byteArrayOf(1), "images/bien.jpg" to byteArrayOf(1)))
        assertEquals(listOf("bien.jpg"), phone.images.dir.list().orEmpty().toList())
        assertFalse(File(context.filesDir.parentFile, "fuera.txt").exists())
        assertFalse(File(context.filesDir, "fuera.txt").exists())
    }

    @Test fun aPictureThatIsHereIsNotReplaced() {
        val phone = Phone()
        phone.images.file("a.jpg").writeText("la mía")
        assertEquals(0, phone.restore(zip(manifest(), notes(), "images/a.jpg" to "otra".toByteArray())).images)
        assertEquals("la mía", phone.images.file("a.jpg").readText())
    }

    @Test fun settingsComeBackOnlyWhenAsked() {
        val phone = Phone()
        phone.settings.setSort(NoteSort.TITLE)
        phone.settings.setListOnRight(true)
        phone.settings.addCustomColor(5)
        val uri = phone.save(notes = false, settings = true)
        ZipFile(uri.path!!).use { assertNull("no notes were asked for", it.getEntry("notes.json")) }
        phone.settings.setSort(NoteSort.CREATED)
        phone.settings.removeCustomColor(5)
        assertFalse(phone.restore(uri).settingsRestored)
        assertEquals(NoteSort.CREATED, phone.settings.state.value.sort)
        assertTrue(phone.restore(uri, settings = true).settingsRestored)
        assertEquals(Triple(NoteSort.TITLE, true, listOf(5)), phone.settings.state.value.let { Triple(it.sort, it.listOnRight, it.customColors) })
        assertEquals("the same after a restart", phone.settings.state.value, SettingsRepository(context).state.value)
    }
}
