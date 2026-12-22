package com.cenotes.app.ui

import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.cenotes.app.CenotesApp
import com.cenotes.app.data.Draft
import com.cenotes.app.data.Note
import com.cenotes.app.data.NoteSort
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** What the list shows in each section, that every action can be undone, and the last save when a note is closed. */
@RunWith(RobolectricTestRunner::class)
@Config(application = CenotesApp::class)
class NotesViewModelTest {
    private val app = ApplicationProvider.getApplicationContext<CenotesApp>()
    private val dao = app.database.noteDao()
    private val scope = CoroutineScope(Dispatchers.Main + Job())
    private val vm by lazy { NotesViewModel(app).also { vm -> scope.launch { vm.notes.collect {} }; scope.launch { vm.labelCounts.collect {} } } }

    @After fun close() {
        scope.cancel()
        app.database.close()
    }

    private fun note(title: String, change: Note.() -> Note = { this }): Long = runBlocking { dao.insert(Note(title = title, content = "").change()) }
    private fun get(id: Long): Note? = runBlocking { dao.get(id) }

    /** The writes and the list go on in other threads: waits until [value] is [expected]. */
    private fun <T> eventually(expected: T, value: () -> T) {
        val end = System.currentTimeMillis() + 5_000
        while (true) {
            shadowOf(Looper.getMainLooper()).idle()
            val now = value()
            if (now == expected) return
            if (System.currentTimeMillis() > end) fail("expected $expected but was $now")
            Thread.sleep(10)
        }
    }

    private fun shows(vararg titles: String) = eventually(titles.toList()) { vm.notes.value?.map { it.note.title } }
    private fun select(vararg ids: Long) = ids.forEach(vm::toggleSelected)
    private fun undo() = vm.performUndo(vm.undo.value!!)

    @Test fun eachSectionShowsItsOwn() {
        val label = runBlocking { dao.labelIdFor("Casa") }
        note("normal") { copy(updatedAt = 1) }
        val archived = note("archivada") { copy(archived = true, reminderAt = 9_000_000_000_000) }
        val locked = note("protegida") { copy(locked = true, reminderAt = 8_000_000_000_000) }
        val lockedArchived = note("protegida y archivada") { copy(locked = true, archived = true, updatedAt = 5) }
        note("papelera") { copy(trashedAt = System.currentTimeMillis(), locked = true) }
        runBlocking { listOf(archived, locked, lockedArchived).forEach { dao.setLabels(it, listOf(label)) } }
        shows("normal")
        vm.showSection(Section.Archive); shows("archivada")
        vm.showSection(Section.Reminders); shows("archivada")
        vm.showSection(Section.ByLabel(label)); shows("archivada")
        eventually(mapOf(label to 1)) { vm.labelCounts.value }
        vm.showSection(Section.Locked); shows("protegida", "protegida y archivada")
        vm.showSection(Section.Trash); shows("papelera")
    }

    @Test fun aSearchNeverGivesAwayAProtectedNote() {
        note("médico") { copy(locked = true, content = "análisis") }
        note("otra") { copy(content = "Análisis de sangre") }
        note("borrada") { copy(locked = true, content = "análisis", trashedAt = System.currentTimeMillis()) }
        vm.setQuery(" ANÁLISIS "); shows("otra")
        vm.showSection(Section.Trash); shows()
        vm.showSection(Section.Locked); shows("médico")
    }

    @Test fun theOrderIsTheChosenOne() {
        note("b") { copy(updatedAt = 3, createdAt = 1, position = 2) }
        note("A") { copy(updatedAt = 2, createdAt = 2, position = 1) }
        note("") { copy(content = "- [ ] c", updatedAt = 1, createdAt = 3, position = 3) }
        note("z") { copy(updatedAt = 0, createdAt = 0, position = 0, pinned = true) }
        shows("z", "b", "A", "")
        app.settings.setSort(NoteSort.CREATED); shows("z", "", "A", "b")
        app.settings.setSort(NoteSort.TITLE); shows("z", "A", "b", "")
        app.settings.setSort(NoteSort.MANUAL); shows("z", "", "b", "A")
        vm.setPinnedOnly(true); shows("z")
    }

    @Test fun draggingOnlySwapsThePlacesOfTheNotesShown() {
        app.settings.setSort(NoteSort.MANUAL)
        val ids = listOf("a", "b", "c").mapIndexed { i, t -> note(t) { copy(position = 30L - i * 10) } }
        val other = note("archivada") { copy(archived = true, position = 25) }
        shows("a", "b", "c")
        eventually(true) { vm.canReorder.value }
        vm.applyOrder(listOf(ids[2], ids[0], ids[1]), vm.notes.value!!.map { it.note })
        shows("c", "a", "b")
        assertEquals(listOf(20L, 10L, 30L, 25L), (ids + other).map { get(it)!!.position })
        vm.setQuery("a")
        eventually(false) { vm.canReorder.value }
    }

    @Test fun notesWithTheSamePlaceCanBeOrderedToo() {
        app.settings.setSort(NoteSort.MANUAL)
        val ids = listOf("a", "b", "c").mapIndexed { i, t -> note(t) { copy(position = 5, updatedAt = 9L - i) } }
        shows("a", "b", "c")
        vm.applyOrder(ids.reversed(), vm.notes.value!!.map { it.note })
        shows("c", "b", "a")
    }

