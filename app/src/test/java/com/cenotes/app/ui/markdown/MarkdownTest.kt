package com.cenotes.app.ui.markdown

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** The note outside the editor (cards, widgets, sharing) and the bold, italic… of a line. */
class MarkdownTest {
    @Test fun plainTextHasNoMarks() {
        val note = "# Título\n**negrita** y _cursiva_ y `código` y [enlace](https://a.es)\n- [ ] pan\n  - [x] *integral*\n- punto\n3) tres\n> cita\n---\n![small](a.jpg)\n" +
            "<details>\n<summary>caja</summary>\n\noculto\n\n</details>\nfin"
        assertEquals(
            "Título\nnegrita y cursiva y código y enlace\n☐ pan\n  ☑ integral\n• punto\n3) tres\ncita\n▸ caja\nfin",
            markdownToPlainText(note),
        )
    }

    @Test fun sharedTextKeepsTheCheckboxesAndNotThePictures() {
        val note = "- [ ] pan\n  - [x] integral <!--fold-->\n![](a.jpg)\n<details open>\n<summary>caja</summary>\n\ndentro\n\n</details>"
        assertEquals("☐ pan\n  ☑ integral\n▸ caja\n\ndentro\n", markdownToShareText(note))
    }

    @Test fun checkboxesInsideCodeAreNoCheckboxes() {
        val note = "- [ ] uno\n- [x] dos\n```\n- [ ] ejemplo\n![](no.jpg)\n```"
        assertEquals(TaskStats(1, 2), taskStats(note))
        assertEquals("☐ uno\n☑ dos\n```\n- [ ] ejemplo\n![](no.jpg)\n```", markdownToShareText(note))
        assertEquals(note, withoutImages(note))
    }

    @Test fun picturesAreFoundInOrder() {
        val note = "texto\n![small](a.jpg)\n![](b.png)\n![alt raro](c.jpg)\nen medio ![](d.jpg)"
        assertEquals(listOf("a.jpg", "b.png"), imageNames(note))
        assertEquals("a.jpg", firstImage(note))
        assertNull(firstImage("sin fotos"))
        assertEquals("texto\n![alt raro](c.jpg)\nen medio ![](d.jpg)", withoutImages(note))
    }

    @Test fun theLinkUnderTheCursor() {
        val text = "ver [esto](https://a.es) o www.b.es ya"
        assertNull(linkAt(text, 2))
        assertEquals("https://a.es", linkAt(text, 6))
        assertEquals("https://www.b.es", linkAt(text, 30))
        assertNull(linkAt(text, text.length))
    }

    // ---- Inside a line ----

    private val live = LiveInlineMarkdown(Color.Blue, Color.Gray)
    private fun shown(text: String) = live.filter(AnnotatedString(text)).text.text

    @Test fun theMarksOfALineAreHidden() {
        assertEquals("uno dos tres cuatro cinco", shown("**uno** *dos* ~~tres~~ `cuatro` [cinco](https://a.es)"))
        assertEquals("2 * 3 * 4 y snake_case_name", shown("2 * 3 * 4 y snake_case_name"))
        assertEquals("**no** en código", shown("`**no**` en código"))
        val bold = live.filter(AnnotatedString("a **b** c")).text.spanStyles.single()
        assertEquals(FontWeight.Bold to (2 to 3), bold.item.fontWeight to (bold.start to bold.end))
    }

    /** Whatever is written, the cursor always has a place on screen and in the text (Compose closes the app otherwise). */
    @Test fun theCursorAlwaysHasAPlace() {
        val r = Random(7)
        val pieces = listOf("*", "**", "_", "__", "~~", "~", "`", "[", "](", ")", " ", "a", "ñb", "https://x.y", "www.z", "\n", "😀")
        repeat(20_000) {
            val text = (0 until r.nextInt(12)).joinToString("") { pieces.random(r) }
            val t = live.filter(AnnotatedString(text))
            val size = t.text.length
            var last = 0
            for (i in 0..text.length) {
                val at = t.offsetMapping.originalToTransformed(i)
                assertTrue("«$text» $i -> $at of $size", at in last..size)
                last = at
            }
            last = 0
            for (i in 0..size) {
                val at = t.offsetMapping.transformedToOriginal(i)
                assertTrue("«$text» back $i -> $at", at in last..text.length)
                assertEquals("«$text» there and back", i, t.offsetMapping.originalToTransformed(at))
                last = at
            }
        }
    }

    private fun value(text: String, start: Int, end: Int = start) = TextFieldValue(text, TextRange(start, end))

    @Test fun aNoteToReadAndCopyFrom() {
        val note = "## Compra\n\nEl **pan** y la _leche_.\n\nMira [la receta](https://a.es/x_y_z) y https://b.es\n- [ ] uno <!--fold-->\n  - [x] dos\n1. primero\n![](foto.jpg)\n---\n<details>\n<summary>Caja</summary>\ndentro\n</details>\n```\n- [ ] código\n```\n"
        assertEquals(
            "Compra\n\nEl pan y la leche.\n\nMira la receta (https://a.es/x_y_z) y https://b.es\n☐ uno\n  ☑ dos\n1. primero\n———\n▸ Caja\ndentro\n- [ ] código",
            markdownToReadingText(note),
        )
        assertEquals("", markdownToReadingText("\n\n"))
        assertEquals("uno\n\n\ndos", markdownToReadingText("uno\n\n\ndos"))
    }

    @Test fun boldGoesOnAndOff() {
        val on = toggleEmphasis(value("hola mundo", 6), bold = true) // the word under the cursor
        assertEquals("hola **mundo**", on.text)
        assertEquals("hola mundo", toggleEmphasis(on, bold = true).text)
        val both = toggleEmphasis(on, bold = false)
        assertEquals("hola ***mundo***", both.text)
        assertEquals("hola **mundo**", toggleEmphasis(both, bold = false).text)
        assertEquals("hola *mundo*", toggleEmphasis(both, bold = true).text)
        // From the end of the selection to its start is the same.
        assertEquals("**hola** mundo", toggleEmphasis(value("hola mundo", 4, 0), bold = true).text)
    }

    @Test fun leavingBoldLeavesTheSpaceOutside() {
        val empty = toggleEmphasis(value("", 0), bold = true)
        assertEquals("****" to TextRange(2), empty.text to empty.selection)
        val out = toggleEmphasis(value("**uno **", 6), bold = true)
        assertEquals("**uno** " to TextRange(8), out.text to out.selection)
    }

    @Test fun strikeAndCodeGoOnAndOff() {
        for (marker in listOf("~~", "`")) {
            val on = toggleWrap(value("a bien c", 2, 6), marker)
            assertEquals("a ${marker}bien$marker c", on.text)
            assertEquals("a bien c", toggleWrap(on, marker).text)
        }
    }
}
