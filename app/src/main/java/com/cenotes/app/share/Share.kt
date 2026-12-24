package com.cenotes.app.share

import android.content.Context
import com.ce.kit.log.AppLog
import com.ce.kit.net.Box
import com.ce.kit.net.BoxGoneException
import com.ce.kit.net.BoxKey
import com.ce.kit.share.PhoneSecrets
import com.ce.kit.share.Secrets
import com.cenotes.app.data.ImageStore
import com.cenotes.app.data.NoteDao
import com.cenotes.app.ui.markdown.imageNames
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.json.JSONObject

enum class ShareProblem { CONNECTION, GONE, KEY }

/** [lastAt]: when it was last up to date with the others; [others]: the names of the other devices. */
data class ShareState(val on: Boolean = false, val busy: Boolean = false, val lastAt: Long = 0, val others: List<String> = emptyList(), val problem: ShareProblem? = null)

/** What is particular to one device, apart from its notes. */
class ShareDevice(val name: String, val files: File, val cache: File, val keys: Secrets)

/**
 * The same notes on every device of the person, and all of them write. The box on the server has one lane for each device,
 * with all its notes ([Lane]), and the pictures, which never change once made. A device only ever writes its own lane and
 * puts the others' together with what it has ([Merger]), so nobody writes over anybody.
 */
