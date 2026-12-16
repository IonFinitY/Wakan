/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.shared.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.currentCompositeKeyHash
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * On a TV, Back lands on what opened the page just left, not on the screen's first button or the side menu.
 * Each screen keeps the element the remote was on, saved with the screen while another one shows; when the
 * screen comes back, that element takes the focus again.
 */
class WakanTvFocusMemory private constructor(
    private var key: Int?,
    private var position: Offset,
    restoring: Boolean,
) {
    /** The screen came back and its element is taking the focus again: the screen's own first focus waits. */
    var restoring by mutableStateOf(restoring)
        private set

    /** The element is on screen and takes the focus back. */
    var claimed by mutableStateOf(false)
        private set

    /** The element left did not come back (gone from the list): the screen's own first focus takes over. */
    var missed by mutableStateOf(false)
        private set

    /** An arrow was pressed: the remote leaves the element on its own, there is nothing to come back to. */
    fun moved() {
        key = null
        restoring = false
        missed = false
    }

    /** Done, or the element did not show up in time: the screen gives its usual first focus. */
    fun giveUp() {
        if (restoring) missed = !claimed
        restoring = false
        claimed = false
    }

    // The screen itself: places are measured from it, the way in and out of the screen moving it as a whole.
    private var screen: LayoutCoordinates? = null

    /** On the screen's outer box. */
    fun Modifier.screen(): Modifier = onPlaced { screen = it }

    // Null for an element in another window (a dialog, a menu): not part of the screen, nothing to remember.
    private fun placeOf(at: LayoutCoordinates): Offset? {
        val screen = screen?.takeIf { it.isAttached } ?: return at.positionInRoot()
        if (screen.findRootCoordinates() !== at.findRootCoordinates()) return null
        return runCatching { screen.localPositionOf(at, Offset.Zero) }.getOrNull()
    }

    internal fun claim() {
        claimed = true
    }

    internal fun focused(
        key: Int,
        at: LayoutCoordinates?,
    ) {
        // Coming back, the element left is still awaited: what the screen focuses meanwhile does not replace it.
        if (restoring && !claimed) return
        val attached = at?.takeIf { it.isAttached }
        val place = attached?.let(::placeOf)
        if (attached != null && place == null) return
        this.key = key
        position = place ?: Offset.Unspecified
    }

    // Elements drawn in a loop share a key: the place on screen tells them apart.
    internal fun isFor(
        key: Int,
        at: LayoutCoordinates,
    ): Boolean {
        if (key != this.key) return false
        if (position == Offset.Unspecified) return true
        val here = placeOf(at) ?: return false
        val tolerance = maxOf(at.size.width, at.size.height) / 2f
        return abs(here.x - position.x) < tolerance && abs(here.y - position.y) < tolerance
    }

    companion object {
        private val saver =
            Saver<WakanTvFocusMemory, IntArray>(
                save = { memory ->
                    memory.key?.let { key ->
                        val position = memory.position.takeIf { it != Offset.Unspecified }
                        if (position == null) intArrayOf(key) else intArrayOf(key, position.x.toInt(), position.y.toInt())
                    }
                },
                restore = { saved ->
                    WakanTvFocusMemory(
                        key = saved[0],
                        position = if (saved.size == 3) Offset(saved[1].toFloat(), saved[2].toFloat()) else Offset.Unspecified,
                        restoring = true,
                    )
                },
            )

        /**
         * A top-bar button took the remote back (back from the search, the history…): until the user presses a key
         * or the button loses it, no screen gives its own first focus over it.
         */
        var topBarKeepsFocus by mutableStateOf(false)

        /** The remembered element that has the focus right now, if any: Right from the side menu comes back to it. */
        var focusedElement: FocusRequester? = null
            internal set

        /** One per screen, kept with the screen's saved state. */
        @Composable
        fun remember(): WakanTvFocusMemory = rememberSaveable(saver = saver) { WakanTvFocusMemory(null, Offset.Unspecified, false) }
    }
}

/** The memory of the screen being drawn; null off a TV. */
val LocalWakanTvFocusMemory = staticCompositionLocalOf<WakanTvFocusMemory?> { null }

/** Put before the element's clickable: the screen remembers it when it has the focus, and gives it back. */
@Composable
fun Modifier.wakanTvFocusMemory(): Modifier {
    val memory = LocalWakanTvFocusMemory.current ?: return this
    val key = currentCompositeKeyHash
    val requester = remember { FocusRequester() }
    val placed = remember { arrayOfNulls<LayoutCoordinates>(1) }
    var focused by remember { mutableStateOf(false) }
    LaunchedEffect(memory, key) {
        if (!memory.restoring) return@LaunchedEffect
        var mine = false
        // The screen settles for a moment (its list, its first focus): keep the focus here until then, or until
        // the user presses a key.
        repeat(RESTORE_TRIES) {
            // A top-bar button took the remote back: the screen leaves it there.
            if (!memory.restoring || WakanTvFocusMemory.topBarKeepsFocus) return@LaunchedEffect
            val at = placed[0]?.takeIf { it.isAttached }
            // Not in its place yet maybe: what loads above it (a shelf read from the disk) pushes it there in a moment.
            if (!mine && at != null && memory.isFor(key, at)) {
                mine = true
                memory.claim()
            }
            if (mine && !focused) runCatching { requester.requestFocus() }
            delay(RESTORE_STEP_MS)
        }
        if (mine) memory.giveUp()
    }
    return focusRequester(requester)
        .onPlaced {
            placed[0] = it
            // Brought into view after taking the focus (a list scrolling to it): its place is where it settles.
            if (focused) memory.focused(key, it)
        }
        .onFocusChanged {
            focused = it.isFocused
            if (it.isFocused) {
                memory.focused(key, placed[0])
                WakanTvFocusMemory.focusedElement = requester
            } else if (WakanTvFocusMemory.focusedElement === requester) {
                WakanTvFocusMemory.focusedElement = null
            }
        }
}

private const val RESTORE_TRIES = 15
private const val RESTORE_STEP_MS = 100L
