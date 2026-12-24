package com.cenotes.app.data

import android.content.Context
import android.net.Uri
import com.ce.kit.backup.BackupFormat
import com.ce.kit.backup.NotABackupException
import com.ce.kit.backup.PrefsBackup
import com.ce.kit.backup.TooNewException
import com.ce.kit.log.AppLog
import com.cenotes.app.BuildConfig
import com.cenotes.app.ui.markdown.imageNames
import com.cenotes.app.ui.markdown.withoutImages
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Backup container (shared with Cemail): a .zip with a `manifest.json` and the data in separate, clearly named entries:
 *
 * - `manifest.json`: `{"app":"cenotes","container":1,"appVersion":"…","createdAt":ms,"contents":["notes","settings"]}`
 * - `notes.json` (+ `images/<file>`): the notes, format 9 (see [Format]); images are optional.
 * - `settings.json`: the settings, exactly what [SettingsRepository.exportJson] writes.
 *
 * Importing reads the zip, looks at what is in it and lets the user choose what to restore. Only this container is
 * understood (no older formats). Importing notes merges: a note that is already here (same uuid) is kept or updated,
 * never duplicated.
 */
class Backup(
    private val context: Context,
    private val dao: NoteDao,
    private val images: ImageStore,
    private val settings: SettingsRepository,
) {

    data class ExportResult(val notes: Int, val images: Int)

    /** What a backup file carries (and so what the import can restore). */
    data class Contents(val notes: Boolean, val settings: Boolean)

    /**
     * [added] new notes; [updated] notes here replaced by a newer copy from the backup; [skipped] notes already here
     * (or empty); [kept] notes the backup has but that were deleted for good here, so they stay deleted.
     */
    data class ImportResult(val added: Int, val skipped: Int, val images: Int, val updated: Int = 0, val kept: Int = 0, val settingsRestored: Boolean = false, val notesRestored: Boolean = false, val damaged: Boolean = false)

    /** Whether a backup would carry protected notes (the file is not encrypted: it asks for the phone's lock first). */
    suspend fun hasProtected(): Boolean = withContext(Dispatchers.IO) { dao.all().any { it.locked } }

    // ---- Export ----

    /**
     * One backup zip: `manifest.json` + `notes.json` (+ `images/…` if [includeImages]) if [includeNotes] + `settings.json`
     * if [includeSettings]. `contents` in the manifest says what went in.
     */
    suspend fun export(uri: Uri, includeNotes: Boolean, includeImages: Boolean, includeSettings: Boolean): ExportResult = withContext(Dispatchers.IO) {
        require(includeNotes || includeSettings) { "Nothing to back up" }
        val includeImages = includeNotes && includeImages
        val notes = if (includeNotes) dao.all() else emptyList()
        var imageCount = 0
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("No se pudo escribir el archivo")
        ZipOutputStream(out.buffered()).use { zip ->
            BackupFormat.putJson(zip, ManifestEntry, BackupFormat.manifest(ManifestApp, BuildConfig.VERSION_NAME, listOfNotNull(ContentNotes.takeIf { includeNotes }, ContentSettings.takeIf { includeSettings })))

            if (includeNotes) BackupFormat.putText(zip, NotesEntry, notesJson(notes, includeImages).put("exportedAt", System.currentTimeMillis()).toString(2))
            // The settings as the old "Settings backup" wrote them; never anything that looks like a secret (the file is plain text).
            if (includeSettings) BackupFormat.putText(zip, SettingsEntry, settings.exportJson())

            if (includeImages) {
                notes.flatMap { imageNames(it.content) }.distinct().forEach { name ->
                    val f = images.file(name)
                    if (f.exists()) {
                        zip.putNextEntry(ZipEntry("$ImagesDir$name"))
                        f.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        imageCount++
                    }
                }
            }
        }
        AppLog.i("backup", "exported ${notes.size} notes, $imageCount images, settings=$includeSettings")
        ExportResult(notes.size, imageCount)
    }

    /** `notes.json`: the notes with their labels and places, and what was deleted for good. */
    private suspend fun notesJson(notes: List<Note>, includeImages: Boolean): JSONObject {
        val placeById = dao.places().associateBy { it.id }
        val labels = dao.labels()
        val labelName = labels.associate { it.id to it.name }
        val labelsOf = dao.links().groupBy({ it.noteId }, { labelName[it.labelId] })
        val array = JSONArray()
        notes.forEach { n ->
            array.put(
                NoteSerializer.toJson(
                    n,
                    content = if (includeImages) n.content else withoutImages(n.content),
                    labelNames = labelsOf[n.id].orEmpty().filterNotNull(),
                    place = n.placeId?.let(placeById::get),
                ),
            )
        }
        return JSONObject()
            .put("app", AppId)
            .put("format", Format)
            .put("includesImages", includeImages)
            // Labels by name, so they also survive when no note uses them.
            .put("labels", JSONArray(labels.map { it.name }))
            // Chosen colours by label name (0 = automatic, left out).
            .put("labelColors", JSONObject().also { o -> labels.filter { it.color != 0 }.forEach { l -> o.put(l.name, l.color) } })
            .put("notes", array)
            // Notes deleted for good, so an old backup or another phone does not bring them back.
            .put("deleted", JSONArray(dao.deletedNotes().map { JSONObject().put("uuid", it.uuid).put("deletedAt", it.deletedAt) }))
    }

    /** Changes when a whole backup would carry something else (the pictures count by their names: a picture never changes). */
    suspend fun signature(): String = withContext(Dispatchers.IO) {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        digest.update(notesJson(dao.all(), includeImages = true).toString().toByteArray())
        // In a fixed order: Android gives the settings in whatever order it has them.
        val values = settings.exportValues()
        values.keys().asSequence().sorted().forEach { digest.update("$it=${values[it]};".toByteArray()) }
        digest.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun isEmpty(): Boolean = withContext(Dispatchers.IO) { dao.all().isEmpty() }

    // ---- Import ----

    /**
     * Looks inside the file and says what it carries, so the import can ask what to restore. Accepts the zip container,
     * old zips with only `notes.json`, and the old loose settings `.json`. Throws [NotABackupException] for anything else
     * (another app's zip included) and [TooNewException] for a newer container.
     */
    suspend fun inspect(uri: Uri): Contents = withContext(Dispatchers.IO) {
        val input = BufferedInputStream(context.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo"))
        input.use {
            var manifest: JSONObject? = null
            var hasNotes = false
            var hasSettings = false
            var notesApp = ""
            var entries = 0
            // The notes come before the pictures: a file cut short or with a damaged picture still has them.
            unlessDamaged({ hasNotes || hasSettings }) { ZipInputStream(it).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    BackupFormat.checkEntryCount(++entries)
                    when {
                        entry.isDirectory -> Unit
                        entry.name == ManifestEntry -> manifest = runCatching { JSONObject(BackupFormat.readLimited(zip).toString(Charsets.UTF_8)) }.getOrNull()
                        entry.name == NotesEntry -> {
                            hasNotes = true
                            notesApp = runCatching { JSONObject(BackupFormat.readLimited(zip).toString(Charsets.UTF_8)) }.getOrNull()?.optString("app").orEmpty()
                        }
                        entry.name == SettingsEntry -> hasSettings = PrefsBackup.looksLikeSettings(BackupFormat.readLimited(zip).toString(Charsets.UTF_8), ManifestApp)
                    }
                    zip.closeEntry()
                }
            } }
            // The manifest says whose zip it is: another app's (or no manifest at all) is not a backup of ours.
            BackupFormat.checkManifest(manifest, ManifestApp)
            if (hasNotes && !notesApp.equals(AppId, ignoreCase = true)) hasNotes = false
            if (!hasNotes && !hasSettings) throw NotABackupException()
            Contents(hasNotes, hasSettings)
        }
    }

    /** Restores what the user chose ([notes] and/or [settings]) from the file; what it does not carry is ignored. */
    suspend fun import(uri: Uri, notes: Boolean, settings: Boolean): ImportResult = withContext(Dispatchers.IO) {
        var notesJson: String? = null
        var settingsJson: String? = null
        var imageCount = 0
        val input = BufferedInputStream(context.contentResolver.openInputStream(uri) ?: error("No se pudo leer el archivo"))
        val damaged = input.use {
            var entries = 0
            unlessDamaged({ notesJson != null || settingsJson != null }) { ZipInputStream(it).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    BackupFormat.checkEntryCount(++entries)
                    when {
                        entry.isDirectory -> Unit
                        entry.name == NotesEntry -> if (notes) notesJson = BackupFormat.readLimited(zip).toString(Charsets.UTF_8)
                        entry.name == SettingsEntry -> if (settings) settingsJson = BackupFormat.readLimited(zip).toString(Charsets.UTF_8)
                        notes && entry.name.startsWith(ImagesDir) -> {
                            // Only plain file names: nothing in the archive can write outside our folder.
                            val name = entry.name.removePrefix(ImagesDir)
                            if (BackupFormat.SafeName.matches(name)) {
                                val f = images.file(name)
                                if (!f.exists()) {
                                    // However many pictures the file carries, the phone is never filled up.
                                    if (images.dir.usableSpace < MinFreeBytes) throw IOException("no room for more pictures")
                                    try {
                                        f.outputStream().use { out -> BackupFormat.copyLimited(zip, out) }
                                    } catch (e: IOException) {
                                        f.delete() // no half-written picture is left behind
                                        throw e
                                    }
                                    imageCount++
                                }
                            }
                        }
                    }
                    zip.closeEntry()
                }
            } }
        }
        var result = ImportResult(0, 0, imageCount)
        if (notes) notesJson?.let { result = importNotes(it, imageCount) }
        var settingsRestored = false
        if (settings) settingsJson?.let { settingsRestored = this@Backup.settings.importJson(it) }
        AppLog.i("backup", "imported: ${result.added} added, ${result.updated} updated, ${result.skipped} skipped, ${result.images} images, notes=${result.notesRestored}, settings=$settingsRestored")
        result.copy(settingsRestored = settingsRestored, damaged = damaged)
    }

    /** Runs [read]; true if the file turned out to be damaged after the part that matters ([enough]) was already read. */
    private inline fun unlessDamaged(enough: () -> Boolean, read: () -> Unit): Boolean = try {
        read()
        false
    } catch (e: IOException) {
        if (!enough()) throw e
        AppLog.e("backup", "damaged file: what could be read is restored", e)
        true
    }

    private suspend fun importNotes(json: String, imageCount: Int): ImportResult {
        val root = runCatching { JSONObject(json) }.getOrNull()
        if (root == null || !root.optString("app").equals(AppId, ignoreCase = true)) throw NotABackupException()

        // Labels are matched by name (case-insensitive); missing ones are created.
        root.optJSONArray("labels")?.let { names ->
            for (i in 0 until names.length()) names.optString(i).trim().takeIf { it.isNotEmpty() }?.let { dao.labelIdFor(it) }
        }
        // Colours only fill in labels that are still automatic; the phone's own choices win.
        root.optJSONObject("labelColors")?.let { colors ->
            val byName = colors.keys().asSequence().associate { it.trim().lowercase() to colors.optInt(it, 0) }
            dao.labels().filter { it.color == 0 }.forEach { l ->
                val c = byName[l.name.lowercase()] ?: 0
                if (c != 0) dao.setLabelColor(l.id, c)
            }
        }

        // Notes the backup says were deleted for good are remembered here too (only so they do not come back; nothing is deleted).
        val tombstones = HashMap<String, Long>()
        dao.deletedNotes().forEach { tombstones[it.uuid] = it.deletedAt }
        root.optJSONArray("deleted")?.let { list ->
            val fresh = ArrayList<DeletedNote>()
            for (i in 0 until list.length()) {
                val d = list.optJSONObject(i) ?: continue
                val uuid = d.optString("uuid").trim()
                val at = d.optLong("deletedAt", 0L)
                if (uuid.isNotEmpty() && at > (tombstones[uuid] ?: -1L)) {
                    tombstones[uuid] = at
                    fresh += DeletedNote(uuid, at)
                }
            }
            if (fresh.isNotEmpty()) dao.insertDeleted(fresh)
        }

        val list = root.getJSONArray("notes")
        var added = 0
        var skipped = 0
        var updated = 0
        var kept = 0
        for (i in 0 until list.length()) {
            val p = NoteSerializer.fromJson(list.getJSONObject(i))
            val note = p.note
            if (note.title.isBlank() && note.content.isBlank()) {
                skipped++
                continue
            }
            val id: Long
            val local = dao.byUuid(note.uuid)
            if (local != null) {
                // Same note: the most recently changed copy wins.
                if (note.modifiedAt <= local.modifiedAt) {
                    skipped++
                    continue
                }
                id = dao.insert(note.copy(id = local.id))
                updated++
            } else {
                // Deleted for good here after (or when) the backup's copy was last changed: it stays deleted.
                val deletedAt = tombstones[note.uuid]
                if (deletedAt != null && deletedAt >= note.modifiedAt) {
                    kept++
                    continue
                }
                id = dao.insert(note)
                added++
            }
            dao.setLabels(id, p.labels.map { dao.labelIdFor(it) })
            p.place?.let { pl ->
                val placeId = dao.placeByName(pl.name)?.id ?: dao.insertPlace(Place(name = pl.name, latitude = pl.latitude, longitude = pl.longitude))
                dao.setPlace(id, placeId, pl.leave)
            }
            // The label and place calls above stamp "now"; the note keeps the time it had in the backup.
            dao.setModified(id, note.modifiedAt, note.flagsAt)
        }
        return ImportResult(added, skipped, imageCount, updated, kept, notesRestored = true)
    }

    private companion object {
        /** The app's name inside the old `notes.json` ("Cenotes") and in the manifest and settings file ("cenotes"); compared ignoring case. */
        const val AppId = "Cenotes"
        const val ManifestApp = "cenotes"
        const val ManifestEntry = BackupFormat.MANIFEST
        const val NotesEntry = "notes.json"
        const val SettingsEntry = BackupFormat.SETTINGS
        const val ImagesDir = "images/"
        /** Room that is always left on the phone when a backup brings pictures. */
        private const val MinFreeBytes = 300L * 1024 * 1024
        const val ContentNotes = "notes"
        const val ContentSettings = "settings"
        /** 1 = notes only (0.7); 2 = + labels and archive (0.8); 3 = + label colours (0.9); 4 = + note colour and creation date (0.12); 5 = + reminders (0.13); 6 = + protected notes (0.14); 7 = + order by hand (0.16); 8 = + reminders at a place (0.17); 9 = + uuid and modifiedAt per note and notes deleted for good (next version). Only 9 is imported. The Trash and the history of each note are not exported. */
        const val Format = 9
    }
}
