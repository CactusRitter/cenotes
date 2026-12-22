package com.cenotes.app.ui

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope

/**
 * Where the list of notes is scrolled to. It lives above the screens that come and go, so the place survives opening a
 * note and turning the device; the list gets a state of its own each time it comes on screen ([rememberState]).
 *
 * The state itself must not be shared between the list that leaves and the one that comes back: inside a
 * SharedTransitionLayout it remembers the cards it laid out last, the new list keeps them, and so every list held the
 * whole screen before it. About 1 MB was never freed each time a note was opened (found on 2026-12-22 with a heap dump).
 */
class ListPlace private constructor(private var latest: LazyStaggeredGridState) {
    constructor() : this(LazyStaggeredGridState())

    @Composable
    fun rememberState(): LazyStaggeredGridState = remember(this) { copyOf(latest).also { latest = it } }

    companion object {
        /** Compose's own way of writing down the place: the first card of every column, exactly. */
        @Suppress("UNCHECKED_CAST")
        private val places = LazyStaggeredGridState.Saver as Saver<LazyStaggeredGridState, Any>
        private val anything = object : SaverScope {
            override fun canBeSaved(value: Any) = true
        }

        internal fun copyOf(state: LazyStaggeredGridState): LazyStaggeredGridState =
            with(places) { anything.save(state) }?.let(places::restore) ?: LazyStaggeredGridState()

        val Saver: Saver<ListPlace, Any> = Saver(
            save = { place -> with(places) { save(place.latest) } },
            restore = { saved -> places.restore(saved)?.let { ListPlace(it) } },
        )
    }
}
