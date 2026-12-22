package com.cenotes.app.ui

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.UnderlineSpan
import com.cenotes.app.ui.markdown.MdBlock
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What goes into the PDF of a note. (Drawing the pages needs a real Android: tried in the emulator.) */
@RunWith(RobolectricTestRunner::class)
class PdfExportTest {
    private inline fun <reified T> Spanned.of() = getSpans(0, length, T::class.java).map { subSequence(getSpanStart(it), getSpanEnd(it)).toString() }

    @Test fun marksBecomeStyles() {
        val line = printed("Salida el **viernes *muy* pronto**, ~~no~~ `ls` y [mapa](https://a.es)")
        assertEquals("Salida el viernes muy pronto, no ls y mapa", line.toString())
        assertEquals(listOf("viernes muy pronto", "muy"), line.of<StyleSpan>().sortedByDescending { it.length })
        assertEquals(setOf(Typeface.BOLD, Typeface.ITALIC), line.getSpans(0, line.length, StyleSpan::class.java).map { it.style }.toSet())
        assertEquals(listOf("no"), line.of<StrikethroughSpan>())
        assertEquals(listOf("mapa"), line.of<UnderlineSpan>())
    }

    @Test fun nothingStaysHiddenOnPaper() {
        val blocks = pdfBlocks("<details>\n<summary>caja</summary>\n\n- [x] dentro\n\n</details>\n![small](a.jpg)")
        assertEquals(listOf(MdBlock.Toggle("caja", collapsed = false), MdBlock.Task(true, "dentro", 0, 3), MdBlock.Image("a.jpg", small = true)), blocks.filter { it != MdBlock.Blank })
    }
}
