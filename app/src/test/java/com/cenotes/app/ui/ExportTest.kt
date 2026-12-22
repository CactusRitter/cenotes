package com.cenotes.app.ui

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.cenotes.app.R
import com.cenotes.app.data.ImageStore
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/** The files a note is exported to. (PDF needs a real Android; so does sharing them, on Windows.) */
@RunWith(RobolectricTestRunner::class)
class ExportTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val images = ImageStore(context)
    private val files get() = File(context.cacheDir, "exports").listFiles().orEmpty().associate { it.name to it.readText() }

    private fun export(title: String, markdown: String, format: ExportFormat): List<String> = writeExport(context, title, markdown, images, format).map { it.name }

    @Test fun asText() {
        export("Compra", "- [ ] pan\n- [x] **leche**\n![](a.jpg)", ExportFormat.TEXT)
        assertEquals(mapOf("Compra.txt" to "Compra\n\n☐ pan\n☑ **leche**"), files)
    }

    @Test fun asMarkdownWithItsPictures() {
        images.file("a.jpg").writeText("foto")
        val note = "- [ ] pan\n![](a.jpg)\n![](no-está.jpg)"
        assertEquals("each picture once, and only those that are there", listOf("Compra.md", "a.jpg"), export("Compra", "$note\n![small](a.jpg)", ExportFormat.MARKDOWN))
        assertEquals("# Compra\n\n$note\n![small](a.jpg)", files["Compra.md"])
        assertEquals(listOf("x.md"), export("x", "texto", ExportFormat.MARKDOWN))
    }

    @Test fun theNameOfTheFileIsAlwaysAGoodOne() {
        export("a/b: ¿qué? \"x\"", "t", ExportFormat.TEXT)
        assertEquals(setOf("a b  ¿qué   x.txt"), files.keys)
        export("", "t", ExportFormat.TEXT)
        assertEquals("only the latest stays", setOf(context.getString(R.string.untitled) + ".txt"), files.keys)
        export("???", "t", ExportFormat.TEXT)
        assertEquals(setOf("Cenotes.txt"), files.keys)
        export("x".repeat(300), "t", ExportFormat.TEXT)
        assertEquals(64, files.keys.single().length)
    }
}
