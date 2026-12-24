package com.cenotes.app.data

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** All the editor holds of a note at one moment. */
data class Draft(
    val title: String,
    val content: String,
    val pinned: Boolean = false,
    val labelIds: List<Long> = emptyList(),
    val archived: Boolean = false,
    val color: Int = 0,
    val reminder: Reminder = Reminder(),
) {
    val blank: Boolean get() = title.isBlank() && content.isBlank()
}

/**
 * One opening of a note in the editor, from the moment it is opened until its last save. A new note is known by [uuid]
 * from the start, so it is stored once however often it is saved (also after Android closed the app in between).
 */
class EditSession(
    val uuid: String,
    /** Written while looking at "Protected": protected from the start. */
    val lockNew: Boolean = false,
    /** The note as this session last read or saved it; null while a new note is not stored. */
    @Volatile var base: Note? = null,
    var baseLabels: List<Long> = emptyList(),
) {
    /** The text as it was when the note was opened. */
    val opened: Pair<String, String>? = base?.let { it.title to it.content }

    /**
     * [Note.content] of [base] as the editor writes it back. The editor tidies the Markdown a little (a marker, a
     * space), and that alone is not an edit: while its text is still this one, the note keeps its own.
     */
    @Volatile var shown: String? = null

    /** What is on screen now: survives turning the device, and is what gets saved when the app leaves the screen. */
    @Volatile var draft: Draft? = null

    /** The text from before this session (or from before an old version was brought back) is already in the history. */
    var inHistory = false

    /** Whether the editor is still there. */
    @Volatile var open = true

    private val lock = Mutex()
    private var asked = 0L
    private var done = 0L

    /** Saves are asked for in order on the main thread but run on others: an older one never undoes a newer one. */
    @Synchronized fun nextTurn(): Long = ++asked

    suspend fun <T> inTurn(turn: Long, late: () -> T, block: suspend () -> T): T = lock.withLock {
        if (turn < done) return@withLock late()
        done = turn
        block()
    }
}

/**
 * Saves what the editor holds. It is called often (a moment after typing stops, when the app leaves the screen, on
 * closing), so it only writes what this session changed, on top of what the note is now: a reminder that went off, or the
 * note being thrown away from the list meanwhile, stays as it is.
 */
class NoteKeeper(private val dao: NoteDao) {

    enum class Outcome { KEPT, NOTHING, EMPTIED }

    /**
     * [closing]: the last save of the session. Only then does an empty note count as emptied on purpose: it goes to the
     * Trash with the text it had ([Outcome.EMPTIED]), never away for good.
     */
    suspend fun save(session: EditSession, draft: Draft, closing: Boolean, turn: Long = session.nextTurn()): Outcome =
        session.inTurn(turn, late = { if (session.base == null) Outcome.NOTHING else Outcome.KEPT }) {
            var outcome = Outcome.NOTHING
            dao.atOnce { outcome = store(session, draft, closing) }
            outcome
        }

    private suspend fun store(session: EditSession, draft: Draft, closing: Boolean): Outcome {
        val base = session.base ?: dao.byUuid(session.uuid)?.also { stored ->
            // Stored by an earlier life of this same editor (Android had closed the app).
            session.base = stored
            session.baseLabels = dao.labelIdsOf(stored.id)
        }
        if (base == null) {
            if (draft.blank) return Outcome.NOTHING
            insert(session, draft)
            return Outcome.KEPT
        }
        val current = dao.get(base.id)
        if (current == null) {
            // Deleted for good while it was open: it comes back only if something was written since.
            if (draft.blank || (draft.title == base.title && draft.content == session.shown)) return Outcome.NOTHING
            insert(session, draft, uuid = newUuid())
            return Outcome.KEPT
        }
        if (draft.blank && !(base.title.isBlank() && base.content.isBlank())) {
            if (!closing) return Outcome.KEPT // perhaps all selected to be written again
            val (title, content) = session.opened ?: (base.title to base.content)
            if (session.opened == null && title.length + content.length < SCRAP) {
                dao.deleteNotes(listOf(base.id)) // a new note, a few letters, and never mind
                session.base = null
                return Outcome.NOTHING
            }
            // Written since it was opened and then emptied too: that text stays in the history.
            if (current.title != title || current.content != content) {
                dao.addVersion(NoteVersion(noteId = current.id, title = current.title, content = current.content, savedAt = current.updatedAt))
            }
            dao.update(current.copy(title = title, content = content))
            dao.setTrashed(listOf(base.id), System.currentTimeMillis())
            return Outcome.EMPTIED
        }

        val content = if (draft.content == session.shown) base.content else draft.content
        val merged = merge(current, base, draft, content)
        val textChanged = merged.title != current.title || merged.content != current.content
        if (textChanged) {
            // History: the text as it was before this session, once; and any text that came from elsewhere meanwhile.
            val fromElsewhere = current.title != base.title || current.content != base.content
            if (!session.inHistory || fromElsewhere) {
                dao.addVersion(NoteVersion(noteId = current.id, title = current.title, content = current.content, savedAt = current.updatedAt))
            }
            session.inHistory = true
        }
        if (merged != current) dao.update(if (textChanged) merged.copy(updatedAt = System.currentTimeMillis()) else merged)

        val had = session.baseLabels.toSet()
        val wanted = draft.labelIds.toSet()
        if (wanted != had) {
            val now = dao.labelIdsOf(current.id)
            val labels = now.filter { it !in had - wanted } + (wanted - had - now.toSet())
            if (labels.toSet() != now.toSet()) dao.setLabels(current.id, labels)
        }
        session.base = merged
        session.baseLabels = draft.labelIds
        session.shown = draft.content
        return Outcome.KEPT
    }

    private suspend fun insert(session: EditSession, draft: Draft, uuid: String = session.uuid) {
        val note = Note(
            title = draft.title, content = draft.content, pinned = draft.pinned, archived = draft.archived, color = draft.color,
            reminderAt = draft.reminder.at, reminderRepeat = draft.reminder.stored,
            placeId = draft.reminder.placeId, placeLeave = draft.reminder.placeLeave,
            locked = session.lockNew || session.base?.locked == true, uuid = uuid,
        )
        val id = dao.insert(note)
        dao.setLabels(id, draft.labelIds)
        session.base = note.copy(id = id)
        session.baseLabels = draft.labelIds
        session.shown = draft.content
        session.inHistory = true // what it said while it was being written for the first time is no earlier version
    }

    companion object {
        /** A new note emptied again is thrown away if it never had more than this many characters. */
        private const val SCRAP = 40

        /** [current] with what [draft] changed since [base]; [content] is the draft's text. */
        fun merge(current: Note, base: Note, draft: Draft, content: String): Note {
            val was = Reminder.of(base)
            val now = draft.reminder
            val time = now.at != was.at || now.repeat != was.repeat
            val place = now.placeId != was.placeId || now.placeLeave != was.placeLeave
            return current.copy(
                title = if (draft.title != base.title) draft.title else current.title,
                content = if (content != base.content) content else current.content,
                pinned = if (draft.pinned != base.pinned) draft.pinned else current.pinned,
                archived = if (draft.archived != base.archived) draft.archived else current.archived,
                color = if (draft.color != base.color) draft.color else current.color,
                reminderAt = if (time) now.at else current.reminderAt,
                reminderRepeat = if (time) now.stored else current.reminderRepeat,
                placeId = if (place) now.placeId else current.placeId,
                placeLeave = if (place) now.placeLeave else current.placeLeave,
            )
        }
    }
}
