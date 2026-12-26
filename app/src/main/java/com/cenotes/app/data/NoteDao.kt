package com.cenotes.app.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
abstract class NoteDao {
    // Long readings are in a transaction: Android brings them in pieces, and a note deleted between two of them closed the app
    // (seen in Cemail, 2026-12-25: "Couldn't read row 310").

    // ---- Notes ----

    /** Every note that is not in the Trash (the list, widgets, shortcuts and backups only see these). */
    @Query("SELECT * FROM notes WHERE trashedAt IS NULL ORDER BY pinned DESC, updatedAt DESC")
    @Transaction
    abstract fun observeAll(): Flow<List<Note>>

    @Query("SELECT * FROM notes WHERE trashedAt IS NULL ORDER BY pinned DESC, updatedAt DESC")
    @Transaction
    abstract suspend fun all(): List<Note>

    /** The Trash, most recently deleted first. */
    @Query("SELECT * FROM notes WHERE trashedAt IS NOT NULL ORDER BY trashedAt DESC")
    @Transaction
    abstract fun observeTrash(): Flow<List<Note>>

    @Query("UPDATE notes SET trashedAt = :at, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun setTrashed(ids: Collection<Long>, at: Long?)

    @Query("SELECT id FROM notes WHERE trashedAt IS NOT NULL AND trashedAt < :before")
    abstract suspend fun trashedBefore(before: Long): List<Long>

    @Query("SELECT id FROM notes WHERE trashedAt IS NOT NULL")
    abstract suspend fun trashIds(): List<Long>

    @Query("UPDATE notes SET locked = :locked, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun setLocked(ids: Collection<Long>, locked: Boolean)

    @Query("UPDATE notes SET color = :color, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun setColor(ids: Collection<Long>, color: Int)

    // ---- Reminders ----

    @Query("UPDATE notes SET reminderAt = :at, reminderRepeat = :repeat WHERE id = :id")
    abstract suspend fun setReminder(id: Long, at: Long?, repeat: Int)

    /** Reminders whose time has come (notes in the Trash never remind). */
    @Query("SELECT * FROM notes WHERE reminderAt IS NOT NULL AND reminderAt <= :now AND trashedAt IS NULL")
    abstract suspend fun dueReminders(now: Long): List<Note>

    /** The earliest reminder after [after], to wake up for it. */
    @Query("SELECT MIN(reminderAt) FROM notes WHERE reminderAt > :after AND trashedAt IS NULL")
    abstract suspend fun nextReminder(after: Long): Long?

    /** Contents of every note, Trash and history included (its images are kept until the note is gone for good). */
    @Query("SELECT content FROM notes UNION ALL SELECT content FROM note_versions")
    @Transaction
    abstract suspend fun allContents(): List<String>

    @Query("SELECT * FROM notes WHERE id = :id")
    abstract suspend fun get(id: Long): Note?

    @Query("SELECT * FROM notes WHERE id IN (:ids)")
    @Transaction
    abstract suspend fun getMany(ids: Collection<Long>): List<Note>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insert(note: Note): Long

    @Update
    protected abstract suspend fun updateRaw(note: Note)

    /** Saves the note and stamps [Note.modifiedAt], and [Note.flagsAt] if more than the text changed. */
    @Transaction
    open suspend fun update(note: Note) {
        val now = maxOf(System.currentTimeMillis(), note.modifiedAt)
        val was = get(note.id)
        updateRaw(note.copy(modifiedAt = now, flagsAt = if (was == null || was.differsBesidesText(note)) now else was.flagsAt))
    }

    /** Runs [block] with nothing else written in between. */
    @Transaction
    open suspend fun atOnce(block: suspend () -> Unit) = block()

    /** Every note, the Trash included. */
    @Query("SELECT * FROM notes ORDER BY id")
    @Transaction
    abstract suspend fun everything(): List<Note>

    @Query("UPDATE notes SET modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun touch(ids: Collection<Long>)

    @Query("UPDATE notes SET archived = :archived, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun setArchived(ids: Collection<Long>, archived: Boolean)

    @Query("UPDATE notes SET pinned = :pinned, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (:ids)")
    abstract suspend fun setPinned(ids: Collection<Long>, pinned: Boolean)

    @Query("DELETE FROM notes WHERE id IN (:ids)")
    protected abstract suspend fun deleteNotesOnly(ids: Collection<Long>)

    @Query("SELECT * FROM deleted_notes")
    abstract suspend fun deletedNotes(): List<DeletedNote>

    /** What was deleted here before joining other devices says nothing about their notes. */
    @Query("DELETE FROM deleted_notes")
    abstract suspend fun forgetDeleted()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertDeleted(deleted: List<DeletedNote>)

    @Query("UPDATE notes SET modifiedAt = :at, flagsAt = :flagsAt WHERE id = :id")
    abstract suspend fun setModified(id: Long, at: Long, flagsAt: Long = at)

    @Query("SELECT * FROM notes WHERE uuid = :uuid LIMIT 1")
    abstract suspend fun byUuid(uuid: String): Note?

    /** Deletes notes together with their label links and their history, and remembers them as deleted for good. */
    @Transaction
    open suspend fun deleteNotes(ids: Collection<Long>) {
        insertDeleted(getMany(ids).map { DeletedNote(it.uuid, it.modifiedAt) })
        deleteLinksOfNotes(ids)
        deleteVersionsOf(ids)
        deleteNotesOnly(ids)
    }

    // ---- Places ----

    @Query("SELECT * FROM places ORDER BY name COLLATE NOCASE")
    abstract fun observePlaces(): Flow<List<Place>>

    @Query("SELECT * FROM places")
    abstract suspend fun places(): List<Place>

    @Insert
    abstract suspend fun insertPlace(place: Place): Long

    @Query("SELECT * FROM places WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun placeByName(name: String): Place?

    @Query("UPDATE places SET latitude = :latitude, longitude = :longitude WHERE id = :id")
    abstract suspend fun movePlace(id: Long, latitude: Double, longitude: Double)

    @Query("DELETE FROM places WHERE id = :id")
    protected abstract suspend fun deletePlaceOnly(id: Long)

    @Query("UPDATE notes SET placeId = NULL, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE placeId = :id")
    protected abstract suspend fun clearPlace(id: Long)

    /** The notes with a label count as changed when it gets another name or goes. */
    @Query("UPDATE notes SET modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id IN (SELECT noteId FROM note_labels WHERE labelId = :labelId)")
    protected abstract suspend fun touchLabelled(labelId: Long)

    /** Forgets a saved place; the notes that reminded there just stop doing so. */
    @Transaction
    open suspend fun deletePlace(id: Long) {
        clearPlace(id)
        deletePlaceOnly(id)
    }

    /** Notes that remind at a place (not those in the Trash). */
    @Query("SELECT * FROM notes WHERE placeId IS NOT NULL AND trashedAt IS NULL")
    abstract suspend fun placeReminders(): List<Note>

    @Query("UPDATE notes SET placeId = :placeId, placeLeave = :leave, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id = :id")
    abstract suspend fun setPlace(id: Long, placeId: Long?, leave: Boolean)

    // ---- Order by hand ----

    @Query("UPDATE notes SET position = :position, modifiedAt = " + NowSql + ", flagsAt = " + NowSql + " WHERE id = :id")
    abstract suspend fun setPosition(id: Long, position: Long)

    /** Gives each note its new place (id → position) at once. */
    @Transaction
    open suspend fun setPositions(positions: Map<Long, Long>) {
        positions.forEach { (id, p) -> setPosition(id, p) }
    }

    // ---- History ----

    @Query("SELECT COUNT(*) FROM note_versions")
    abstract suspend fun versionCount(): Int

    /** Earlier versions of a note, the latest first. */
    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC")
    @Transaction
    abstract suspend fun versionsOf(noteId: Long): List<NoteVersion>

    @Insert
    protected abstract suspend fun insertVersion(version: NoteVersion)

    @Query(
        "DELETE FROM note_versions WHERE noteId = :noteId AND id NOT IN " +
            "(SELECT id FROM note_versions WHERE noteId = :noteId ORDER BY savedAt DESC, id DESC LIMIT :keep)",
    )
    protected abstract suspend fun trimVersions(noteId: Long, keep: Int)

    @Query("DELETE FROM note_versions WHERE noteId IN (:noteIds)")
    protected abstract suspend fun deleteVersionsOf(noteIds: Collection<Long>)

    /** Keeps [version] and drops the oldest ones beyond [MaxVersions]. */
    @Transaction
    open suspend fun addVersion(version: NoteVersion) {
        insertVersion(version)
        trimVersions(version.noteId, MaxVersions)
    }

    // ---- Labels ----

    @Query("SELECT * FROM labels ORDER BY name COLLATE NOCASE")
    abstract fun observeLabels(): Flow<List<Label>>

    @Query("SELECT * FROM labels ORDER BY name COLLATE NOCASE")
    abstract suspend fun labels(): List<Label>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertLabel(label: Label): Long

    @Query("SELECT * FROM labels WHERE name = :name COLLATE NOCASE LIMIT 1")
    abstract suspend fun labelByName(name: String): Label?

    @Query("UPDATE labels SET name = :name WHERE id = :id")
    protected abstract suspend fun renameLabelOnly(id: Long, name: String)

    @Transaction
    open suspend fun renameLabel(id: Long, name: String) {
        renameLabelOnly(id, name)
        touchLabelled(id)
    }

    @Query("UPDATE labels SET color = :color WHERE id = :id")
    abstract suspend fun setLabelColor(id: Long, color: Int)

    /** A saved custom colour was edited: labels that used it follow. */
    @Query("UPDATE labels SET color = :new WHERE color = :old")
    abstract suspend fun recolorLabels(old: Int, new: Int)

    @Query("DELETE FROM labels WHERE id = :id")
    protected abstract suspend fun deleteLabelOnly(id: Long)

    @Query("DELETE FROM note_labels WHERE labelId = :labelId")
    protected abstract suspend fun deleteLinksOfLabel(labelId: Long)

    /** Removes a label everywhere; the notes themselves stay. */
    @Transaction
    open suspend fun deleteLabel(id: Long) {
        touchLabelled(id)
        deleteLinksOfLabel(id)
        deleteLabelOnly(id)
    }

    /** Returns the id of the label with this name, creating it if needed. */
    @Transaction
    open suspend fun labelIdFor(name: String): Long {
        labelByName(name)?.let { return it.id }
        val id = insertLabel(Label(name = name))
        return if (id > 0) id else labelByName(name)!!.id
    }

    // ---- Note ↔ label links ----

    @Query("SELECT * FROM note_labels")
    abstract fun observeLinks(): Flow<List<NoteLabel>>

    @Query("SELECT * FROM note_labels")
    abstract suspend fun links(): List<NoteLabel>

    @Query("SELECT labelId FROM note_labels WHERE noteId = :noteId")
    abstract suspend fun labelIdsOf(noteId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    abstract suspend fun insertLinks(links: List<NoteLabel>)

    @Query("DELETE FROM note_labels WHERE noteId IN (:noteIds)")
    protected abstract suspend fun deleteLinksOfNotes(noteIds: Collection<Long>)

    @Query("DELETE FROM note_labels WHERE labelId = :labelId AND noteId IN (:noteIds)")
    protected abstract suspend fun removeLabelOnly(noteIds: Collection<Long>, labelId: Long)

    @Transaction
    open suspend fun removeLabel(noteIds: Collection<Long>, labelId: Long) {
        removeLabelOnly(noteIds, labelId)
        touch(noteIds)
    }

    @Transaction
    open suspend fun setLabels(noteId: Long, labelIds: Collection<Long>) {
        deleteLinksOfNotes(listOf(noteId))
        insertLinks(labelIds.map { NoteLabel(noteId, it) })
        touch(listOf(noteId))
    }

    @Transaction
    open suspend fun addLabel(noteIds: Collection<Long>, labelId: Long) {
        insertLinks(noteIds.map { NoteLabel(it, labelId) })
        touch(noteIds)
    }
}

/** SQLite expression for "now" in milliseconds, for queries that stamp [Note.modifiedAt]. */
const val NowSql = "CAST((julianday('now') - 2440587.5) * 86400000 AS INTEGER)"
