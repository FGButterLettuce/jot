package coredevices.ring.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import coredevices.ring.api.ClaudeCredentials
import org.koin.compose.koinInject

private const val CLAUDE_KEYS_URL = "https://platform.claude.com/settings/keys"

/** Settings row + dialog for the user's own Claude API key (stored in the Keychain). */
@Composable
fun ClaudeKeySection() {
    val credentials = koinInject<ClaudeCredentials>()
    val apiKey by credentials.apiKey.collectAsState()
    var editing by remember { mutableStateOf(false) }

    SettingsRow(
        title = "Claude API key",
        subtitle = apiKey?.let { "Connected (…${it.takeLast(4)}). Recordings are processed by Claude on your key." }
            ?: "Not set. Needed to turn recordings into notes, reminders and answers.",
        onClick = { editing = true },
    )

    if (editing) {
        ClaudeKeyDialog(
            hasKey = apiKey != null,
            onSave = { credentials.save(it); editing = false },
            onRemove = { credentials.clear(); editing = false },
            onDismiss = { editing = false },
        )
    }
}

@Composable
private fun ClaudeKeyDialog(
    hasKey: Boolean,
    onSave: (String) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit,
) {
    var input by remember { mutableStateOf("") }
    val uriHandler = LocalUriHandler.current
    val looksValid = input.trim().startsWith("sk-ant-")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Claude API key") },
        text = {
            Column {
                Text(
                    "Paste a key from platform.claude.com. It stays in this iPhone's Keychain and is only " +
                        "sent to Anthropic. Usage is billed to your Claude Console account (about a cent per recording).",
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("sk-ant-…") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = input.isNotBlank() && !looksValid,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = { uriHandler.openUrlSafely(CLAUDE_KEYS_URL) }) {
                    Text("Get a key")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = looksValid, onClick = { onSave(input) }) { Text("Save") }
        },
        dismissButton = {
            if (hasKey) {
                TextButton(onClick = onRemove) { Text("Remove key") }
            } else {
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        },
    )
}
