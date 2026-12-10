package com.metrolist.android.wakan

import android.text.format.DateUtils
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.sleep_timer
import com.metrolist.shared.generated.resources.sleep_timer_cancel
import com.metrolist.shared.generated.resources.sleep_timer_remaining
import com.metrolist.shared.generated.resources.statistics_duration_minutes
import com.metrolist.shared.ui.icons.MetrolistIcons
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/**
 * One sleep timer for the videos, the films and the channels: when it ends, whatever plays pauses,
 * music included, since one thing plays at a time and the user may have changed in between.
 */
object WakanSleepTimer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null

    /** When it ends, in milliseconds since the epoch; null when none is set. */
    var endsAt by mutableStateOf<Long?>(null)
        private set

    /**
     * Whether the dialog is open. It lives here, not in the button, because the player's buttons fade
     * after a few seconds and would take the dialog with them.
     */
    var dialogOpen by mutableStateOf(false)

    /** Pauses music's player: given by the app, which holds it. */
    var pauseMusic: () -> Unit = {}

    fun start(minutes: Int) {
        job?.cancel()
        endsAt = System.currentTimeMillis() + minutes * 60_000L
        job =
            scope.launch {
                delay(minutes * 60_000L)
                endsAt = null
                pauseMusic()
                WakanTvPlaying.player?.pause()
            }
    }

    fun cancel() {
        job?.cancel()
        job = null
        endsAt = null
    }
}

private val SLEEP_MINUTES = listOf(15, 30, 45, 60, 90, 120)

/** The moon among a player's buttons: a tap sets the timer, or shows what is left and cancels it. */
@Composable
fun WakanSleepTimerButton(onUse: () -> Unit = {}) {
    WakanControlButton(
        icon = MetrolistIcons.Outlined.Bedtime,
        contentDescription = stringResource(Res.string.sleep_timer),
        onClick = {
            onUse()
            WakanSleepTimer.dialogOpen = true
        },
    )
}

/** Placed once at the app's root, above every player. */
@Composable
fun WakanSleepTimerHost() {
    if (WakanSleepTimer.dialogOpen) WakanSleepTimerDialog(onDismiss = { WakanSleepTimer.dialogOpen = false })
}

@Composable
private fun WakanSleepTimerDialog(onDismiss: () -> Unit) {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000)
            now = System.currentTimeMillis()
        }
    }
    val endsAt = WakanSleepTimer.endsAt
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.sleep_timer)) },
        text = {
            // Scrolls: in landscape the six durations do not fit.
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (endsAt != null) {
                    Text(
                        stringResource(Res.string.sleep_timer_remaining, DateUtils.formatElapsedTime(((endsAt - now) / 1000).coerceAtLeast(0))),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                }
                SLEEP_MINUTES.forEach { minutes ->
                    Text(
                        stringResource(Res.string.statistics_duration_minutes, minutes),
                        style = MaterialTheme.typography.titleMedium,
                        modifier =
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    WakanSleepTimer.start(minutes)
                                    onDismiss()
                                }.padding(vertical = 12.dp),
                    )
                }
            }
        },
        confirmButton = {
            if (endsAt != null) {
                TextButton(onClick = {
                    WakanSleepTimer.cancel()
                    onDismiss()
                }) { Text(stringResource(Res.string.sleep_timer_cancel)) }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(Res.string.close)) } },
    )
}
