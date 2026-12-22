package com.cenotes.app.ui

import com.ce.kit.ui.GlassDialogRow
import com.ce.kit.ui.GlassDialog
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.cenotes.app.R
import com.cenotes.app.data.MaxVersions
import com.cenotes.app.data.NoteVersion
import com.cenotes.app.ui.markdown.MarkdownPreview
import com.cenotes.app.ui.markdown.markdownToPlainText
import com.ce.kit.ui.HistoryIcon

/**
 * ⋮ → History: the earlier versions of a note (the latest first), each with when it was written and how it began.
 * Tapping one shows it; "Restore" puts it back in the editor (what was there goes to the history, so nothing is lost).
 */
@Composable
fun HistoryDialog(versions: List<NoteVersion>?, onRestore: (NoteVersion) -> Unit, onDismiss: () -> Unit) {
    var open by remember { mutableStateOf<NoteVersion?>(null) }
    val shown = open
    GlassDialog(
        visible = true,
        title = stringResource(R.string.history),
        message = when {
            shown != null -> versionTime(shown.savedAt)
            versions == null -> "" // still loading
            else -> stringResource(if (versions.isEmpty()) R.string.history_empty else R.string.history_body, MaxVersions)
        },
        confirmLabel = if (shown == null) null else stringResource(R.string.history_restore),
        onConfirm = { open?.let(onRestore) },
        // From one version back to all of them, and from there out.
        onDismiss = { if (open == null) onDismiss() else open = null },
        dismissLabel = stringResource(if (shown == null) com.ce.kit.R.string.action_close else R.string.back),
        content = if (versions.isNullOrEmpty()) null else { {
            Column(
                Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (shown != null) {
                    // One version, as its note card would show it.
                    if (shown.title.isNotBlank()) Text(shown.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    MarkdownPreview(shown.content, maxBlocks = 60)
                } else versions.forEach { v ->
                    val start = markdownToPlainText(v.content).trim().lineSequence().firstOrNull().orEmpty().ifBlank { v.title }
                    GlassDialogRow(HistoryIcon, versionTime(v.savedAt), { open = v }, summary = start.ifBlank { stringResource(R.string.untitled) })
                }
            }
        } },
    )
}

/** "Today, 14:32" style: the date and time a version was written, in the phone's language and format. */
@Composable
private fun versionTime(at: Long): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return DateUtils.formatDateTime(
        context, at,
        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_WEEKDAY or DateUtils.FORMAT_ABBREV_WEEKDAY,
    )
}
