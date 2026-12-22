package com.cenotes.app.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** The database, the pictures and the times reminders repeat at. */
@RunWith(RobolectricTestRunner::class)
class NoteDaoTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val database = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build()
    private val dao = database.noteDao()

    @After fun close() = database.close()

    private suspend fun note(title: String, change: Note.() -> Note = { this }) = dao.insert(Note(title = title, content = "", modifiedAt = 1).change())

    @Test fun deletingForGoodTakesOnlyWhatIsOfThoseNotes() = runBlocking {
        val label = dao.labelIdFor("Casa")
        val (gone, stays) = note("a") to note("b")
        for (id in listOf(gone, stays)) {
            dao.setLabels(id, listOf(label))
            dao.addVersion(NoteVersion(noteId = id, title = "", content = "antes", savedAt = 1))
        }
        val uuid = dao.get(gone)!!.uuid
        dao.deleteNotes(listOf(gone))
        assertNull(dao.get(gone))
        assertEquals(0, dao.versionsOf(gone).size)
        assertEquals(1, dao.versionsOf(stays).size)
        assertEquals(listOf(NoteLabel(stays, label)), dao.links())
        assertEquals(listOf(uuid), dao.deletedNotes().map { it.uuid })
        assertEquals("the label stays", 1, dao.labels().size)
    }

    @Test fun onlyTheLatestVersionsAreKept() = runBlocking {
        val id = note("t")
        for (i in 1..MaxVersions + 5) dao.addVersion(NoteVersion(noteId = id, title = "", content = "$i", savedAt = i.toLong()))
        assertEquals((MaxVersions + 5 downTo 6).map { "$it" }, dao.versionsOf(id).map { it.content })
    }

    @Test fun aLabelIsOneWhateverItsCapitals() = runBlocking {
        assertEquals(dao.labelIdFor("Casa"), dao.labelIdFor("CASA"))
        val id = note("t")
        dao.setLabels(id, listOf(dao.labelIdFor("Casa"), dao.labelIdFor("casa")))
        assertEquals(1, dao.labelIdsOf(id).size)
        dao.deleteLabel(dao.labelIdFor("casa"))
        assertEquals("the note is still there", "t", dao.get(id)!!.title)
        assertEquals(0, dao.links().size)
    }

    @Test fun forgettingAPlaceOnlyStopsItsReminders() = runBlocking {
        val (home, shop) = listOf("Casa", "Súper").map { dao.insertPlace(Place(name = it, latitude = 1.0, longitude = 2.0)) }
        val a = note("a") { copy(placeId = home) }
        val b = note("b") { copy(placeId = shop, trashedAt = 5) }
        assertEquals("nothing reminds from the Trash", listOf(a), dao.placeReminders().map { it.id })
        dao.deletePlace(home)
        assertNull(dao.get(a)!!.placeId)
        assertEquals(shop, dao.get(b)!!.placeId)
        assertEquals(listOf("Súper"), dao.places().map { it.name })
    }

    @Test fun everyChangeIsStamped() = runBlocking {
        val label = dao.labelIdFor("x")
        val changes = listOf<suspend (Long) -> Unit>(
            { dao.setTrashed(listOf(it), 5) }, { dao.setLocked(listOf(it), true) }, { dao.setColor(listOf(it), 3) }, { dao.setArchived(listOf(it), true) },
            { dao.setPinned(listOf(it), true) }, { dao.setLabels(it, listOf(label)) }, { dao.addLabel(listOf(it), label) }, { dao.removeLabel(listOf(it), label) },
            { dao.setPosition(it, 9) }, { dao.setPlace(it, null, true) }, { dao.update(dao.get(it)!!.copy(title = "y")) },
        )
        changes.forEachIndexed { i, change ->
            val id = note("t")
            change(id)
            val at = dao.get(id)!!.modifiedAt
            assertTrue("change $i: $at", at in System.currentTimeMillis() - 5_000..System.currentTimeMillis() + 5_000)
            assertNotEquals("the text was not edited", at, 1L)
        }
    }

    // ---- Pictures ----

    @Test fun aPictureOnlyLeadsToItsFolder() {
        val images = ImageStore(context)
        assertEquals(File(images.dir, "img_1.jpg"), images.file("img_1.jpg"))
        for (bad in listOf("../notes.db", "..", ".", "a/b.jpg", "a\\b.jpg", "")) assertFalse("«$bad»", images.file(bad).exists())
        for (bad in listOf("../notes.db", "..", ".", "a/b.jpg")) assertEquals(images.dir, images.file(bad).parentFile)
    }

    @Test fun onlyOldPicturesNoNoteUsesAreDeleted() = runBlocking {
        val images = ImageStore(context)
        val old = System.currentTimeMillis() - 2 * 24 * 60 * 60 * 1000L
        for (name in listOf("usada.jpg", "suelta.jpg", "reciente.jpg")) images.file(name).writeText("x")
        images.file("usada.jpg").setLastModified(old)
        images.file("suelta.jpg").setLastModified(old)
        images.cleanUp(setOf("usada.jpg"))
        assertEquals(setOf("usada.jpg", "reciente.jpg"), images.dir.list()!!.toSet())
        assertNull("what is no picture is not taken in", images.import(Uri.fromFile(File(context.cacheDir, "no-existe"))))
    }

    // ---- Repeating ----

    private fun at(y: Int, m: Int, d: Int, h: Int = 9) = Calendar.getInstance().apply { clear(); set(y, m - 1, d, h, 0) }.timeInMillis

    @Test fun aReminderKeepsItsHourWhenTheClocksChange() {
        val before = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Europe/Vienna"))
            // The clocks go forward on 28 March 2027 and back on 31 October.
            assertEquals(at(2027, 3, 28), Repeat.DAILY.next(at(2027, 3, 27), now = at(2027, 3, 27)))
            assertEquals(at(2027, 4, 1), Repeat.WEEKLY.next(at(2027, 3, 25), now = at(2027, 3, 25)))
            assertEquals(at(2027, 11, 1), Repeat.DAILY.next(at(2027, 10, 31), now = at(2027, 10, 31)))
        } finally {
            TimeZone.setDefault(before)
        }
    }

    @Test fun aReminderMissedForLongGoesOnFromNow() {
        assertEquals(at(2027, 5, 11), Repeat.DAILY.next(at(2027, 1, 1), now = at(2027, 5, 10, 12)))
        assertEquals("the same day of the week", at(2027, 5, 14), Repeat.WEEKLY.next(at(2027, 1, 1), now = at(2027, 5, 10)))
        assertEquals(at(2028, 2, 29), Repeat.MONTHLY.next(at(2027, 12, 31), now = at(2028, 1, 31, 10), day = 31))
        assertNull(Repeat.NONE.next(at(2027, 1, 1)))
        assertEquals("a value of a later version", Repeat.NONE, Repeat.of(200))
    }
}
