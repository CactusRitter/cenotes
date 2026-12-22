package com.cenotes.app.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.cenotes.app.data.NoteKeeper.Outcome
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Nothing written is lost, and saving a note only changes what was changed in it. */
@RunWith(RobolectricTestRunner::class)
class NoteKeeperTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), NotesDatabase::class.java)
        .allowMainThreadQueries().build()
    private val dao = database.noteDao()
    private val keeper = NoteKeeper(dao)

    @After fun close() = database.close()

    private suspend fun open(id: Long): EditSession {
        val note = dao.get(id)!!
        return EditSession(note.uuid, base = note, baseLabels = dao.labelIdsOf(id)).also { it.shown = note.content }
    }

    private fun Note.draft(labels: List<Long> = emptyList()) = Draft(title, content, pinned, labels, archived, color, Reminder.of(this))

    @Test fun aNewNoteSavedManyTimesIsStoredOnce() = runBlocking {
        val s = EditSession("u1")
        assertEquals(Outcome.NOTHING, keeper.save(s, Draft("", ""), closing = false))
        keeper.save(s, Draft("", "Ho"), closing = false)
        keeper.save(s, Draft("", "Hola"), closing = false)
        // Android closed the app meanwhile: another session, the same new note.
        keeper.save(EditSession("u1"), Draft("", "Hola otra vez"), closing = true)
        assertEquals(listOf("Hola otra vez"), dao.all().map { it.content })
        assertEquals("u1", dao.all().single().uuid)
        // What it said while it was being written for the first time is no earlier version of it (only the last life's).
        assertEquals(listOf("Hola"), dao.versionsOf(dao.all().single().id).map { it.content })
    }

    @Test fun aLongSessionLeavesOneEarlierVersion() = runBlocking {
        val id = dao.insert(Note(title = "t", content = "uno"))
        val s = open(id)
        for (text in listOf("uno dos", "uno dos tres", "cuatro")) keeper.save(s, s.base!!.draft().copy(content = text), closing = false)
        assertEquals("cuatro", dao.get(id)!!.content)
        assertEquals(listOf("uno"), dao.versionsOf(id).map { it.content })
    }

    @Test fun openingAndClosingChangesNothing() = runBlocking {
        val id = dao.insert(Note(title = "t", content = "+  raro", updatedAt = 5, modifiedAt = 5))
        val s = open(id).also { it.shown = "+ raro" } // as the editor writes it back
        keeper.save(s, s.base!!.draft().copy(content = "+ raro"), closing = true)
        assertEquals("+  raro", dao.get(id)!!.content)
        assertEquals(5L, dao.get(id)!!.updatedAt)
        assertEquals(5L, dao.get(id)!!.modifiedAt)
        assertEquals(0, dao.versionsOf(id).size)
    }

    @Test fun whatHappenedOutsideWhileItWasOpenStays() = runBlocking {
        val id = dao.insert(Note(title = "t", content = "uno", reminderAt = 1_000))
        val s = open(id)
        val draft = s.base!!.draft()
        dao.setReminder(id, null, 0) // it went off
        dao.setTrashed(listOf(id), 7) // and the note was thrown away from the list
        keeper.save(s, draft.copy(content = "dos"), closing = true)
        val now = dao.get(id)!!
        assertEquals("dos", now.content)
        assertNull(now.reminderAt)
        assertEquals(7L, now.trashedAt)
    }

    @Test fun anEmptiedNoteGoesToTheTrashWithItsText() = runBlocking {
        val id = dao.insert(Note(title = "", content = "importante"))
        val s = open(id)
        assertEquals(Outcome.KEPT, keeper.save(s, s.base!!.draft().copy(content = ""), closing = false))
        assertEquals("importante", dao.get(id)!!.content)
        assertEquals(Outcome.EMPTIED, keeper.save(s, s.base!!.draft().copy(content = ""), closing = true))
        assertEquals("importante", dao.get(id)!!.content)
        assertNotNull(dao.get(id)!!.trashedAt)
        assertEquals(0, dao.deletedNotes().size)
    }

    @Test fun aFewLettersOfANewNoteAreNotKeptOnceDeleted() = runBlocking {
        val s = EditSession("u2")
        keeper.save(s, Draft("", "ab"), closing = false)
        assertEquals(Outcome.NOTHING, keeper.save(s, Draft("", ""), closing = true))
        assertEquals(0, dao.all().size + dao.trashIds().size)
    }

    @Test fun anOlderSaveNeverUndoesANewerOne() = runBlocking {
        val id = dao.insert(Note(title = "t", content = "uno"))
        val s = open(id)
        val early = s.nextTurn()
        val late = s.nextTurn()
        keeper.save(s, s.base!!.draft().copy(content = "nuevo"), closing = true, turn = late)
        keeper.save(s, s.base!!.draft().copy(content = "viejo"), closing = false, turn = early)
        assertEquals("nuevo", dao.get(id)!!.content)
    }

    @Test fun onlyTheLabelsChangedHereChange() = runBlocking {
        val (a, b, c) = listOf("a", "b", "c").map { dao.labelIdFor(it) }
        val id = dao.insert(Note(title = "t", content = "x"))
        dao.setLabels(id, listOf(a))
        val s = open(id)
        dao.setLabels(id, listOf(a, c)) // from the list meanwhile
        keeper.save(s, s.base!!.draft(listOf(b)), closing = true)
        assertEquals(setOf(b, c), dao.labelIdsOf(id).toSet())
    }

    @Test fun picturesOfTheHistoryAreStillInUse() = runBlocking {
        val id = dao.insert(Note(title = "t", content = "![](foto.jpg)"))
        val s = open(id)
        keeper.save(s, s.base!!.draft().copy(content = "sin foto"), closing = true)
        assertEquals(true, dao.allContents().any { "foto.jpg" in it })
    }

    @Test fun theThirtyFirstComesBackAfterFebruary() {
        fun at(y: Int, m: Int, d: Int) = java.util.Calendar.getInstance().apply { clear(); set(y, m - 1, d, 9, 0) }.timeInMillis
        val stored = Reminder(at(2027, 1, 31), Repeat.MONTHLY).stored
        assertEquals(Repeat.MONTHLY, Repeat.of(stored))
        val february = Repeat.MONTHLY.next(at(2027, 1, 31), now = at(2027, 1, 31), day = Repeat.dayOf(stored))!!
        assertEquals(at(2027, 2, 28), february)
        assertEquals(at(2027, 3, 31), Repeat.MONTHLY.next(february, now = february, day = Repeat.dayOf(stored)))
        assertEquals(Repeat.WEEKLY.ordinal, Reminder(at(2027, 1, 31), Repeat.WEEKLY).stored)
    }

    @Test fun remindersWithoutPermissionOnlyWakeForLaterOnes() = runBlocking {
        dao.insert(Note(title = "pasado", content = "", reminderAt = 100))
        dao.insert(Note(title = "futuro", content = "", reminderAt = 900))
        assertEquals(100L, dao.nextReminder(0))
        assertEquals(900L, dao.nextReminder(500))
    }
}
