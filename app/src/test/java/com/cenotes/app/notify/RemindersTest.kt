package com.cenotes.app.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import com.cenotes.app.CenotesApp
import com.cenotes.app.R
import com.cenotes.app.data.Note
import com.cenotes.app.data.Repeat
import kotlinx.coroutines.runBlocking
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
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Reminders are shown once, at their time, and never tell what a protected note says. */
@RunWith(RobolectricTestRunner::class)
@Config(application = CenotesApp::class)
class RemindersTest {
    private val app = ApplicationProvider.getApplicationContext<CenotesApp>()
    private val dao get() = app.database.noteDao()
    private val shown get() = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
    private val alarm get() = shadowOf(app.getSystemService(AlarmManager::class.java)).nextScheduledAlarm
    private val past = System.currentTimeMillis() - 60_000
    private val hour = 60 * 60 * 1000L

    @Before fun allow() = shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
    @After fun close() = app.database.close()

    private fun Notification.title() = extras.getCharSequence(Notification.EXTRA_TITLE).toString()
    private fun Notification.body() = extras.getCharSequence(Notification.EXTRA_TEXT).toString()

    @Test fun aReminderIsShownOnceAndTheNextOneIsSet() = runBlocking {
        val now = dao.insert(Note(title = "Ahora", content = "- [ ] **pan**", reminderAt = past))
        val later = dao.insert(Note(title = "Luego", content = "", reminderAt = past + 3 * hour))
        dao.insert(Note(title = "Papelera", content = "", reminderAt = past, trashedAt = 1))
        Reminders.fire(app)
        assertEquals(listOf("Ahora" to "☐ pan"), shown.map { it.title() to it.body() })
        assertNull(dao.get(now)!!.reminderAt)
        assertEquals(past + 3 * hour, alarm!!.triggerAtMs)
        Reminders.fire(app)
        assertEquals("not again", 1, shown.size)
        // Without that one there is nothing to wake up for.
        dao.setReminder(later, null, 0)
        Reminders.schedule(app)
        assertNull(alarm)
    }

    @Test fun aRepeatingOneMovesOn() = runBlocking {
        val id = dao.insert(Note(title = "Cada día", content = "", reminderAt = past, reminderRepeat = Repeat.DAILY.ordinal))
        Reminders.fire(app)
        val note = dao.get(id)!!
        assertEquals(Repeat.DAILY.next(past), note.reminderAt)
        assertEquals(Repeat.DAILY.ordinal, note.reminderRepeat)
        assertEquals("only \"Done\": it comes back by itself", 1, shown.single().actions.size)
    }

    @Test fun aProtectedNoteSaysNothing() = runBlocking {
        dao.insert(Note(title = "Médico", content = "resultado", reminderAt = past, locked = true))
        Reminders.fire(app)
        val n = shown.single()
        assertEquals(app.getString(R.string.locked_note), n.title())
        assertFalse(n.extras.keySet().any { k -> @Suppress("DEPRECATION") n.extras.get(k).toString().let { "Médico" in it || "resultado" in it } })
    }

    @Test fun withoutPermissionItWaits() = runBlocking {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val id = dao.insert(Note(title = "Espera", content = "", reminderAt = past))
        Reminders.fire(app)
        assertEquals(0, shown.size)
        assertEquals(past, dao.get(id)!!.reminderAt)
        assertNull("nothing to wake up for either", alarm)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        Reminders.schedule(app)
        assertNotNull("now it goes off at once", alarm)
        Reminders.fire(app)
        assertEquals(listOf("Espera"), shown.map { it.title() })
    }

    @Test fun inAnHour() = runBlocking {
        val id = dao.insert(Note(title = "", content = "primera\nsegunda", reminderAt = past))
        Reminders.fire(app)
        assertEquals("the first line is the title", "primera" to "segunda", shown.single().let { it.title() to it.body() })
        assertEquals(2, shown.single().actions.size)
        Reminders.snooze(app, id)
        assertEquals("the notification goes", 0, shown.size)
        val at = dao.get(id)!!.reminderAt!!
        assertTrue(at - System.currentTimeMillis() in hour - 10_000..hour)
        assertEquals(at, alarm!!.triggerAtMs)
    }
}
