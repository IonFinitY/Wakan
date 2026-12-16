/**
 * Wakan — fork of Metrolist (https://github.com/MetrolistGroup/Metrolist)
 * Copyright (C) 2026 NickDem
 * Licensed under GPL-3.0
 */

package com.metrolist.android.wakan

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.Window
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleObserver
import androidx.lifecycle.LifecycleOwner
import com.metrolist.android.ui.LocalImmersiveContent
import com.metrolist.shared.ui.LocalIsTv

/** From this width on (tablets, unfolded foldables), turning the window does not mean full screen. */
private const val LARGE_SCREEN_MIN_DP = 600

/**
 * YouTube-style full screen for the watch page.
 *
 * On a phone, turning the window landscape means full screen, so rotating the phone and pressing the
 * button behave the same. The button locks the wanted orientation until the phone is physically
 * held that way, then hands control back to the sensor (unless the user turned auto-rotate off).
 *
 * The button's request is kept as such, so full screen also works where the window cannot turn
 * (tablets, foldables, split screen), and leaving it never depends on the window turning back.
 *
 * On a TV box nothing is ever asked of the orientation (a box asked for portrait may turn the
 * picture sideways): the video opens in full screen, and back shows its page.
 */
@Stable
class WakanFullscreenState internal constructor(
    private val requestOrientation: (Int) -> Unit,
    private val autoRotateEnabled: () -> Boolean,
    startFullscreen: Boolean = false,
) {
    private var pendingLock = Lock.NONE

    // Asked with the button, until left with the button, back, or by turning the phone upright again.
    private var requested by mutableStateOf(startFullscreen)

    // Left while the window stays landscape (the portrait request may be ignored).
    private var dismissedInLandscape by mutableStateOf(false)
    private var landscapeSinceRequest = false

    // Both refreshed on every composition of the owning screen (a window change recomposes it).

    /** The window is landscape. */
    internal var windowLandscape = false

    /** Whether a landscape window by itself means full screen: on a phone, not in split screen. */
    internal var turnMeansFullscreen = false

    val isFullscreen: Boolean
        get() = requested || (windowLandscape && turnMeansFullscreen && !dismissedInLandscape)

    fun enter() {
        requested = true
        dismissedInLandscape = false
        landscapeSinceRequest = windowLandscape
        pendingLock = Lock.LANDSCAPE
        requestOrientation(ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE)
    }

    fun exit() {
        requested = false
        dismissedInLandscape = windowLandscape
        if (windowLandscape && turnMeansFullscreen) {
            pendingLock = Lock.PORTRAIT
            requestOrientation(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT)
        } else {
            pendingLock = Lock.NONE
            requestOrientation(ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED)
        }
    }

    fun toggle() = if (isFullscreen) exit() else enter()

    internal fun onWindowTurned(landscape: Boolean) {
        if (landscape) {
            landscapeSinceRequest = true
        } else {
            dismissedInLandscape = false
            // Full screen reached landscape, then the phone was turned upright again: back to the page.
            if (requested && landscapeSinceRequest) requested = false
        }
    }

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
    val tv = LocalIsTv.current
    // On a TV, back on this page from another (a channel opened from it) shows it as it was left, not in full screen.
    var tvFullscreen by rememberSaveable { mutableStateOf(true) }
    val state =
        remember(activity, tv) {
            WakanFullscreenState(
                requestOrientation = { if (!tv) activity?.requestedOrientation = it },
                autoRotateEnabled = {
                    activity?.contentResolver?.let {
                        Settings.System.getInt(it, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
                    } ?: false
                },
                startFullscreen = tv && tvFullscreen,
            )
        }
    if (tv) LaunchedEffect(state, state.isFullscreen) { tvFullscreen = state.isFullscreen }
    val configuration = LocalConfiguration.current
    val landscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val multiWindow = activity?.isInMultiWindowMode == true
    state.windowLandscape = landscape
    state.turnMeansFullscreen = !tv && configuration.smallestScreenWidthDp < LARGE_SCREEN_MIN_DP && !multiWindow
    LaunchedEffect(state, landscape) { state.onWindowTurned(landscape) }

    DisposableEffect(activity, tv) {
        val listener =
            activity?.takeUnless { tv }?.let {
                object : OrientationEventListener(it) {
                    override fun onOrientationChanged(orientation: Int) = state.onPhysicalAngle(orientation)
                }
            }
        listener?.takeIf { it.canDetectOrientation() }?.enable()
        onDispose {
            listener?.disable()
            // An IPTV player that just replaced this page keeps its landscape.
            if (!tv && WakanScreenHolders.landscape == 0) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    val fullscreen = state.isFullscreen
    // Asked again once an IPTV player above this page leaves (a Listen Together guest coming back here):
    // its leaving gives the bars back, which this page in full screen hides once more.
    val iptvAbove = WakanScreenHolders.landscape > 0
    DisposableEffect(view, fullscreen, iptvAbove) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            window?.let(WakanScreenHolders::pictureBesideNotch)
        }
        onDispose {
            if (fullscreen && WakanScreenHolders.landscape == 0) {
                controller?.show(WindowInsetsCompat.Type.systemBars())
                window?.let(WakanScreenHolders::restoreNotch)
            }
        }
    }
    return state
}

/**
 * The video screens holding the window: one screen can replace another (a Listen Together guest
 * following the host from a YouTube video to an IPTV film), and the one leaving last must not undo
 * what the one that just came asked for.
 */
internal object WakanScreenHolders {
    /** Screens hiding the app's bars and the music mini player. */
    var immersive = 0

    /** IPTV players holding the window landscape and without system bars. */
    var landscape by mutableIntStateOf(0)

    // How the window treated the camera notch before the first screen put the picture beside it.
    private var notchBefore: Int? = null

    // The sensor waiting for the phone to be held upright again after a player, and what stops it with the app.
    private var orientationWatch: OrientationEventListener? = null
    private var watchObserver: Pair<Lifecycle, LifecycleObserver>? = null

    /** Watches the sensor with [listener] until it stops itself, a player takes landscape, or the app closes. */
    fun watchOrientation(
        activity: Activity,
        listener: OrientationEventListener,
    ) {
        stopOrientationWatch()
        orientationWatch = listener
        (activity as? LifecycleOwner)?.lifecycle?.let { lifecycle ->
            val observer =
                object : DefaultLifecycleObserver {
                    override fun onDestroy(owner: LifecycleOwner) = stopOrientationWatch()
                }
            lifecycle.addObserver(observer)
            watchObserver = lifecycle to observer
        }
        listener.enable()
    }

    /** The sensor no longer watched: the player is closed for good, or another one takes landscape. */
    fun stopOrientationWatch() {
        orientationWatch?.disable()
        orientationWatch = null
        watchObserver?.let { (lifecycle, observer) -> lifecycle.removeObserver(observer) }
        watchObserver = null
    }

    /** The picture also goes beside the camera notch, which otherwise stays an empty pale band. */
    fun pictureBesideNotch(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (notchBefore == null) notchBefore = window.attributes.layoutInDisplayCutoutMode
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
    }

    /** Back to how the window was before any video screen changed it. */
    fun restoreNotch(window: Window) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val before = notchBefore ?: return
        notchBefore = null
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = before }
    }
}

/** Hides the app's bars and the music mini player for as long as the calling screen is shown. */
@Composable
fun WakanImmersiveScreen() {
    val immersive = LocalImmersiveContent.current
    DisposableEffect(immersive) {
        WakanScreenHolders.immersive++
        immersive.value = true
        onDispose { if (--WakanScreenHolders.immersive == 0) immersive.value = false }
    }
}
