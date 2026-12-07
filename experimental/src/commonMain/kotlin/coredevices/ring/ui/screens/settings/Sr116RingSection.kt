package coredevices.ring.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coreapp.ring.generated.resources.Res
import coreapp.ring.generated.resources.jot_ring_connected
import coreapp.ring.generated.resources.jot_ring_connected_battery
import coreapp.ring.generated.resources.jot_ring_downloading
import coreapp.ring.generated.resources.jot_ring_forget
import coreapp.ring.generated.resources.jot_ring_how
import coreapp.ring.generated.resources.jot_ring_not_found
import coreapp.ring.generated.resources.jot_ring_not_set_up
import coreapp.ring.generated.resources.jot_ring_recording
import coreapp.ring.generated.resources.jot_ring_searching
import coreapp.ring.generated.resources.jot_ring_set_up
import coreapp.ring.generated.resources.jot_ring_setting_up
import coredevices.ring.sr116.Sr116RingService
import coredevices.ring.sr116.Sr116Status
import coredevices.ring.ui.theme.IndexTheme
import coredevices.util.Permission
import coredevices.util.PermissionRequester
import coredevices.util.rememberUiContext
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

private val Live = Color(0xFF3DDC84)

/** One line describing the ring, e.g. "Connected · 82% battery". */
@Composable
internal fun sr116StatusText(status: Sr116Status, ringName: String?): String = when (status) {
    Sr116Status.NotSetUp -> stringResource(Res.string.jot_ring_not_set_up)
    Sr116Status.Searching -> stringResource(Res.string.jot_ring_searching, ringName ?: "")
    is Sr116Status.Connected -> when {
        status.recording -> stringResource(Res.string.jot_ring_recording)
        status.battery != null -> stringResource(Res.string.jot_ring_connected_battery, "${status.battery}%")
        else -> stringResource(Res.string.jot_ring_connected)
    }
    is Sr116Status.Downloading ->
        stringResource(Res.string.jot_ring_downloading, status.memo, status.memos, "${(status.fraction * 100).toInt()}%")
}

@Composable
internal fun Sr116StatusDot(status: Sr116Status, modifier: Modifier = Modifier) {
    val colors = IndexTheme.colors
    val color = when (status) {
        is Sr116Status.Connected, is Sr116Status.Downloading -> Live
        Sr116Status.Searching -> colors.primary
        Sr116Status.NotSetUp -> colors.outline
    }
    Box(modifier.size(8.dp).clip(CircleShape).background(color))
}

@Composable
fun Sr116RingSection(modifier: Modifier = Modifier) {
    val colors = IndexTheme.colors
    val service = koinInject<Sr116RingService>()
    val status by service.status.collectAsState()
    val saved by service.savedRing.collectAsState()
    val scope = rememberCoroutineScope()
    val permissionRequester = koinInject<PermissionRequester>()
    val uiContext = rememberUiContext()
    var searching by remember { mutableStateOf(false) }
    var notFound by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainer)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Sr116StatusDot(status)
            Text(
                saved?.name ?: sr116StatusText(status, null),
                color = colors.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
        }
        if (saved != null) {
            Spacer(Modifier.height(4.dp))
            Text(sr116StatusText(status, saved?.name), color = colors.onSurfaceVariant, fontSize = 14.sp)
        }
        Spacer(Modifier.height(10.dp))
        Text(stringResource(Res.string.jot_ring_how), color = colors.onSurfaceVariant, fontSize = 14.sp)
        if (notFound) {
            Spacer(Modifier.height(8.dp))
            Text(stringResource(Res.string.jot_ring_not_found), color = colors.primary, fontSize = 14.sp)
        }
        Spacer(Modifier.height(14.dp))
        if (saved == null) {
            Button(
                onClick = {
                    searching = true
                    notFound = false
                    scope.launch {
                        notFound = !service.setUp()
                        searching = false
                        if (!notFound && uiContext != null && !permissionRequester.hasPermission(Permission.SpeechRecognizer)) {
                            permissionRequester.requestPermission(Permission.SpeechRecognizer, uiContext)
                        }
                    }
                },
                enabled = !searching,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = colors.onSurface, contentColor = colors.surface),
                modifier = Modifier.fillMaxWidth().height(50.dp),
            ) {
                Text(
                    stringResource(if (searching) Res.string.jot_ring_setting_up else Res.string.jot_ring_set_up),
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                )
            }
        } else {
            TextButton(onClick = service::forget) {
                Text(stringResource(Res.string.jot_ring_forget), color = colors.onSurfaceVariant)
            }
        }
    }
}
