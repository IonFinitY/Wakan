/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import com.metrolist.shared.ui.LocalIsTv
import com.metrolist.shared.wakan.WakanTvFocusMemory
import kotlinx.coroutines.delay

/**
 * On a TV, a top-bar button (account, search, connections, history) takes the remote back when what it opened closes:
 * its menu, or the screen it led to (settings, the search…). The remote is where it was, not somewhere else
 * on the screen.
 */
object WakanTopBarFocus {
    const val ACCOUNT = "account"
    const val SEARCH = "search"
    const val CONNECTIONS = "connections"
    const val HISTORY = "history"

    private var pending by mutableStateOf<String?>(null)
    private var returnTo by mutableStateOf<Any?>(null)
    private var returnTab by mutableStateOf<Any?>(null)
    private var through by mutableStateOf<Any?>(null)

    /**
     * The button [key] opened something over [route], in the tab [tab]; a screen may follow. [through] is a tab
     * that screen is itself (the search), passed through on the way back.
     */
    fun left(
        key: String,
        route: Any?,
        tab: Any?,
        through: Any? = null,
    ) {
        returnTo = route
        returnTab = tab
        this.through = through
        pending = key
    }

    @Composable
    fun Modifier.returnsFocus(
        key: String,
        route: Any?,
        tab: Any?,
    ): Modifier {
        if (!LocalIsTv.current) return this
        val requester = remember { FocusRequester() }
        var focused by remember { mutableStateOf(false) }
        var keyPressed by remember { mutableStateOf(false) }
        LaunchedEffect(pending, route, tab) {
            if (pending != key) return@LaunchedEffect
            // Gone to another tab: the remote is busy elsewhere, coming back later must not pull it here.
            if (tab != returnTab && tab != through) {
                pending = null
                return@LaunchedEffect
            }
            // Still on the screen the button opened: wait for the way back.
            if (route != returnTo) return@LaunchedEffect
            // The screen comes back and gives its own first focus as it settles: the button keeps the focus through
            // that, until the user presses a key.
            keyPressed = false
            WakanTvFocusMemory.topBarKeepsFocus = true
            var held = false
            try {
                repeat(HOLD_STEPS) {
                    delay(STEP_MS)
                    if (keyPressed) {
                        pending = null
                        return@LaunchedEffect
                    }
                    if (!focused) runCatching { requester.requestFocus() }
                }
                pending = null
                held = focused
            } finally {
                // The button keeps it as long as the user leaves it there; lost, or the button gone, the screen has it.
                if (!held) WakanTvFocusMemory.topBarKeepsFocus = false
            }
        }
        return focusRequester(requester)
            .onFocusChanged {
                // Lost once the button no longer holds it (a key, a touch): screens give their first focus again.
                if (focused && !it.isFocused && pending != key) WakanTvFocusMemory.topBarKeepsFocus = false
                focused = it.isFocused
            }.onPreviewKeyEvent {
                if (it.type == KeyEventType.KeyDown) {
                    keyPressed = true
                    WakanTvFocusMemory.topBarKeepsFocus = false
                }
                false
            }
    }

    private const val HOLD_STEPS = 25
    private const val STEP_MS = 120L
}
