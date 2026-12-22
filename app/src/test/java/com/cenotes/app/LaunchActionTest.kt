package com.cenotes.app

import android.content.Intent
import android.net.Uri
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What Cenotes opens with: shortcuts, widgets, reminders and things shared from other apps. */
@RunWith(RobolectricTestRunner::class)
class LaunchActionTest {
    private fun send(text: String? = null, subject: String? = null, type: String = "text/plain") = Intent(Intent.ACTION_SEND).setType(type)
        .putExtra(Intent.EXTRA_TEXT, text).putExtra(Intent.EXTRA_SUBJECT, subject)

    @Test fun shortcutsAndWidgets() {
        assertEquals(LaunchAction.NewNote(), LaunchAction.from(Intent(LaunchAction.ACTION_NEW_NOTE)))
        assertEquals(LaunchAction.NewNote("- [ ] "), LaunchAction.from(Intent(LaunchAction.ACTION_NEW_LIST)))
        assertEquals(LaunchAction.Search, LaunchAction.from(Intent(LaunchAction.ACTION_SEARCH)))
        // A widget says it in an extra.
        assertEquals(LaunchAction.Search, LaunchAction.from(Intent(Intent.ACTION_VIEW).putExtra(LaunchAction.EXTRA_ACTION, LaunchAction.ACTION_SEARCH)))
        assertEquals(LaunchAction.OpenNote(7), LaunchAction.from(Intent(LaunchAction.ACTION_OPEN_NOTE).putExtra(LaunchAction.EXTRA_NOTE_ID, 7L)))
        assertNull(LaunchAction.from(Intent(LaunchAction.ACTION_OPEN_NOTE)))
        assertNull(LaunchAction.from(Intent(Intent.ACTION_MAIN)))
        assertNull(LaunchAction.from(null))
    }

    @Test fun aSharedText() {
        assertEquals(LaunchAction.Shared("Título", "https://a.es", emptyList()), LaunchAction.from(send(" https://a.es\n", "Título")))
        assertEquals("not twice the same", LaunchAction.Shared("", "igual", emptyList()), LaunchAction.from(send("igual", "igual")))
        assertNull(LaunchAction.from(send(" ", "")))
        assertNull(LaunchAction.from(Intent(Intent.ACTION_SEND)))
    }

    @Test fun sharedPictures() {
        val pictures = (1..12).map { Uri.parse("content://fotos/$it") }
        assertEquals(LaunchAction.Shared("", "", pictures.take(1)), LaunchAction.from(send(type = "image/jpeg").putExtra(Intent.EXTRA_STREAM, pictures[0])))
        val many = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(pictures))
        assertEquals(LaunchAction.Shared("", "", pictures.take(10)), LaunchAction.from(many))
        assertNull("a file that is no picture", LaunchAction.from(send(type = "application/pdf").putExtra(Intent.EXTRA_STREAM, pictures[0])))
    }
}
