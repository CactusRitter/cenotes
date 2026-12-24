package com.cenotes.app.share

import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.ce.kit.share.Secrets
import com.cenotes.app.data.Draft
import com.cenotes.app.data.EditSession
import com.cenotes.app.data.ImageStore
import com.cenotes.app.data.Note
import com.cenotes.app.data.NoteKeeper
import com.cenotes.app.data.NotesDatabase
import com.cenotes.app.data.Place
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Several devices that write the same notes, against a small copy of the server (the real one has its own test in Ce/sync-worker). */
@RunWith(RobolectricTestRunner::class)
class ShareTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val server = MockWebServer()
    private val blobs = ConcurrentHashMap<String, Pair<String, ByteArray>>()
    @Volatile private var there = false
    @Volatile private var down = false
    private var tags = 0
    private val devices = ArrayList<Device>()

    private inner class Device(val name: String) {
        val home = File(context.cacheDir, "$name-${System.nanoTime()}").apply { mkdirs() }
        val db = Room.inMemoryDatabaseBuilder(context, NotesDatabase::class.java).allowMainThreadQueries().build()
        val dao = db.noteDao()
        val images = ImageStore(object : ContextWrapper(context) { override fun getFilesDir() = home })
        val share = Share(
            context, dao, images, OkHttpClient(), server.url("/").toString().trimEnd('/'), "word",
            ShareDevice(name, home, home, object : Secrets {
                val kept = HashMap<String, String>()
                override fun load(name: String) = kept[name]
                override fun save(name: String, value: String) { kept[name] = value }
                override fun clear(name: String) { kept.remove(name) }
            }),
            prefsName = home.name, plan = {},
        )
        init { devices += this }

        /** Clocks far apart, so that what counts as later is never a matter of milliseconds. */
        suspend fun write(uuid: String, text: String, at: Long) = dao.byUuid(uuid).let { n ->
            if (n == null) dao.insert(Note(title = uuid, content = text, uuid = uuid, updatedAt = at, modifiedAt = at, createdAt = 1, position = 1))
            else { dao.insert(n.copy(content = text, updatedAt = at)); dao.setModified(n.id, maxOf(at, n.modifiedAt), n.flagsAt); n.id }
        }
        suspend fun flag(uuid: String, at: Long, change: (Note) -> Note) { val n = dao.byUuid(uuid)!!; dao.insert(change(n)); dao.setModified(n.id, maxOf(at, n.modifiedAt), at) }
        suspend fun note(uuid: String) = dao.byUuid(uuid)
        suspend fun texts() = dao.all().associate { it.uuid to it.content }
        suspend fun labels(uuid: String) = dao.labels().associate { it.id to it.name }.let { names -> dao.labelIdsOf(note(uuid)!!.id).map(names::get).toSet() }
        suspend fun sync() = assertTrue("$name: ${share.state.value.problem}", share.sync() && share.state.value.problem == null)
    }

    @Before fun start() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (down) return MockResponse().setResponseCode(500)
                val name = request.requestUrl!!.pathSegments.getOrNull(2)
                if (request.method == "PUT" && name == null) { there = true; return MockResponse().setResponseCode(201) }
                if (!there) return MockResponse().setResponseCode(404)
                return when (request.method to (name != null)) {
                    "GET" to false -> MockResponse().setBody(JSONObject(blobs.mapValues { it.value.first }).toString())
                    "DELETE" to false -> { there = false; blobs.clear(); MockResponse().setResponseCode(204) }
                    "GET" to true -> blobs[name]?.let { MockResponse().setBody(Buffer().write(it.second)) } ?: MockResponse().setResponseCode(410)
                    "PUT" to true -> { val tag = "t${++tags}"; blobs[name!!] = tag to request.body.readByteArray(); MockResponse().setBody("{\"tag\":\"$tag\"}") }
                    else -> { blobs.remove(name); MockResponse().setResponseCode(204) }
                }
            }
        }
        server.start()
    }

    @After fun end() { devices.forEach { it.db.close() }; server.shutdown() }

    private suspend fun two(before: suspend (Device, Device) -> Unit = { _, _ -> }): Pair<Device, Device> {
        val a = Device("a"); val b = Device("b")
        before(a, b)
        a.share.start()
        assertTrue(b.share.join(a.share.code()!!))
        a.sync()
        return a to b
    }

    @Test fun joiningPutsBothTogether() = runBlocking {
        val (a, b) = two { a, b ->
            a.write("one", "from a\n![](p.jpg)", 10); a.images.file("p.jpg").writeText("picture")
            b.write("two", "from b", 20)
            // The same note, copied to each on its own: not twice.
            a.write("same-a", "x", 5); a.dao.insert(a.note("same-a")!!.copy(title = "Same"))
            b.write("same-b", "x", 5); b.dao.insert(b.note("same-b")!!.copy(title = "Same"))
            // One deleted for good on a before they met, still on b: to the Trash, not away.
            a.dao.insertDeleted(listOf(com.cenotes.app.data.DeletedNote("old", 100))); b.write("old", "still here", 50)
        }
        assertEquals(mapOf("one" to "from a\n![](p.jpg)", "two" to "from b", "same-a" to "x"), a.texts())
        assertEquals(a.texts(), b.texts())
        assertEquals("picture", b.images.file("p.jpg").readText())
        assertNotNull(b.note("old")!!.trashedAt)
        assertEquals("still here", a.note("old")!!.content)
        assertEquals(listOf("b"), a.share.state.value.others)
        assertEquals(listOf("a"), b.share.state.value.others)
        assertFalse("nothing readable on the server", blobs.values.any { String(it.second, Charsets.ISO_8859_1).contains("from") })
        val before = tags
        repeat(3) { a.sync(); b.sync() }
        assertEquals("nothing goes back and forth once both are the same", before, tags)
    }

    /** Old copies of the same notes on the one that joins, and some deleted there: the other loses nothing, and the later text wins. */
    @Test fun theOneThatJoinsDeletesNothingOnTheOthers() = runBlocking {
        val (a, b) = two { a, b ->
            for (n in listOf("kept", "edited", "newer")) { a.write(n, "old", 10); b.write(n, "old", 10) }
            b.dao.deleteNotes(listOf(b.note("kept")!!.id))
            a.write("edited", "latest, on a", 500); b.write("edited", "older, on b", 300)
            b.write("newer", "latest, on b", 900)
        }
        b.sync(); a.sync()
        assertEquals(mapOf("kept" to "old", "edited" to "latest, on a", "newer" to "latest, on b"), a.texts())
        assertEquals(a.texts(), b.texts())
        assertEquals(listOf("older, on b"), b.dao.versionsOf(b.note("edited")!!.id).map { it.content })
    }

    @Test fun theTextOfOneAndThePinOfTheOtherAreBothKept() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "first", 10) }
        a.flag("n", 1000) { it.copy(pinned = true, color = 7) }
        b.write("n", "second", 2000)
        a.sync(); b.sync(); a.sync()
        for (d in listOf(a, b)) d.note("n")!!.let { assertEquals(listOf("second", true, 7), listOf(it.content, it.pinned, it.color)) }
        assertEquals("nothing was lost, so nothing in the history", 0, a.dao.versionCount() + b.dao.versionCount())
    }

    @Test fun writtenOnBothAtOnceTheOtherTextIsInTheHistory() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "first", 10) }
        a.write("n", "in a", 100); b.write("n", "in b", 200)
        a.sync(); b.sync(); a.sync(); b.sync()
        assertEquals("in b", a.note("n")!!.content); assertEquals("in b", b.note("n")!!.content)
        assertEquals(listOf("in a"), b.dao.versionsOf(b.note("n")!!.id).map { it.content })
        // One after the other, each having seen the last: that is no clash.
        a.write("n", "then a", 300); a.sync(); b.sync(); b.write("n", "then b", 400); b.sync(); a.sync()
        assertEquals("then b", a.note("n")!!.content)
        assertEquals(1, a.dao.versionCount() + b.dao.versionCount())
    }

    @Test fun deletingLabelsPlacesAndRemindersFollow() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "x", 10); a.write("away", "x", 10) }
        val soon = System.currentTimeMillis() + 3_600_000
        val id = a.note("n")!!.id
        val label = a.dao.labelIdFor("Casa"); a.dao.setLabelColor(label, 5); a.dao.setLabels(id, listOf(label))
        a.dao.setPlace(id, a.dao.insertPlace(Place(name = "Súper", latitude = 1.0, longitude = 2.0)), true)
        a.dao.update(a.dao.get(id)!!.copy(reminderAt = soon))
        a.sync(); b.sync()
        assertEquals(setOf("Casa"), b.labels("n")); assertEquals(5, b.dao.labels().single().color)
        assertEquals(soon, b.note("n")!!.reminderAt); assertTrue(b.note("n")!!.placeLeave)
        assertEquals("Súper", b.dao.places().single().name)

        // It goes off on one: that is no change of the note, and the other goes off by itself.
        a.dao.setReminder(id, null, 0); a.sync(); b.sync(); a.sync()
        assertEquals(soon, b.note("n")!!.reminderAt); assertNull(a.note("n")!!.reminderAt)

        b.dao.renameLabel(b.dao.labels().single().id, "Hogar"); b.sync(); a.sync()
        assertEquals(setOf("Hogar"), a.labels("n")); assertEquals(listOf("Hogar" to 5), a.dao.labels().map { it.name to it.color })
        a.dao.deleteLabel(a.dao.labels().single().id); a.sync(); b.sync(); a.sync()
        assertTrue(b.dao.labels().isEmpty() && a.dao.labels().isEmpty() && b.labels("n").isEmpty())

        a.dao.setTrashed(listOf(a.note("away")!!.id), System.currentTimeMillis()); a.sync(); b.sync()
        assertNotNull(b.note("away")!!.trashedAt)
        b.dao.deleteNotes(b.dao.trashIds()); b.sync(); a.sync(); b.sync()
        assertNull(a.note("away")); assertNull(b.note("away"))
    }

    @Test fun whatWasWrittenAfterADeletionElsewhereStays() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "x", 10); a.write("m", "x", 10) }
        a.dao.deleteNotes(listOf(a.note("n")!!.id))
        b.write("n", "changed meanwhile", 5000)
        a.dao.setTrashed(listOf(a.note("m")!!.id), 3000); a.dao.setModified(a.note("m")!!.id, 3000)
        b.write("m", "still wanted", 5000)
        a.sync(); b.sync(); a.sync()
        assertEquals(mapOf("n" to "changed meanwhile", "m" to "still wanted"), a.texts())
        assertEquals(a.texts(), b.texts())
    }

    @Test fun aNoteOpenHereAndChangedThereIsPutTogetherOnSaving() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "first", 10) }
        val open = b.note("n")!!
        val session = EditSession("n", base = open)
        a.write("n", "from a", 1000); a.sync(); b.sync()
        NoteKeeper(b.dao).save(session, Draft(open.title, open.content + " and b"), closing = true)
        b.sync(); a.sync()
        assertEquals("first and b", a.note("n")!!.content)
        assertEquals(listOf("from a"), b.dao.versionsOf(open.id).map { it.content })
    }

    @Test fun picturesNobodyShowsLeaveTheServerAndOneStillShownComesBack() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "![](p.jpg)", 10); a.images.file("p.jpg").writeText("picture") }
        val withPicture = blobs.size
        b.write("n", "without", 100); b.sync(); a.sync(); b.sync()
        assertEquals(withPicture - 1, blobs.size)
        a.write("n", "![](p.jpg)", 200); a.sync(); b.images.file("p.jpg").delete(); b.sync()
        assertEquals(withPicture, blobs.size); assertTrue(b.images.file("p.jpg").exists())
    }

    @Test fun withoutConnectionNothingIsLostAndLeavingKeepsTheNotes() = runBlocking {
        val (a, b) = two { a, _ -> a.write("n", "x", 10) }
        down = true
        a.write("n", "offline", 100)
        assertFalse(a.share.sync()); assertEquals(ShareProblem.CONNECTION, a.share.state.value.problem)
        a.share.leave(); assertTrue("it cannot leave without saying so", a.share.state.value.on)
        down = false
        a.sync(); b.sync(); assertEquals("offline", b.note("n")!!.content)
        assertFalse(a.share.join("cenotes:1:nonsense"))

        a.write("n", "last word", 200); a.share.leave()
        assertFalse(a.share.state.value.on); assertEquals(1, a.dao.all().size); assertNull(a.share.code())
        b.sync(); assertEquals("what it left before going still arrives", "last word", b.note("n")!!.content)
        assertEquals(emptyList<String>(), b.share.state.value.others)
        // Another one can still come in, and reads what is there.
        val c = Device("c"); assertTrue(c.share.join(b.share.code()!!)); assertEquals(b.texts(), c.texts())
        c.share.leave(); assertTrue(there)
        b.sync(); b.share.leave(); assertFalse("the last one empties the box", there)
        assertEquals(1, b.dao.all().size)
    }

    /** Three devices doing all sorts of things in any order, some for long without connection: in the end they are the same. */
    @Test fun whateverTheOrderAllEndUpTheSame() = runBlocking {
        for (seed in 1..12) {
            blobs.clear(); there = false
            val random = Random(seed)
            val all = listOf(Device("a$seed"), Device("b$seed"), Device("c$seed"))
            all[0].write("n0", "start", 1); all[1].write("n1", "start", 2)
            all[0].share.start(); all.drop(1).forEach { assertTrue(it.share.join(all[0].share.code()!!)) }
            var clock = 1_000L
            repeat(60) { step ->
                val d = all.random(random); val uuid = "n${random.nextInt(5)}"; clock += 10
                val n = d.note(uuid)
                when (random.nextInt(9)) {
                    0, 1 -> if (n?.trashedAt == null) d.write(uuid, "text $step", clock)
                    2 -> n?.let { d.flag(uuid, clock) { x -> x.copy(pinned = !x.pinned, position = clock) } }
                    3 -> n?.let { d.dao.setLabels(it.id, listOf(d.dao.labelIdFor("l${random.nextInt(3)}"))); d.dao.setModified(it.id, maxOf(clock, it.modifiedAt), clock) }
                    4 -> n?.let { d.flag(uuid, clock) { x -> x.copy(trashedAt = if (x.trashedAt == null) clock else null) } }
                    5 -> if (n?.trashedAt != null) d.dao.deleteNotes(listOf(n.id))
                    else -> d.sync()
                }
            }
            repeat(2) { all.forEach { it.sync() } }
            suspend fun seen(d: Device) = d.dao.everything().sortedBy { it.uuid }.map { listOf(it.uuid, it.content, it.pinned, it.trashedAt, it.position, d.labels(it.uuid)) }
            assertEquals("seed $seed", seen(all[0]), seen(all[1])); assertEquals("seed $seed", seen(all[0]), seen(all[2]))
            val before = tags
            all.forEach { it.sync() }
            assertEquals("seed $seed: quiet at the end", before, tags)
        }
    }
}
