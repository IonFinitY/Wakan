package com.metrolist.android.wakan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.recognize_music
import com.metrolist.shared.generated.resources.shuffle
import com.metrolist.shared.generated.resources.wakan_party_entry
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.tv.tvFocusHighlight
import com.metrolist.shared.wakan.WakanPartyIcon
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** Music's quick actions at the top of its home, where nothing covers the covers. */
@Composable
fun WakanHomeActions(
    onShuffle: () -> Unit,
    /** Null on a TV, which has no microphone to listen with. */
    onRecognize: (() -> Unit)?,
    onParty: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Action(MetrolistIcons.Rounded.Shuffle, Res.string.shuffle, onShuffle, Modifier.weight(1f))
        onRecognize?.let { Action(MetrolistIcons.Outlined.AudioCapture, Res.string.recognize_music, it, Modifier.weight(1f)) }
        // Party mode's only way in: it opens a screen of its own and leaves the rest of the app as it is.
        FilledTonalIconButton(onClick = onParty, modifier = Modifier.tvFocusHighlight(CircleShape)) {
            Icon(WakanPartyIcon, contentDescription = stringResource(Res.string.wakan_party_entry))
        }
    }
}

@Composable
private fun Action(
    icon: ImageVector,
    label: StringResource,
    onClick: () -> Unit,
    modifier: Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        modifier = modifier.tvFocusHighlight(CircleShape),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(stringResource(label), maxLines = 1)
    }
}
