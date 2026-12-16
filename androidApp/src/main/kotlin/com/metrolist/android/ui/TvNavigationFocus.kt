package com.metrolist.android.ui

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.metrolist.android.LocalPlayerExpandedOrExpanding
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.wakan.LocalWakanTvFocusMemory
import com.metrolist.shared.wakan.WakanTvFocusMemory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

internal val LocalTvAppHasFocus = staticCompositionLocalOf<() -> Boolean> { { false } }

internal val LocalTvNavigationFocusFallback = staticCompositionLocalOf<() -> Boolean> { { false } }

@Composable
internal fun TvNavigationFocus(
    requestInitialFocus: Boolean,
    hasFocusableContent: Boolean = true,
    content: @Composable () -> Unit,
) {
    if (!LocalIsTv.current) {
        content()
        return
    }
    val focusRequester = remember { FocusRequester() }
    var initialFocusRequested by remember { mutableStateOf(false) }
    val appFocus = LocalTvAppHasFocus.current
    val appHasFocus = appFocus()
    val focusMemory = WakanTvFocusMemory.remember()
    val fallback = LocalTvNavigationFocusFallback.current
    val windowFocused = LocalWindowInfo.current.isWindowFocused
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val active = lifecycleState == Lifecycle.State.RESUMED && !LocalPlayerExpandedOrExpanding.current
    val topBarKeepsFocus = WakanTvFocusMemory.topBarKeepsFocus
    LaunchedEffect(active, requestInitialFocus, appHasFocus, windowFocused, topBarKeepsFocus) {
        // Wakan: a top-bar button took the remote back (back from the search, the history…): it keeps it.
        if (topBarKeepsFocus && appFocus()) {
            initialFocusRequested = true
            return@LaunchedEffect
        }
        // Wakan: back on this screen, the element the user left it from takes the focus first.
        if (focusMemory.restoring) {
            val claimed = withTimeoutOrNull(RESTORE_CLAIM_WAIT) { snapshotFlow { focusMemory.claimed }.first { it } } == true
            if (claimed) withTimeoutOrNull(RESTORE_HOLD) { snapshotFlow { focusMemory.restoring }.first { !it } }
            focusMemory.giveUp()
            initialFocusRequested = true
            if (appFocus()) return@LaunchedEffect
        }
        if (active && windowFocused && (!appHasFocus || (requestInitialFocus && !initialFocusRequested))) {
            val focused =
                hasFocusableContent && withTimeoutOrNull(1.seconds) {
                    do {
                        withFrameNanos { }
                    } while (!runCatching { focusRequester.requestFocus() }.getOrDefault(false))
                    true
                } == true
            initialFocusRequested = true
            if (!focused) {
                withFrameNanos { }
                val _ = fallback()
            }
        }
    }
    Box(
        Modifier
            .fillMaxSize()
            .focusRequester(focusRequester)
            .then(with(focusMemory) { Modifier.screen() })
            .onPreviewKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown) {
                    // An arrow takes the remote off the element: nothing to come back to. Any key ends the wait.
                    if (event.key in ArrowKeys) focusMemory.moved() else focusMemory.giveUp()
                }
                false
            }.focusGroup(),
    ) {
        CompositionLocalProvider(LocalWakanTvFocusMemory provides focusMemory, content = content)
    }
}

private val ArrowKeys = setOf(Key.DirectionUp, Key.DirectionDown, Key.DirectionLeft, Key.DirectionRight)
// Wakan: long enough for a shelf read from the disk to push the element back to its place.
private val RESTORE_CLAIM_WAIT = 900.milliseconds
private val RESTORE_HOLD = 2.seconds
