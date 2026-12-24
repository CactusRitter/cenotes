package com.cenotes.app.ui

import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import kotlinx.coroutines.Dispatchers
import com.cenotes.app.data.NoteKeeper
import com.cenotes.app.data.EditSession
import com.cenotes.app.data.Draft
import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.cenotes.app.CenotesApp
import com.cenotes.app.ExternalViews
import com.cenotes.app.R
import com.cenotes.app.data.ImageStore
import com.cenotes.app.data.Label
import com.cenotes.app.data.Note
import com.cenotes.app.data.NoteDao
import com.cenotes.app.data.NoteSort
import com.cenotes.app.data.NoteVersion
import com.cenotes.app.data.TrashDays
import com.cenotes.app.ui.markdown.imageNames
import com.cenotes.app.ui.markdown.markdownToPlainText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the main list shows: everything active, one label, the archive or the Trash. */
sealed interface Section {
    data object All : Section
    data object Archive : Section
    data object Trash : Section
    data object Reminders : Section
    /** Protected notes: hidden everywhere else, shown only once unlocked with the phone's fingerprint, face or PIN. */
    data object Locked : Section
    data class ByLabel(val labelId: Long) : Section
}

/** A note as shown in the list: with its labels. */
data class NoteItem(val note: Note, val labels: List<Label>)

/** A finished action the list offers to undo from a snackbar. */
data class UndoEvent(val id: Long, val message: String, val undo: suspend () -> Unit)

private data class Filter(
    val query: String = "",
    val pinnedOnly: Boolean = false,
    val section: Section = Section.All,
)

/** How long the typing has to stop before the note is saved by itself. */
private const val AutosaveMillis = 1_500L

/** How long a picker opened from a protected note may take before the note closes anyway. */
private const val AwayMillis = 5 * 60 * 1000L

class NotesViewModel(private val app: CenotesApp) : ViewModel() {
    private val dao: NoteDao = app.database.noteDao()
    val images: ImageStore = app.images

    init {
        // Once per app start: drop image files that no note uses any more, and make sure the
        // widgets and launcher shortcuts show the current notes.
        viewModelScope.launch {
            // Notes that have been in the Trash for longer than a week go for good (like Google Keep).
            val expired = dao.trashedBefore(System.currentTimeMillis() - TrashDays * 24L * 60 * 60 * 1000)
            if (expired.isNotEmpty()) dao.deleteNotes(expired)
            val referenced = dao.allContents().flatMap { imageNames(it) }.toSet()
            images.cleanUp(referenced)
            ExternalViews.refresh(app)
        }
    }

    /**
     * Writes run in the app-wide scope (not the screen's), so a save started while leaving a
     * note always completes; afterwards widgets and shortcuts are refreshed.
     */
    private fun write(block: suspend () -> Unit) {
        app.appScope.launch {
            block()
            ExternalViews.refresh(app)
            // A reminder may have been set, changed, removed, trashed or restored: the alarm follows.
            com.cenotes.app.notify.Reminders.schedule(app)
            com.cenotes.app.notify.Places.sync(app)
        }
    }

    /** Imports picked/captured pictures into the app; returns their file names (failures skipped). */
    suspend fun importImages(uris: List<Uri>): List<String> = uris.mapNotNull { images.import(it) }

    // ---- What is shown ----

    private val filter = MutableStateFlow(Filter())

    val labels: StateFlow<List<Label>> =
        dao.observeLabels().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val links = dao.observeLinks()

    /** The notes out of the Trash and those in it, and the order chosen in Settings. */
    private val sources = combine(dao.observeAll(), dao.observeTrash(), app.settings.state.map { it.sort }) { all, trash, sort ->
        Triple(all, trash, sort)
    }