    @Test fun deletingArchivingAndProtectingCanBeUndone() {
        val a = note("a") { copy(updatedAt = 2) }
        val b = note("b") { copy(updatedAt = 1) }
        shows("a", "b")
        select(a, b); vm.deleteSelected(); shows()
        assertTrue(vm.selected.value.isEmpty())
        undo(); shows("a", "b")
        select(a); vm.archiveSelected(true); shows("b")
        eventually(true) { vm.undo.value != null }
        undo(); shows("a", "b")
        select(b); vm.setLockedOnSelected(true); shows("a")
        undo(); shows("a", "b")
        assertNull(vm.undo.value)
    }

    @Test fun undoLeavesEachNoteAsItWas() {
        val label = runBlocking { dao.labelIdFor("Casa") }
        val archived = note("ya archivada") { copy(archived = true, updatedAt = 2) }
        val normal = note("normal") { copy(updatedAt = 1) }
        runBlocking { listOf(archived, normal).forEach { dao.setLabels(it, listOf(label)) } }
        vm.showSection(Section.ByLabel(label)) // shows both
        shows("ya archivada", "normal")
        select(archived, normal)
        vm.archiveSelected(true)
        eventually(true) { get(normal)!!.archived && vm.undo.value != null }
        undo()
        eventually(false) { get(normal)!!.archived }
        assertTrue("it was archived before", get(archived)!!.archived)
    }

    @Test fun pinningTakesAllTheSameWay() {
        val (a, b) = note("a") { copy(pinned = true) } to note("b")
        select(a, b); vm.pinSelected()
        eventually(true) { get(a)!!.pinned && get(b)!!.pinned }
        select(a, b); vm.pinSelected()
        eventually(false) { get(a)!!.pinned || get(b)!!.pinned }
    }

    @Test fun theTrashIsEmptiedAfterAWeek() {
        val day = 24L * 60 * 60 * 1000
        val old = note("vieja") { copy(trashedAt = System.currentTimeMillis() - 8 * day) }
        val recent = note("reciente") { copy(trashedAt = System.currentTimeMillis() - 6 * day) }
        vm.showSection(Section.Trash); shows("reciente")
        assertNull(get(old))
        select(recent); vm.restoreSelected(); shows()
        assertNull(get(recent)!!.trashedAt)
        undo(); shows("reciente")
        vm.emptyTrash(); eventually(null) { get(recent) }
    }

    // ---- The editor ----

    @Test fun closingANoteSavesIt() {
        val s = runBlocking { vm.openSession("k", 0, "u") }
        vm.closeSession("k", Draft("título", "texto"))
        shows("título")
        assertEquals("u", s.uuid)
        // Closed and opened again at once: what was written is there.
        val id = vm.notes.value!!.single().note.id
        runBlocking { vm.openSession("k2", id, "") }
        vm.closeSession("k2", Draft("título", "texto nuevo"))
        assertEquals("texto nuevo", runBlocking { vm.openSession("k3", id, "") }.base!!.content)
        assertTrue(vm.isOpen("k3", id))
        assertFalse(vm.isOpen("k2", id))
    }

    @Test fun deletingFromTheEditorKeepsTheLastWords() {
        val id = note("t") { copy(content = "uno") }
        runBlocking { vm.openSession("k", id, "") }
        vm.closeAndTrash("k", Draft("t", "uno dos"))
        eventually(true) { get(id)!!.trashedAt != null && vm.undo.value != null }
        assertEquals("uno dos", get(id)!!.content)
        undo(); eventually(null) { get(id)!!.trashedAt }
    }

    @Test fun anEmptiedNoteGoesToTheTrashAndComesBack() {
        val id = note("t") { copy(content = "importante") }
        runBlocking { vm.openSession("k", id, "") }
        vm.closeSession("k", Draft("", ""))
        eventually(true) { get(id)!!.trashedAt != null && vm.undo.value != null }
        undo(); shows("t")
        assertEquals("importante", get(id)!!.content)
    }

    @Test fun aNewNoteBelongsWhereItWasMade() {
        val label = runBlocking { dao.labelIdFor("Casa") }
        vm.showSection(Section.ByLabel(label))
        eventually(label) { vm.labelForNewNote() }
        vm.showSection(Section.Locked)
        assertNull(vm.labelForNewNote())
        runBlocking { vm.openSession("k", 0, "u") }
        vm.closeSession("k", Draft("secreta", "x"))
        shows("secreta")
        assertTrue(vm.notes.value!!.single().note.locked)
    }

    // ---- Labels, places, protected ----

    @Test fun labelsAndPlacesAreNotRepeated() = runBlocking {
        assertNull(vm.createLabel("  "))
        assertEquals(vm.createLabel("Casa"), vm.createLabel(" casa "))
        val home = vm.savePlace(" Casa ", 1.0, 2.0)
        assertEquals("the same place, moved", home, vm.savePlace("casa", 3.0, 4.0))
        assertEquals(listOf(3.0 to 4.0), dao.places().map { it.latitude to it.longitude })
        assertNotNull(vm.savePlace("", 1.5, 2.5))
        assertEquals(2, dao.places().size)
    }

    @Test fun theLabelBeingLookedAtIsDeleted() {
        val label = runBlocking { dao.labelIdFor("Casa") }
        note("a")
        vm.showSection(Section.ByLabel(label)); shows()
        vm.deleteLabel(label); shows("a")
        eventually(Section.All as Section) { vm.section.value }
    }

    @Test fun protectedNotesCloseWhenTheAppIsLeft() {
        vm.unlock()
        vm.goingAway() // to pick a picture
        vm.leftScreen()
        assertTrue(vm.unlocked.value)
        vm.backOnScreen()
        vm.leftScreen()
        assertFalse(vm.unlocked.value)
    }
}
