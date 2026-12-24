package com.cenotes.app.ui

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.contextmenu.builder.item
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuItem
import androidx.compose.foundation.text.contextmenu.data.TextContextMenuKeys
import androidx.compose.foundation.text.contextmenu.modifier.appendTextContextMenuComponents
import androidx.compose.foundation.text.contextmenu.modifier.filterTextContextMenuComponents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassSheet
import com.ce.kit.ui.LocalSnack
import com.ce.kit.ui.rememberGlassSheetController
import com.cenotes.app.R

private object WholeNoteKey
private object ParagraphKey

/**
 * "Select all" in a paragraph means the whole note, not that paragraph: in the editor each one is a field of its own, and
 * Android never selects across fields. [onNote] shows the note in one piece ([SelectTextSheet]). The paragraph alone stays
 * at hand under its own name. In a note of a single paragraph ([several] false) Android's own menu is right as it is.
 */
@Composable
fun Modifier.selectAllIsTheNote(several: () -> Boolean, value: () -> TextFieldValue, onNote: () -> Unit): Modifier {
    val all = stringResource(android.R.string.selectAll)
    val paragraph = stringResource(R.string.select_paragraph)
    val android = remember { arrayOfNulls<TextContextMenuItem>(1) }
    return this
        .filterTextContextMenuComponents { item ->
            val selectAll = item.key == TextContextMenuKeys.SelectAllKey
            if (selectAll && item is TextContextMenuItem) android[0] = item
            !(selectAll && several())
        }
        .appendTextContextMenuComponents {
            if (!several()) return@appendTextContextMenuComponents
            item(WholeNoteKey, all) { close(); onNote() }
            val now = value()
            if (now.text.isNotEmpty() && now.selection.length < now.text.length) item(ParagraphKey, paragraph) { android[0]?.onClick?.invoke(this) }
        }
}

/** Puts [text] on the clipboard; what comes from a protected note is not shown in the phone's preview of it. */
private fun copyText(context: Context, text: String, secret: Boolean) {
    val clip = ClipData.newPlainText(context.getString(R.string.app_name), text)
    if (secret && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
}

/**
 * The [text] of a note in one piece, to copy it all or a part that goes over several paragraphs. It cannot be written in.
 * [everything] opens it already selected.
 */
@Composable
fun SelectTextSheet(text: String, everything: Boolean, secret: Boolean, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val snack = LocalSnack.current
    val controller = rememberGlassSheetController()
    val focus = remember { FocusRequester() }
    var value by remember {
        mutableStateOf(TextFieldValue(text, if (everything) TextRange(0, text.length) else TextRange.Zero))
    }
    val part = value.selection.length in 1 until text.length
    val title = stringResource(R.string.select_text)
    val copied = stringResource(com.ce.kit.R.string.copied)
    GlassSheet(onDismissed = onDismiss, controller = controller, paneTitle = title, expandable = true) {
        // What is selected is only drawn in a field with the focus, and the sheet has it only once it is on screen.
        LaunchedEffect(Unit) { withFrameNanos {}; runCatching { focus.requestFocus() } }
        Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                AccentButton(stringResource(if (part) R.string.copy_part else R.string.copy_all), {
                    copyText(context, if (part) text.substring(value.selection.min, value.selection.max) else text, secret)
                    // From Android 13 the phone itself shows what was copied.
                    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) snack.show(copied)
                    controller.close()
                })
            }
            Text(stringResource(R.string.select_text_hint), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            BasicTextField(
                value = value,
                onValueChange = { value = it },
                readOnly = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false).padding(bottom = 20.dp).focusRequester(focus),
            )
        }
    }
}
