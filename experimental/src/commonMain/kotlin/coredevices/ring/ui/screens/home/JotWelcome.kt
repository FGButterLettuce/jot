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
import coredevices.ring.api.ClaudeCredentials
import coredevices.ring.ui.navigation.RingRoutes
import coredevices.ring.ui.theme.IndexTheme
import org.koin.compose.koinInject

private const val ACTION_BUTTON_SETUP_DONE = "jot.actionButtonSetupDone"

/**
 * Shown on the home feed until there is something in it: what Jot does, plus the two setup
 * steps (Claude key, Action Button) that have to be done before the first capture works.
 */
@Composable
internal fun JotWelcome(coreNav: CoreNav, modifier: Modifier = Modifier) {
    val colors = IndexTheme.colors
    val credentials = koinInject<ClaudeCredentials>()
    val settings = koinInject<Settings>()
    val apiKey by credentials.apiKey.collectAsState()
    var actionButtonDone by remember { mutableStateOf(settings.getBoolean(ACTION_BUTTON_SETUP_DONE, false)) }
    var showActionButtonHelp by remember { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            modifier = Modifier
                .size(96.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier.size(64.dp).clip(CircleShape).background(colors.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Mic, contentDescription = null, tint = colors.onPrimary, modifier = Modifier.size(30.dp))
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(
            "What's on your mind?",
            color = colors.onSurface,
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.5).sp,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            "Press the Action Button or hold the mic, then just say it. Jot files it as a note, a reminder, a timer or an answer.",
            color = colors.onSurfaceVariant,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            textAlign = TextAlign.Center,
        )

        if (apiKey == null || !actionButtonDone) {
            Spacer(Modifier.height(36.dp))
            Text(
                "SET UP",
                color = colors.onSurfaceVariant,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.2.sp,
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, bottom = 10.dp),
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(colors.surfaceContainer),
            ) {
                SetupRow(
                    step = 1,
                    title = "Add your Claude API key",
                    subtitle = "Claude turns what you say into notes and reminders.",
                    done = apiKey != null,
                    onClick = { coreNav.navigateTo(RingRoutes.Settings) },
                )
                Box(Modifier.fillMaxWidth().padding(start = 64.dp).height(1.dp).background(colors.outlineVariant.copy(alpha = 0.5f)))
                SetupRow(
                    step = 2,
                    title = "Put Jot on the Action Button",
                    subtitle = "One press to start capturing, from anywhere.",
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
            title = { Text("Action Button") },
            text = {
                Text(
                    "1. Open the Settings app → Action Button.\n" +
                        "2. Swipe to Shortcut, tap Choose a Shortcut.\n" +
                        "3. Under Jot, pick Capture Thought.\n\n" +
                        "If Jot isn't listed yet, open Jot once more and wait a minute. You can also make a " +
                        "shortcut that opens the link jot://capture.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    settings.putBoolean(ACTION_BUTTON_SETUP_DONE, true)
                    actionButtonDone = true
                    showActionButtonHelp = false
                }) { Text("Done") }
            },
            dismissButton = {
                TextButton(onClick = { showActionButtonHelp = false }) { Text("Later") }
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
                Icon(Icons.Default.Check, contentDescription = "Done", tint = colors.onPrimary, modifier = Modifier.size(18.dp))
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
