package coredevices.ring.ui.screens.home

import CoreNav
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.russhwolf.settings.Settings
import coreapp.ring.generated.resources.Res
import coreapp.ring.generated.resources.jot_welcome_action_body
import coreapp.ring.generated.resources.jot_welcome_action_dialog_title
import coreapp.ring.generated.resources.jot_welcome_action_steps
import coreapp.ring.generated.resources.jot_welcome_action_title
import coreapp.ring.generated.resources.jot_welcome_body
import coreapp.ring.generated.resources.jot_welcome_claude_body
import coreapp.ring.generated.resources.jot_welcome_claude_title
import coreapp.ring.generated.resources.jot_welcome_later
import coreapp.ring.generated.resources.jot_welcome_ring_body
import coreapp.ring.generated.resources.jot_welcome_ring_title
import coreapp.ring.generated.resources.jot_welcome_set_up
import coreapp.ring.generated.resources.jot_welcome_title
import coreapp.util.generated.resources.done
import coredevices.ring.api.ClaudeCredentials
import coredevices.ring.sr116.Sr116RingService
import coredevices.ring.ui.navigation.RingRoutes
import coredevices.ring.ui.theme.IndexTheme
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import coreapp.util.generated.resources.Res as UtilRes

private const val ACTION_BUTTON_SETUP_DONE = "jot.actionButtonSetupDone"

/**
 * Shown on the home screen until there is something in it: what Jot does, plus the setup
 * steps (Claude key, ring, Action Button).
 */
@Composable
internal fun JotWelcome(coreNav: CoreNav, modifier: Modifier = Modifier) {
    val colors = IndexTheme.colors
    val credentials = koinInject<ClaudeCredentials>()
    val settings = koinInject<Settings>()
    val apiKey by credentials.apiKey.collectAsState()
    val savedRing by koinInject<Sr116RingService>().savedRing.collectAsState()
    var actionButtonDone by remember { mutableStateOf(settings.getBoolean(ACTION_BUTTON_SETUP_DONE, false)) }
    var showActionButtonHelp by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(48.dp))
        Box(
            modifier = Modifier.size(84.dp).clip(CircleShape).background(colors.onSurface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Mic, contentDescription = null, tint = colors.surface, modifier = Modifier.size(36.dp))
        }
        Spacer(Modifier.height(28.dp))
        Text(
            stringResource(Res.string.jot_welcome_title),
            color = colors.onSurface,
            fontSize = 30.sp,
            fontWeight = FontWeight.Black,
            letterSpacing = (-0.8).sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            stringResource(Res.string.jot_welcome_body),
            color = colors.onSurfaceVariant,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
        )

        if (apiKey == null || savedRing == null || !actionButtonDone) {
            Spacer(Modifier.height(36.dp))
            Text(
                stringResource(Res.string.jot_welcome_set_up).uppercase(),
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(colors.surfaceContainer),
            ) {
                SetupRow(
                    step = 1,
                    title = stringResource(Res.string.jot_welcome_claude_title),
                    subtitle = stringResource(Res.string.jot_welcome_claude_body),
                    done = apiKey != null,
                    onClick = { coreNav.navigateTo(RingRoutes.Settings) },
                )
                Box(Modifier.fillMaxWidth().padding(start = 64.dp).height(1.dp).background(colors.outlineVariant.copy(alpha = 0.5f)))
                SetupRow(
                    step = 2,
                    title = stringResource(Res.string.jot_welcome_ring_title),
                    subtitle = stringResource(Res.string.jot_welcome_ring_body),
                    done = savedRing != null,
                    onClick = { coreNav.navigateTo(RingRoutes.Settings) },
                )
                Box(Modifier.fillMaxWidth().padding(start = 64.dp).height(1.dp).background(colors.outlineVariant.copy(alpha = 0.5f)))
                SetupRow(
                    step = 3,
                    title = stringResource(Res.string.jot_welcome_action_title),
                    subtitle = stringResource(Res.string.jot_welcome_action_body),
                    done = actionButtonDone,
                    onClick = { showActionButtonHelp = true },
                )
            }
        }
        Spacer(Modifier.height(32.dp))
    }

    if (showActionButtonHelp) {
        AlertDialog(
            onDismissRequest = { showActionButtonHelp = false },
            title = { Text(stringResource(Res.string.jot_welcome_action_dialog_title)) },
            text = { Text(stringResource(Res.string.jot_welcome_action_steps)) },
            confirmButton = {
                TextButton(onClick = {
                    settings.putBoolean(ACTION_BUTTON_SETUP_DONE, true)
                    actionButtonDone = true
                    showActionButtonHelp = false
                }) { Text(stringResource(UtilRes.string.done)) }
            },
            dismissButton = {
                TextButton(onClick = { showActionButtonHelp = false }) { Text(stringResource(Res.string.jot_welcome_later)) }
            },
        )
    }
}

@Composable
private fun SetupRow(step: Int, title: String, subtitle: String, done: Boolean, onClick: () -> Unit) {
    val colors = IndexTheme.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .then(
                    if (done) Modifier.background(colors.primary)
                    else Modifier.border(1.5.dp, colors.outlineVariant, CircleShape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (done) {
                Icon(Icons.Default.Check, contentDescription = stringResource(UtilRes.string.done), tint = colors.onPrimary, modifier = Modifier.size(18.dp))
            } else {
                Text("$step", color = colors.onSurfaceVariant, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Column(Modifier.weight(1f)) {
            Text(title, color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(2.dp))
            Text(subtitle, color = colors.onSurfaceVariant, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}
