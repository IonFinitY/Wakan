/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

/**
 * YouTube-style full screen for the watch page.
 *
 * Full screen simply means "the window is landscape", so rotating the phone and pressing the
 * button behave the same. The button locks the wanted orientation until the phone is physically
 * held that way, then hands control back to the sensor (unless the user turned auto-rotate off).
 */
@Stable
class WakanFullscreenState internal constructor(
    private val requestOrientation: (Int) -> Unit,
    private val autoRotateEnabled: () -> Boolean,
) {
    private var pendingLock = Lock.NONE

    /** Mirrors the window orientation; refreshed on every composition of the owning screen. */
    var isFullscreen: Boolean = false
        internal set

    fun enter() {
        pendingLock = Lock.LANDSCAPE
        requestOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
    }

    fun exit() {
        pendingLock = Lock.PORTRAIT
        requestOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
    }

    fun toggle() = if (isFullscreen) exit() else enter()

    internal fun onPhysicalAngle(degrees: Int) {
        if (degrees == OrientationEventListener.ORIENTATION_UNKNOWN || !autoRotateEnabled()) return
        val physicallyLandscape = degrees in 60..120 || degrees in 240..300
        val physicallyPortrait = degrees <= 30 || degrees >= 330
        val reached =
            when (pendingLock) {
                Lock.LANDSCAPE -> physicallyLandscape
                Lock.PORTRAIT -> physicallyPortrait
                Lock.NONE -> false
            }
        if (reached) {
            pendingLock = Lock.NONE
            requestOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
        }
    }

    internal enum class Lock { NONE, LANDSCAPE, PORTRAIT }
}

@Composable
fun rememberWakanFullscreenState(): WakanFullscreenState {
    val activity = LocalActivity.current
    val view = LocalView.current
    val state =
        remember(activity) {
            WakanFullscreenState(
                requestOrientation = { activity?.requestedOrientation = it },
                autoRotateEnabled = {
                    activity?.contentResolver?.let {
                        Settings.System.getInt(it, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                    } ?: false
                },
            )
        }
    state.isFullscreen = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE

    DisposableEffect(activity) {
        val listener =
            activity?.let {
                object : OrientationEventListener(it) {
                    override fun onOrientationChanged(orientation: Int) = state.onPhysicalAngle(orientation)
                }
            }
        listener?.takeIf { it.canDetectOrientation() }?.enable()
        onDispose {
            listener?.disable()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val fullscreen = state.isFullscreen
    DisposableEffect(view, fullscreen) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        // The picture also goes beside the camera notch, which otherwise stays an empty pale band.
        val notch = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val cutoutBefore = if (notch) window?.attributes?.layoutInDisplayCutoutMode else null
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            if (notch) {
                window?.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
            }
        }
        onDispose {
            if (fullscreen) {
                controller?.show(WindowInsetsCompat.Type.systemBars())
                if (cutoutBefore != null && window != null) window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = cutoutBefore }
            }
        }
    }
    return state
}
