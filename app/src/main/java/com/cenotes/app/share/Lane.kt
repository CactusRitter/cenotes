package com.cenotes.app.share

import com.cenotes.app.data.DeletedNote
import com.cenotes.app.data.Note
import com.cenotes.app.data.NoteDao
import com.cenotes.app.data.NoteSerializer
import com.cenotes.app.data.NoteVersion
import com.cenotes.app.data.Place
import com.cenotes.app.data.Repeat
import org.json.JSONArray
import org.json.JSONObject

/** A label as it was at [at]; [gone]: deleted then. The latest one counts, whichever device it comes from. */
data class LabelMark(val name: String, val color: Int, val at: Long, val gone: Boolean = false) : Comparable<LabelMark> {
    override fun compareTo(other: LabelMark) = compareValuesBy(this, other, { it.at }, { it.gone }, { it.color }, { it.name })
}

/**
 * What this device remembers between one time and the next: [texts], the clock of the text of each note when it was last put
 * together (a text with a later one was written since), and [labels] by their name in lower case.
 */
class Memory(val texts: HashMap<String, Long> = HashMap(), val labels: HashMap<String, LabelMark> = HashMap()) {
    fun toJson(): JSONObject = JSONObject().put("texts", JSONObject(texts as Map<*, *>)).put("labels", labelsJson(labels))

    companion object {
        fun of(o: JSONObject) = Memory(
            o.getJSONObject("texts").let { t -> t.keys().asSequence().associateWithTo(HashMap()) { t.getLong(it) } },
            labelsOf(o.getJSONObject("labels")),
        )
    }
}

private fun labelsJson(labels: Map<String, LabelMark>) = JSONObject().also { o ->
    labels.toSortedMap().forEach { (key, l) -> o.put(key, JSONObject().put("name", l.name).put("color", l.color).put("at", l.at).put("gone", l.gone)) }
}

private fun labelsOf(o: JSONObject): HashMap<String, LabelMark> = o.keys().asSequence().associateWithTo(HashMap()) { key ->
    o.getJSONObject(key).let { LabelMark(it.getString("name"), it.getInt("color"), it.getLong("at"), it.optBoolean("gone")) }
}

/**
 * All the notes of one device, as it leaves them for the others: each device writes only its own lane and reads the rest, so
 * no one ever writes over another. Putting two lanes together gives the same whatever the order and however often it is done.
 */
class Lane(val notes: List<NoteSerializer.Parsed>, val deleted: Map<String, Long>, val labels: Map<String, LabelMark>) {

    companion object {
        /** A lane written by a newer Cenotes, with things this one does not know, is left alone. */
        const val FORMAT = 1

        fun of(o: JSONObject): Lane {
            val notes = o.getJSONArray("notes")
            val gone = o.getJSONObject("deleted")
            return Lane(
                (0 until notes.length()).map { i ->
                    val n = notes.getJSONObject(i)
                    NoteSerializer.fromJson(n).let { p -> p.copy(note = p.note.copy(trashedAt = n.optLong("trashedAt").takeIf { it > 0 })) }
                },
                gone.keys().asSequence().associateWith { gone.getLong(it) },
                labelsOf(o.getJSONObject("labels")),
            )
        }

        /** This device's lane now. */
        suspend fun write(dao: NoteDao, memory: Memory): JSONObject {
            val places = dao.places().associateBy { it.id }
            val names = dao.labels().associate { it.id to it.name }
            val labelsOf = dao.links().groupBy({ it.noteId }, { names[it.labelId] })
            val notes = JSONArray()
            dao.everything().sortedBy { it.uuid }.forEach { n ->
                notes.put(NoteSerializer.toJson(n, n.content, labelsOf[n.id].orEmpty().filterNotNull().sorted(), n.placeId?.let(places::get)).put("trashedAt", n.trashedAt ?: 0L))
            }
            return JSONObject().put("format", FORMAT).put("notes", notes)
                .put("deleted", JSONObject().also { o -> dao.deletedNotes().sortedBy { it.uuid }.forEach { o.put(it.uuid, it.deletedAt) } })
                .put("labels", labelsJson(memory.labels))
        }
    }
}

/** Puts what other devices have together with what is here. [now] is the clock, for the tests. */
class Merger(private val dao: NoteDao, private val memory: Memory, private val now: () -> Long = System::currentTimeMillis) {
    /** Notes that are now different here. */
    val changed = HashSet<Long>()

    /** Notes the labels that were made, changed or deleted here since the last time. The first time, one with a colour counts more than one without. */
    suspend fun noteLabels() {
        val first = memory.labels.isEmpty()
        val here = dao.labels().associateBy { it.name.lowercase() }
        here.forEach { (key, l) ->
            val known = memory.labels[key]
            if (known == null || known.gone || known.name != l.name || known.color != l.color) {
                memory.labels[key] = LabelMark(l.name, l.color, if (first) (if (l.color == 0) 0 else 1) else maxOf(now(), (known?.at ?: 0) + 1))
            }
        }
        memory.labels.filter { (key, l) -> !l.gone && key !in here }.forEach { (key, l) -> memory.labels[key] = l.copy(at = maxOf(now(), l.at + 1), gone = true) }
    }

