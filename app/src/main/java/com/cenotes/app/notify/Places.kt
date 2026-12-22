package com.cenotes.app.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.ce.kit.places.Fence
import com.ce.kit.places.Geofences
import com.cenotes.app.CenotesApp
import kotlinx.coroutines.launch


// Reminders at a place: a note can remind you on arriving at a saved place, or on leaving it (CeKit's `places`); the
// note is then shown like a reminder at a time, and the place reminder is done (like Google Keep's).

object Places {
    private const val PREFIX = "note-"

    /** Watches the places of every note that reminds at one (and nothing else). Call after any change. */
    suspend fun sync(context: Context) {
        val dao = (context.applicationContext as CenotesApp).database.noteDao()
        val places = dao.places().associateBy { it.id }
        val fences = dao.placeReminders().mapNotNull { note ->
            places[note.placeId]?.let { Fence(PREFIX + note.id, it.latitude, it.longitude, note.placeLeave) }
        }
        Geofences.watch(context, PlaceReceiver::class.java, fences)
    }

    /** A place was crossed: the notes that remind there are shown, and their place reminders are done. */
    suspend fun fire(context: Context, intent: Intent) {
        val crossing = Geofences.crossing(context, PlaceReceiver::class.java, intent) ?: return
        val app = context.applicationContext as CenotesApp
        val dao = app.database.noteDao()
        for (fence in crossing.ids) {
            val id = fence.removePrefix(PREFIX).toLongOrNull() ?: continue
            val note = dao.get(id) ?: continue
            if (note.placeId == null || note.placeLeave != crossing.leaving || note.trashedAt != null) continue
            if (!Reminders.allowed(context)) continue // not shown, so not done either
            Reminders.show(context, note, snooze = false)
            dao.setPlace(id, null, false)
        }
        sync(context)
        com.cenotes.app.ExternalViews.refresh(app)
    }
}

class PlaceReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as CenotesApp
        val result = goAsync()
        app.appScope.launch {
            try {
                Places.fire(context, intent)
            } finally {
                result.finish()
            }
        }
    }
}
