package com.cenotes.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.cenotes.app.R
import com.ce.kit.ui.glass.GlassKind
import com.ce.kit.ui.glass.LocalListOnRight
import com.ce.kit.ui.glass.bounceSpring
import com.ce.kit.ui.glass.glass
import com.ce.kit.ui.glass.glassSpring
import com.ce.kit.ui.glass.onBackdrop
import com.ce.kit.ui.glass.softBounceSpring
import com.cenotes.app.ui.theme.NotesIcon
import kotlinx.coroutines.launch

// Tablets and open foldables, the same way as in Cemail (ui/mail/MailApp.kt): the list and the open note side by side,
// single screens centred, and Settings in a column that can be moved to either side.

/**
 * true where a screen sits on the one background drawn behind everything (the panes of a tablet, the Settings
 * column): it then paints no background of its own, so there is no seam where two screens meet.
 */
val LocalSharedBackdrop = androidx.compose.runtime.compositionLocalOf { false }

/** A screen's background: the glass background, or nothing on the shared one (see [LocalSharedBackdrop]). */
@Composable
fun ScreenBackground(modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    if (LocalSharedBackdrop.current) Box(modifier.fillMaxSize(), content = content)
    else com.ce.kit.ui.glass.GlassBackground(modifier, content)
}

/** From this window width (dp) the list and the open note are shown side by side: tablets, open foldables. */
const val TWO_PANE_MIN_WIDTH = 840

/** [content] centred, no wider than CeKit's content width (on a phone it simply fills the screen). */
@Composable
fun Centered(content: @Composable () -> Unit) = com.ce.kit.ui.Centered(content = content)

/**
 * The list on the start side (or the end side, as chosen in Settings) and the open note beside it (wide windows). The
 * list takes about a third of the width (between 360 and 480 dp); with no note open, the other side says where to tap.
 * [openKey] tells one opened note from another (a new key = another note, which comes in with its own animation).
 */
@Composable
fun TwoPane(list: @Composable () -> Unit, openKey: String?, note: @Composable (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val listWidth = (maxWidth * 0.36f).coerceIn(360.dp, 480.dp)
        val listOnRight = LocalListOnRight.current
        Row(Modifier.fillMaxSize()) {
          CompositionLocalProvider(LocalSharedBackdrop provides true) {
            if (!listOnRight) Box(Modifier.width(listWidth).fillMaxHeight()) { list() }
            Box(Modifier.weight(1f).fillMaxHeight()) {
                AnimatedContent(
                    targetState = openKey,
                    transitionSpec = {
                        (fadeIn(glassSpring()) + scaleIn(softBounceSpring(), initialScale = 0.96f)) togetherWith fadeOut(glassSpring())
                    },
                    label = "notePane",
                ) { key ->
                    // The card-to-note growing of phones does not apply here: the note has its own side.
                    CompositionLocalProvider(LocalNoteTransition provides null) {
                        if (key != null) {
                            note(key)
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(NotesIcon, null, Modifier.size(48.dp), tint = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant))
                                    Text(
                                        stringResource(R.string.pane_empty),
                                        style = MaterialTheme.typography.bodyLarge,
                                        textAlign = TextAlign.Center,
                                        color = onBackdrop(MaterialTheme.colorScheme.onSurfaceVariant),
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (listOnRight) Box(Modifier.width(listWidth).fillMaxHeight()) { list() }
          }
        }
    }
}

/** Settings on a wide screen: CeKit's [com.ce.kit.ui.Dockable], always on the background shared by every screen. */
@Composable
fun Dockable(dock: Int, onDock: (Int) -> Unit, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalSharedBackdrop provides true) { com.ce.kit.ui.Dockable(dock, onDock, content) }
}