    /** [joining]: the first time on this device, when the same note may be on both without having ever been shared. */
    suspend fun take(lane: Lane, joining: Boolean) = dao.atOnce {
        noteLabels()
        val goneLabels = ArrayList<String>()
        lane.labels.forEach { (key, theirs) ->
            val ours = memory.labels[key]
            if (ours != null && theirs <= ours) return@forEach
            memory.labels[key] = theirs
            val label = dao.labelByName(theirs.name)
            when {
                theirs.gone -> if (label != null) goneLabels += key
                else -> {
                    val id = label?.id ?: dao.labelIdFor(theirs.name)
                    if (label != null && label.name != theirs.name) dao.renameLabel(id, theirs.name)
                    if ((label?.color ?: 0) != theirs.color) dao.setLabelColor(id, theirs.color)
                }
            }
        }

        val tombs = dao.deletedNotes().associateTo(HashMap()) { it.uuid to it.deletedAt }
        lane.deleted.filter { (uuid, at) -> at > (tombs[uuid] ?: -1) }.forEach { (uuid, at) ->
            tombs[uuid] = at
            dao.insertDeleted(listOf(DeletedNote(uuid, at)))
        }
        if (joining) adoptTwins(lane, tombs)
        lane.deleted.keys.forEach { uuid ->
            val note = dao.byUuid(uuid) ?: return@forEach
            val at = tombs.getValue(uuid)
            if (note.modifiedAt > at) return@forEach
            changed += note.id
            if (joining) {
                // It was deleted elsewhere before the two ever met: not a reason to lose it here without a word.
                dao.setTrashed(listOf(note.id), now())
                return@forEach
            }
            dao.deleteNotes(listOf(note.id))
            dao.insertDeleted(listOf(DeletedNote(uuid, at)))
            memory.texts.remove(uuid)
        }
        lane.notes.forEach { note(it, tombs) }

        goneLabels.forEach { key ->
            // Notes changed here since then may still have it: gone is gone.
            if (memory.labels[key]?.gone == true) dao.labelByName(memory.labels.getValue(key).name)?.let { dao.deleteLabel(it.id) }
        }
        // Labels a note brought with it and nobody had listed.
        noteLabels()
    }

    /** The same note on both sides under two identities (it was copied to each on its own): this device takes the other's. */
    private suspend fun adoptTwins(lane: Lane, tombs: Map<String, Long>) {
        val theirs = lane.notes.map { it.note.uuid }.toSet()
        val free = dao.everything().filter { it.uuid !in theirs }.groupByTo(HashMap()) { it.title to it.content }
        lane.notes.forEach { p ->
            if (dao.byUuid(p.note.uuid) != null || p.note.uuid in tombs) return@forEach
            val twin = free[p.note.title to p.note.content]?.removeFirstOrNull() ?: return@forEach
            dao.insert(twin.copy(uuid = p.note.uuid))
        }
    }

    private suspend fun note(p: NoteSerializer.Parsed, tombs: Map<String, Long>) {
        val theirs = p.note
        val ours = dao.byUuid(theirs.uuid)
        if (ours == null) {
            if (theirs.title.isBlank() && theirs.content.isBlank()) return
            if ((tombs[theirs.uuid] ?: -1) >= theirs.modifiedAt) return
            val id = dao.insert(settled(theirs))
            labelsAndPlace(id, p)
            stamp(id, theirs)
            changed += id
            return
        }
        val sameText = theirs.title == ours.title && theirs.content == ours.content
        val textWins = compareValuesBy(theirs, ours, { it.updatedAt }, { it.title }, { it.content }) > 0
        val restWins = theirs.flagsAt > ours.flagsAt
        val known = memory.texts[ours.uuid] ?: -1
        if (!sameText && ours.updatedAt > known && theirs.updatedAt > known) {
            // Written on both sides without seeing each other: the one that does not stay goes to the history.
            val lost = if (textWins) ours else theirs
            if (lost.title.isNotBlank() || lost.content.isNotBlank()) dao.addVersion(NoteVersion(noteId = ours.id, title = lost.title, content = lost.content, savedAt = lost.updatedAt))
        }
        var note = if (restWins) settled(theirs) else ours
        note = note.copy(id = ours.id, createdAt = minOf(ours.createdAt, theirs.createdAt), flagsAt = maxOf(ours.flagsAt, theirs.flagsAt), modifiedAt = maxOf(ours.modifiedAt, theirs.modifiedAt))
        val text = if (textWins) theirs else ours
        note = note.copy(title = text.title, content = text.content, updatedAt = text.updatedAt, placeId = ours.placeId, placeLeave = ours.placeLeave)
        // Written after it was thrown away on the other device: it is still wanted.
        if (note.trashedAt.let { it != null && note.updatedAt > it }) note = note.copy(trashedAt = null)
        if (note != ours) {
            dao.insert(note)
            changed += ours.id
        }
        if (restWins) labelsAndPlace(ours.id, p)
        stamp(ours.id, note)
    }

    private suspend fun stamp(id: Long, note: Note) {
        dao.setModified(id, note.modifiedAt, note.flagsAt)
        memory.texts[note.uuid] = maxOf(note.updatedAt, memory.texts[note.uuid] ?: 0)
    }

    /** Each device moves its reminders on by itself: one that comes late is already done, or waits for its next time. */
    private fun settled(theirs: Note): Note {
        val at = theirs.reminderAt ?: return theirs
        if (at > now()) return theirs
        val next = Repeat.of(theirs.reminderRepeat).next(at, now(), Repeat.dayOf(theirs.reminderRepeat))
        return theirs.copy(reminderAt = next, reminderRepeat = if (next == null) 0 else theirs.reminderRepeat)
    }

    private suspend fun labelsAndPlace(id: Long, p: NoteSerializer.Parsed) {
        dao.setLabels(id, p.labels.map { dao.labelIdFor(it) })
        val place = p.place
        if (place == null) { dao.setPlace(id, null, false); return }
        val here = dao.placeByName(place.name)
        if (here != null && (here.latitude != place.latitude || here.longitude != place.longitude)) dao.movePlace(here.id, place.latitude, place.longitude)
        dao.setPlace(id, here?.id ?: dao.insertPlace(Place(name = place.name, latitude = place.latitude, longitude = place.longitude)), place.leave)
    }
}
