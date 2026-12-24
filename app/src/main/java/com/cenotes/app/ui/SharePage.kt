package com.cenotes.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ce.kit.share.CodeCard
import com.ce.kit.share.JoinCard
import com.ce.kit.ui.AccentButton
import com.ce.kit.ui.GlassDialog
import com.ce.kit.ui.SoftButton
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.settings.SettingsCard
import com.cenotes.app.CenotesApp
import com.cenotes.app.R
import com.cenotes.app.share.ShareProblem
import java.text.DateFormat
import java.util.Date
import kotlinx.coroutines.launch

/** "Other devices": the same notes on all of them, and all of them write. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharePage(askLeave: () -> Unit) {
    val app = LocalContext.current.applicationContext as CenotesApp
    val activity = LocalActivity.current as? FragmentActivity
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val state by app.share.state.collectAsStateWithLifecycle()
    var wrong by remember { mutableStateOf(false) }
    var code by remember { mutableStateOf<String?>(null) }
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant

    if (!state.on) {
        SettingsCard {
            Text(stringResource(R.string.share_start_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.share_start_body), style = MaterialTheme.typography.bodyMedium, color = quiet)
            // The app's own scope: it goes on if the page is left meanwhile.
            AccentButton(stringResource(R.string.share_start), { app.appScope.launch { app.share.start() } }, enabled = !state.busy)
        }
        JoinCard(stringResource(R.string.share_join_title), stringResource(R.string.share_join_body), enabled = !state.busy, wrong = wrong) { found -> app.appScope.launch { wrong = !app.share.join(found) } }
        if (state.busy) Text(stringResource(R.string.share_busy), color = onBackdrop(quiet), modifier = Modifier.padding(horizontal = 8.dp)) else Problem(state.problem)
    } else {
        SettingsCard {
            Text(if (state.others.isEmpty()) stringResource(R.string.share_alone) else stringResource(R.string.share_with, state.others.joinToString(", ")), style = MaterialTheme.typography.titleMedium)
            Text(
                when {
                    state.busy -> stringResource(R.string.share_busy)
                    state.lastAt > 0 -> stringResource(R.string.share_last, DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(state.lastAt)))
                    else -> stringResource(R.string.share_start_body)
                },
                style = MaterialTheme.typography.bodyMedium, color = quiet,
            )
            Problem(state.problem)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (code == null) AccentButton(stringResource(R.string.share_add), {
                    scope.launch {
                        // Whoever has the code can read the protected notes too: the same lock as to see them.
                        if (activity != null && app.backup.hasProtected() && Unlock.available(activity)) {
                            Unlock.ask(activity, resources.getString(R.string.unlock_title), resources.getString(R.string.share_protected)) { scope.launch { code = app.share.code() } }
                        } else code = app.share.code()
                    }
                })
                SoftButton(stringResource(R.string.share_now), { if (!state.busy) app.appScope.launch { app.share.sync() } })
                SoftButton(stringResource(R.string.share_leave), askLeave)
            }
        }
        code?.let { CodeCard(it, stringResource(R.string.share_how)) { code = null } }
    }
    Text(stringResource(com.ce.kit.share.R.string.kit_share_private), style = MaterialTheme.typography.bodySmall, color = onBackdrop(quiet), modifier = Modifier.padding(horizontal = 8.dp))
}

@Composable
private fun Problem(problem: ShareProblem?) {
    val text = when (problem) {
        ShareProblem.CONNECTION -> com.ce.kit.share.R.string.kit_share_offline
        ShareProblem.GONE -> R.string.share_gone
        ShareProblem.KEY -> com.ce.kit.share.R.string.kit_share_no_key
        null -> return
    }
    Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
}

@Composable
fun LeaveSharingDialog(open: Boolean, close: () -> Unit) {
    val app = LocalContext.current.applicationContext as CenotesApp
    GlassDialog(open, stringResource(R.string.share_leave), stringResource(R.string.share_leave_body), stringResource(R.string.share_leave), { close(); app.appScope.launch { app.share.leave() } }, close)
}