class Share(
    context: Context, private val dao: NoteDao, private val images: ImageStore, private val http: OkHttpClient, private val base: String, private val appKey: String,
    private val device: ShareDevice = ShareDevice(com.ce.kit.share.deviceName(context), context.filesDir, context.cacheDir, PhoneSecrets(context, "cenotes_share", "share_key")),
    prefsName: String = "share",
    /** Alarms, widgets and the like, after notes came from another device. */
    private val arrived: suspend () -> Unit = {},
    private val plan: (Boolean) -> Unit = { ShareWorker.plan(context, it) },
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
    private val remembered = File(device.files, "share-memory.json")
    private val _state = MutableStateFlow(told())
    val state: StateFlow<ShareState> = _state
    private val _changed = MutableSharedFlow<Set<Long>>(extraBufferCapacity = 8)
    /** The notes that another device has just changed here. */
    val changed: SharedFlow<Set<Long>> = _changed
    private val one = Mutex()

    /** False in a build without the server's address. */
    val possible: Boolean get() = base.isNotEmpty() && appKey.isNotEmpty()

    private fun told() = ShareState(prefs.getBoolean(ON, false), lastAt = prefs.getLong(LAST, 0), others = (0 until LANES).mapNotNull { prefs.getString(WHO + it, null) })

    private fun key(): BoxKey? = device.keys.load(KEY)?.let { BoxKey.of(it, APP) }
    private fun box(key: BoxKey) = Box(http, base, appKey, key, key.write)

    /** What another device scans to join. */
    suspend fun code(): String? = withContext(Dispatchers.IO) { key()?.code(APP) }

    /** The first device: makes the box and leaves its notes in it. */
    suspend fun start() {
        one.withLock {
            if (state.value.on) return@withLock
            working { BoxKey.new().let { key -> box(key).create(); begin(key) } }
        }
        go()
    }

    /** Joins the devices of the one that showed [code]. The notes of both are put together. False if [code] is not one of ours. */
    suspend fun join(code: String): Boolean {
        val key = BoxKey.of(code, APP) ?: return false
        one.withLock {
            if (state.value.on) return@withLock
            working { box(key).list(); dao.forgetDeleted(); begin(key) }
        }
        go()
        return true
    }

    private suspend fun go() { if (state.value.on) { sync(); plan(true) } }

    private fun begin(key: BoxKey) {
        remembered.delete()
        device.keys.save(KEY, key.code(APP))
        prefs.edit().clear().putBoolean(ON, true).commit()
    }

    /** This device goes on by itself, with all its notes. The last one to go empties the box. */
    suspend fun leave() = one.withLock {
        val key = withContext(Dispatchers.IO) { key() }
        var done = false
        working {
            if (key != null) try {
                val box = box(key)
                exchange(box, key, leaving = true)
                val there = box.list()
                val alone = (0 until LANES).none { i -> i != prefs.getInt(LANE, -1) && key.name(LANE_NAME + i) in there && prefs.contains(WHO + i) }
                if (alone) box.erase()
            } catch (_: BoxGoneException) { }
            done = true
        }
        if (!done) return@withLock
        device.keys.clear(KEY)
        prefs.edit().clear().commit()
        remembered.delete()
        plan(false)
        _state.value = told()
    }

    /** Brings what the others changed and leaves what changed here. Returns false when it should be tried again later. */
    suspend fun sync(): Boolean = one.withLock {
        if (!state.value.on) return@withLock true
        working {
            val key = key() ?: throw NoKey()
            exchange(box(key), key, leaving = false)
            prefs.edit().putLong(LAST, System.currentTimeMillis()).commit()
        }
        state.value.problem != ShareProblem.CONNECTION
    }

    private suspend fun exchange(box: Box, key: BoxKey, leaving: Boolean) {
        val there = box.list()
        val memory = memory()
        val merger = Merger(dao, memory)
        var newer = false

        var mine = prefs.getInt(LANE, -1)
        // Somebody else took the same lane at the same moment: this device moves to another.
        if (mine >= 0 && there[key.name(LANE_NAME + mine)].let { it != null && it != prefs.getString(MY_TAG, null) }) {
            mine = -1
            prefs.edit().remove(LANE).remove(MY_PRINT).commit()
        }
        for (i in 0 until LANES) {
            val tag = there[key.name(LANE_NAME + i)]
            if (i == mine || tag == null || tag == prefs.getString(LANE_TAG + i, null)) continue
            val o = JSONObject(box.get(LANE_NAME + i).toString(Charsets.UTF_8))
            if (o.optInt("format") > Lane.FORMAT) { newer = true; continue }
            val lane = Lane.of(o)
            // The pictures first: the note does not show up with a hole in it.
            bringImages(lane.notes.flatMapTo(HashSet()) { imageNames(it.note.content) }, there, box, key)
            merger.take(lane, joining = !prefs.getBoolean(JOINED, false))
            // What was put together is known to be so before the lane counts as read: closed halfway, it is done again.
            remember(memory)
            prefs.edit().putString(LANE_TAG + i, tag).apply { if (o.optBoolean("left")) remove(WHO + i) else putString(WHO + i, o.optString("device")) }.commit()
        }

        dao.atOnce { merger.noteLabels() }
        val everything = dao.everything()
        val lane = Lane.write(dao, memory).put("device", device.name).put("left", leaving)
        val used = everything.flatMapTo(HashSet()) { imageNames(it.content) }
        bringImages(used, there, box, key)
        used.filter { key.name(IMAGE + it) !in there }.map(images::file).filter { it.exists() }.forEach { file ->
            if (file.length() > MAX_IMAGE) AppLog.i("share", "a picture is too big to send") else box.put(IMAGE + file.name, file.readBytes())
        }
        val text = lane.toString().toByteArray()
        val print = MessageDigest.getInstance("SHA-256").digest(text).joinToString("") { "%02x".format(it) }
        if (mine < 0 || print != prefs.getString(MY_PRINT, null) || key.name(LANE_NAME + mine) !in there) {
            if (mine < 0) mine = (0 until LANES).filter { key.name(LANE_NAME + it) !in there }.randomOrNull()
                // Every lane was used some time: the one of a device that left, already read here, serves again.
                ?: (0 until LANES).filter { !prefs.contains(WHO + it) }.randomOrNull() ?: throw IOException("every lane is taken")
            val tag = box.put(LANE_NAME + mine, text)
            prefs.edit().putInt(LANE, mine).putString(MY_PRINT, print).putString(MY_TAG, tag).commit()
        }
        everything.forEach { memory.texts[it.uuid] = maxOf(it.updatedAt, memory.texts[it.uuid] ?: 0) }
        remember(memory)
        prefs.edit().putBoolean(JOINED, true).commit()

        // Pictures no note shows any more. One that another device had just sent is sent again by it: it still has the file.
        if (!newer) {
            val keep = used.mapTo(HashSet()) { key.name(IMAGE + it) } + (0 until LANES).map { key.name(LANE_NAME + it) }
            there.keys.filter { it !in keep }.forEach { box.remove(it) }
        }
        if (merger.changed.isNotEmpty()) {
            AppLog.i("share", "${merger.changed.size} notes came from another device")
            _changed.tryEmit(merger.changed.toSet())
            arrived()
        }
    }

    private suspend fun bringImages(names: Set<String>, there: Map<String, String>, box: Box, key: BoxKey) {
        names.forEach { name ->
            val file = images.file(name)
            // A name that is not a plain one leads nowhere ([ImageStore.file]).
            if (file.name != name || file.exists() || key.name(IMAGE + name) !in there || images.dir.usableSpace < MIN_FREE) return@forEach
            val half = File(device.cache, "coming-$name")
            half.writeBytes(box.get(IMAGE + name))
            if (!half.renameTo(file)) { half.copyTo(file, overwrite = true); half.delete() }
        }
    }

    private fun memory(): Memory = try {
        Memory.of(JSONObject(remembered.readText()))
    } catch (_: java.io.FileNotFoundException) {
        Memory()
    } catch (e: org.json.JSONException) {
        AppLog.e("share", "the memory of the last time is damaged", e)
        Memory()
    }

    private fun remember(memory: Memory) {
        // Whole or not at all: closed halfway, the one from before is still there.
        val half = File(device.files, "share-memory.new")
        half.outputStream().use { it.write(memory.toJson().toString().toByteArray()); it.fd.sync() }
        Files.move(half.toPath(), remembered.toPath(), StandardCopyOption.REPLACE_EXISTING)
    }

    private class NoKey : IOException("the key of the box is not on this device")

    private suspend fun working(block: suspend () -> Unit) {
        _state.value = _state.value.copy(busy = true, problem = null)
        var problem: ShareProblem? = null
        try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e("share", "could not be done", e)
            problem = when (e) { is BoxGoneException -> ShareProblem.GONE; is NoKey -> ShareProblem.KEY; else -> ShareProblem.CONNECTION }
        } finally {
            _state.value = told().copy(problem = problem)
        }
    }

    private companion object {
        const val APP = "cenotes"
        const val LANES = 20
        const val MAX_IMAGE = 19_000_000L
        const val MIN_FREE = 300L * 1024 * 1024
        const val LANE_NAME = "lane/"
        const val IMAGE = "image/"
        const val KEY = "key"
        const val ON = "on"
        const val JOINED = "joined"
        const val LAST = "last"
        const val LANE = "lane"
        const val MY_TAG = "my_tag"
        const val MY_PRINT = "my_print"
        const val LANE_TAG = "lane_tag_"
        const val WHO = "who_"
    }
}