    /** Notes for the current section, search and "Fijadas" tab, each with its labels. */
    val notes: StateFlow<List<NoteItem>?> = combine(sources, links, labels, filter) { (all, trash, sort), links, labels, f ->
        val labelById = labels.associateBy { it.id }
        val labelsOf = links.groupBy({ it.noteId }, { labelById[it.labelId] }).mapValues { (_, l) ->
            l.filterNotNull().sortedBy { it.name.lowercase() }
        }
        val term = f.query.trim()
        // The Trash keeps its own order (last deleted first); elsewhere pinned notes go first, then the chosen order.
        val ordered = if (f.section == Section.Trash) trash else if (f.section == Section.Reminders) {
            all.sortedBy { it.reminderAt ?: Long.MAX_VALUE } // the next one first (places after the times)
        } else all.sortedWith(
            compareByDescending<Note> { it.pinned }.then(
                when (sort) {
                    NoteSort.EDITED -> compareByDescending { it.updatedAt }
                    NoteSort.CREATED -> compareByDescending { it.createdAt }
                    NoteSort.TITLE -> compareBy(String.CASE_INSENSITIVE_ORDER) { n: Note ->
                        n.title.ifBlank { markdownToPlainText(n.content).trim().lineSequence().firstOrNull().orEmpty() }
                    }
                    NoteSort.MANUAL -> compareByDescending<Note> { it.position }.thenByDescending { it.updatedAt }
                },
            ),
        )
        ordered.asSequence()
            .filter { n ->
                when (val s = f.section) {
                    Section.All -> !n.archived && !n.locked
                    Section.Archive -> n.archived && !n.locked
                    Section.Trash -> true
                    Section.Reminders -> (n.reminderAt != null || n.placeId != null) && !n.locked
                    Section.Locked -> n.locked
                    is Section.ByLabel -> !n.locked && labelsOf[n.id].orEmpty().any { it.id == s.labelId }
                }
            }
            .filter { !f.pinnedOnly || it.pinned }
            // A protected note in the Trash is not found by its words: that alone would tell what it says.
            .filter { term.isEmpty() || (!it.locked || f.section == Section.Locked) && (it.title.contains(term, true) || it.content.contains(term, true)) }
            .map { NoteItem(it, labelsOf[it.id].orEmpty()) }
            .toList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** Number of notes per label, for the side menu: archived ones count too (a label shows them, as in Keep); protected ones do not. */
    val labelCounts: StateFlow<Map<Long, Int>> = combine(dao.observeAll(), links) { all, links ->
        val active = all.filterNot { it.locked }.map { it.id }.toHashSet()
        links.filter { it.noteId in active }.groupingBy { it.labelId }.eachCount()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val query: StateFlow<String> = filter.map { it.query }.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val pinnedOnly: StateFlow<Boolean> = filter.map { it.pinnedOnly }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val section: StateFlow<Section> = filter.map { it.section }.stateIn(viewModelScope, SharingStarted.Eagerly, Section.All)

    fun setQuery(value: String) = filter.update { it.copy(query = value) }
    fun setPinnedOnly(value: Boolean) = filter.update { it.copy(pinnedOnly = value) }

    fun showSection(section: Section) {
        filter.update { it.copy(section = section, pinnedOnly = false) }
        clearSelection()
    }

    // ---- Selection (bulk actions) ----

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected.asStateFlow()

    fun toggleSelected(id: Long) = _selected.update { if (id in it) it - id else it + id }
    fun clearSelection() { _selected.value = emptySet() }

    private fun takeSelection(): Set<Long> = _selected.value.also { clearSelection() }

    // ---- Undo ----

    private val _undo = MutableStateFlow<UndoEvent?>(null)
    val undo: StateFlow<UndoEvent?> = _undo.asStateFlow()
    private var undoCounter = 0L

    private fun offerUndo(@StringRes one: Int, @StringRes many: Int, count: Int, undo: suspend () -> Unit) {
        val message = if (count == 1) app.getString(one) else app.getString(many, count)
        _undo.value = UndoEvent(++undoCounter, message, undo)
    }

    fun performUndo(event: UndoEvent) {
        if (_undo.value?.id == event.id) _undo.value = null
        write { event.undo() }
    }

    fun dismissUndo(event: UndoEvent) {
        if (_undo.value?.id == event.id) _undo.value = null
    }

    // ---- Single note (editor) ----

    suspend fun load(id: Long): Note? = dao.get(id)

    /** The label a new note starts with: the one being viewed, if any. */
    fun labelForNewNote(): Long? = (filter.value.section as? Section.ByLabel)?.labelId

    private val keeper = NoteKeeper(dao)

    /** The notes open in the editor (one, or two for a moment while one takes the other's place), by the key of the opening. */
    private val sessions = LinkedHashMap<String, EditSession>()

    /**
     * The session of the editor [key]: the one it had (the device was turned, the window changed) or a new one, read from
     * the database. [noteId] 0 is a new note, known by [uuid]; it may be stored already, if Android closed the app meanwhile.
     */
    suspend fun openSession(key: String, noteId: Long, uuid: String): EditSession {
        sessions[key]?.let { return it }
        // Closed a moment ago and opened again: its last save has to be in first.
        withTimeoutOrNull(3_000) { closing.toList().forEach { it.await() } }
        // The same note still open in another editor (reopened from a widget): what is written there goes in first.
        sessions.values.toList().forEach { other -> other.draft?.let { keeper.save(other, it, closing = false) } }
        val note = if (noteId != 0L) dao.get(noteId) else dao.byUuid(uuid)
        val session = EditSession(
            uuid = note?.uuid ?: uuid,
            lockNew = noteId == 0L && filter.value.section == Section.Locked,
            base = note,
            baseLabels = note?.let { dao.labelIdsOf(it.id) }.orEmpty(),
        )
        return sessions.getOrPut(key) { session }
    }

    /** Whether the editor [key] already has the note [id] on screen (a new note has its id once it is stored). */
    fun isOpen(key: String?, id: Long): Boolean = key != null && sessions[key]?.base?.id == id

    /** The note of the editor [key] changed on another device: true, and the session is over, if nothing was written in it here. */
    fun letGoIfUntouched(key: String): Boolean {
        val session = sessions[key] ?: return false
        val base = session.base ?: return false
        val draft = session.draft
        if (draft != null && (draft.title != base.title || (draft.content != session.shown && draft.content != base.content))) return false
        sessions.remove(key)
        return true
    }

    private var autosave: Job? = null

    /** Last saves on their way. */
    private val closing = java.util.concurrent.CopyOnWriteArrayList<CompletableDeferred<Unit>>()

    /** What is on screen changed: kept at once, and saved when the typing stops for a moment. */
    fun edited(session: EditSession, draft: Draft) {
        val first = session.draft == null
        session.draft = draft
        if (first) return
        autosave?.cancel()
        autosave = viewModelScope.launch {
            delay(AutosaveMillis)
            val turn = session.nextTurn()
            app.appScope.launch { keeper.save(session, draft, closing = false, turn = turn) }
        }
    }

    /** The app leaves the screen: everything open is saved now, whatever Android does with the app afterwards. */
    fun saveOpen() {
        val open = sessions.values.mapNotNull { s -> s.draft?.let { Triple(s, it, s.nextTurn()) } }
        if (open.isEmpty()) return
        autosave?.cancel()
        write { open.forEach { (session, draft, turn) -> keeper.save(session, draft, closing = false, turn = turn) } }
    }

    /**
     * The editor [key] is done with its note: the last save. [then] runs with the note's id, unless there is no note. A note
     * that was emptied goes to the Trash, with undo.
     */
    fun closeSession(key: String, draft: Draft, then: suspend (Long) -> Unit = {}) {
        val session = sessions.remove(key) ?: return
        closing.removeAll { it.isCompleted }
        session.open = false
        session.draft = draft
        autosave?.cancel()
        val turn = session.nextTurn()
        val saved = CompletableDeferred<Unit>().also { closing += it }
        write {
            val outcome = try {
                keeper.save(session, draft, closing = true, turn = turn)
            } finally {
                saved.complete(Unit)
            }
            val id = session.base?.id ?: return@write
            when (outcome) {
                NoteKeeper.Outcome.KEPT -> then(id)
                NoteKeeper.Outcome.EMPTIED -> offerUndo(R.string.note_trashed, R.string.notes_trashed, 1) { dao.setTrashed(listOf(id), null) }
                NoteKeeper.Outcome.NOTHING -> Unit
            }
        }
    }

    /** "Delete" in the editor: what is on screen is saved first and then the note goes to the Trash, with undo. */
    fun closeAndTrash(key: String, draft: Draft) = closeSession(key, draft) { id ->
        dao.setTrashed(listOf(id), System.currentTimeMillis())
        offerUndo(R.string.note_trashed, R.string.notes_trashed, 1) { dao.setTrashed(listOf(id), null) }
    }

    /**
     * Pictures picked for the note of [session]. They are copied in the app's own scope: leaving the note before they are
     * all in does not lose them. [show] puts them in the editor; once it is gone they go at the end of the stored note.
     */
    fun importImages(session: EditSession, uris: List<Uri>, show: (names: List<String>) -> Unit) {
        app.appScope.launch {
            val names = importImages(uris)
            val shown = withContext(Dispatchers.Main) { session.open.also { if (it) show(names) } }
            if (shown || names.isEmpty()) return@launch
            val draft = session.draft ?: return@launch
            val lines = names.joinToString("\n\n") { "![${if (names.size > 1) "small" else ""}]($it)" }
            write { keeper.save(session, draft.copy(content = listOf(draft.content, lines).filter { it.isNotBlank() }.joinToString("\n\n")), closing = true) }
        }
    }

    // ---- Places ----

    /** The places saved for reminders, by name. */
    val places: StateFlow<List<com.cenotes.app.data.Place>> =
        dao.observePlaces().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Saves a place to remind at (or reuses the one with the same name, moved to the new spot); returns its id. */
    suspend fun savePlace(name: String, latitude: Double, longitude: Double): Long {
        val clean = name.trim().ifEmpty { "%.4f, %.4f".format(latitude, longitude) }
        dao.placeByName(clean)?.let { old ->
            dao.movePlace(old.id, latitude, longitude)
            return old.id
        }
        return dao.insertPlace(com.cenotes.app.data.Place(name = clean, latitude = latitude, longitude = longitude))
    }

    fun deletePlace(id: Long) = write { dao.deletePlace(id) }

    /** Earlier versions of a note, the latest first (⋮ → History). */
    suspend fun versionsOf(noteId: Long): List<NoteVersion> = dao.versionsOf(noteId)

    /**
     * An earlier version is about to replace what is on screen ([draft]): that is saved, and counts as an earlier version
     * itself from now on (so it can come back).
     */
    fun beforeRestoring(session: EditSession, draft: Draft) {
        autosave?.cancel()
        val turn = session.nextTurn()
        app.appScope.launch {
            keeper.save(session, draft, closing = false, turn = turn)
            session.inHistory = false
        }
    }

    /** Whether the list can be reordered by dragging (Settings → Notes → By hand, outside the Trash and Reminders). */
    val canReorder: StateFlow<Boolean> = combine(app.settings.state, filter) { s, f ->
        s.sort == NoteSort.MANUAL && f.section != Section.Trash && f.section != Section.Reminders && f.query.isBlank()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    /**
     * The notes [shown] in the list were dragged into the order [ids]. They swap their positions among themselves, so
     * notes elsewhere (archive, other labels) keep their place around them.
     */
    fun applyOrder(ids: List<Long>, shown: List<Note>) {
        val byId = shown.associateBy { it.id }
        val order = ids.mapNotNull { byId[it] }
        if (order.size != shown.size || order.map { it.id } == shown.map { it.id }) return
        val positions = shown.map { it.position }.sortedDescending()
        // Equal positions (notes that never had one) would not keep the order: spread them out.
        val distinct = if (positions.toSet().size == positions.size) positions else positions.indices.map { positions.first() - it }
        val changes = order.mapIndexed { i, n -> n.id to distinct[i] }.filter { (id, p) -> byId.getValue(id).position != p }
        if (changes.isNotEmpty()) write { dao.setPositions(changes.toMap()) }
    }

    /** Archiving (or taking out of the archive) from the editor closes the note, with undo. */
    fun closeArchived(key: String, draft: Draft) = closeSession(key, draft) { id ->
        val (one, many) = if (draft.archived) R.string.archived_one to R.string.archived_many
        else R.string.unarchived_one to R.string.unarchived_many
        offerUndo(one, many, 1) { dao.setArchived(listOf(id), !draft.archived) }
    }

    // ---- Bulk actions on the selection ----

    fun archiveSelected(archive: Boolean) {
        val ids = takeSelection()
        if (ids.isEmpty()) return
        write {
            // A label shows archived notes too: those that already were are not touched, and undoing leaves them archived.
            val changed = dao.getMany(ids).filter { it.archived != archive }.map { it.id }
            if (changed.isEmpty()) return@write
            dao.setArchived(changed, archive)
            val (one, many) = if (archive) R.string.archived_one to R.string.archived_many
            else R.string.unarchived_one to R.string.unarchived_many
            offerUndo(one, many, changed.size) { dao.setArchived(changed, !archive) }
        }
    }

    fun deleteSelected() = deleteIds(takeSelection())

    /** "Delete" sends notes to the Trash (with undo); they are deleted for good after [TrashDays] days. */
    private fun deleteIds(ids: Set<Long>) {
        if (ids.isEmpty()) return
        write { dao.setTrashed(ids, System.currentTimeMillis()) }
        offerUndo(R.string.note_trashed, R.string.notes_trashed, ids.size) { dao.setTrashed(ids, null) }
    }

    // ---- Protected notes ----

    private val _unlocked = MutableStateFlow(false)

    /**
     * Whether the protected notes are open: after the phone's fingerprint, face or PIN, all of them at once, until
     * Cenotes leaves the screen (or "Lock" is tapped).
     */
    val unlocked: StateFlow<Boolean> = _unlocked.asStateFlow()

    fun unlock() { _unlocked.value = true }

    /** When the user went to pick a picture, take a photo, dictate or share from a note: that is not leaving Cenotes. */
    private var awayFor: Long? = null

    fun goingAway() { awayFor = android.os.SystemClock.elapsedRealtime() }

    /** Cenotes left the screen: the protected notes close, unless it is only for a picker of its own. */
    fun leftScreen() { if (awayFor == null) lock() }

    /** Back on the screen. A picker left open for long was a way out after all. */
    fun backOnScreen() {
        val since = awayFor ?: return
        awayFor = null
        if (android.os.SystemClock.elapsedRealtime() - since > AwayMillis) lock()
    }

    fun lock() {
        _unlocked.value = false
        if (filter.value.section == Section.Locked) clearSelection()
    }

    /** Protects the selected notes, or takes them out of "Protected" ([locked] false), with undo. */
    fun setLockedOnSelected(locked: Boolean) {
        val ids = takeSelection()
        if (ids.isEmpty()) return
        write { dao.setLocked(ids, locked) }
        val (one, many) = if (locked) R.string.locked_one to R.string.locked_many else R.string.unlocked_one to R.string.unlocked_many
        offerUndo(one, many, ids.size) { dao.setLocked(ids, !locked) }
    }

    /** "Protect" in the editor: what is on screen is saved first and then the note is protected (or not), with undo. */
    fun closeAndLock(key: String, draft: Draft, locked: Boolean) = closeSession(key, draft) { id ->
        dao.setLocked(listOf(id), locked)
        val (one, many) = if (locked) R.string.locked_one to R.string.locked_many else R.string.unlocked_one to R.string.unlocked_many
        offerUndo(one, many, 1) { dao.setLocked(listOf(id), !locked) }
    }

    // ---- Trash ----

    /** Brings the selected notes back from the Trash (where they were: list or archive). */
    fun restoreSelected() {
        val ids = takeSelection()
        if (ids.isEmpty()) return
        write { dao.setTrashed(ids, null) }
        offerUndo(R.string.restored_one, R.string.restored_many, ids.size) { dao.setTrashed(ids, System.currentTimeMillis()) }
    }

    /** Deletes the selected notes of the Trash for good (the screen asks first; there is no undo). */
    fun deleteSelectedForever() {
        val ids = takeSelection()
        if (ids.isNotEmpty()) write { dao.deleteNotes(ids) }
    }

    /** Empties the whole Trash for good (the screen asks first). */
    fun emptyTrash() {
        clearSelection()
        write { dao.deleteNotes(dao.trashIds()) }
    }

    // ---- Colour ----

    /** Gives the selected notes a background colour (0 = none). Keeps the selection. */
    fun setColorOnSelected(color: Int) {
        val ids = _selected.value
        if (ids.isNotEmpty()) write { dao.setColor(ids, color) }
    }

    /** Pins all selected notes, or unpins them if they all were pinned already. */
    fun pinSelected() {
        val ids = takeSelection()
        if (ids.isEmpty()) return
        write {
            val allPinned = dao.getMany(ids).all { it.pinned }
            dao.setPinned(ids, !allPinned)
        }
    }

    /** Adds [labelId] to all the selected notes, or removes it ([add] = false). Keeps the selection. */
    fun setLabelOnSelected(labelId: Long, add: Boolean) {
        val ids = _selected.value
        if (ids.isEmpty()) return
        write { if (add) dao.addLabel(ids, labelId) else dao.removeLabel(ids, labelId) }
    }

    /** For the bulk label dialog: how many of the selected notes have each label. */
    fun selectedLabelCounts(items: List<NoteItem>): Map<Long, Int> {
        val ids = _selected.value
        return items.filter { it.note.id in ids }.flatMap { it.labels }.groupingBy { it.id }.eachCount()
    }

    // ---- Labels ----

    suspend fun createLabel(name: String): Long? {
        val clean = name.trim()
        if (clean.isEmpty()) return null
        return dao.labelIdFor(clean)
    }

    fun renameLabel(id: Long, name: String) {
        val clean = name.trim()
        if (clean.isNotEmpty()) write { runCatching { dao.renameLabel(id, clean) } }
    }

    fun setLabelColor(id: Long, color: Int) = write { dao.setLabelColor(id, color) }

    /** The app settings (the editor needs "checked items to the bottom"). */
    val settings = app.settings.state

    val customColors: StateFlow<List<Int>> =
        app.settings.state.map { it.customColors }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    fun addCustomColor(color: Int) = app.settings.addCustomColor(color)

    fun editCustomColor(old: Int, new: Int) {
        app.settings.replaceCustomColor(old, new)
        write { dao.recolorLabels(old, new) }
    }

    fun deleteCustomColor(color: Int) = app.settings.removeCustomColor(color)

    fun deleteLabel(id: Long) {
        write { dao.deleteLabel(id) }
        if ((filter.value.section as? Section.ByLabel)?.labelId == id) showSection(Section.All)
    }

    /** After an import: widgets and shortcuts need to show the new notes. */
    fun refreshExternalViews() = write { }

    companion object {
        val Factory = viewModelFactory {
            initializer { NotesViewModel(this[APPLICATION_KEY] as CenotesApp) }
        }
    }
}

