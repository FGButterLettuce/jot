package coredevices.ring.ui.screens

import CoreNav
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coredevices.pebble.ui.IndexTabBadge
import coredevices.pebble.ui.TopBarParams
import coredevices.ring.database.Preferences
import coredevices.ring.service.recordings.RecordingProcessingQueue
import coredevices.ring.storage.RecordingStorage
import coredevices.ring.ui.screens.home.JotHomeScreen
import coredevices.ring.ui.theme.IndexThemeHost
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.io.buffered
import org.koin.compose.koinInject
import rememberOpenDocumentLauncher
import kotlin.time.Clock

@Composable
fun IndexScreen(coreNav: CoreNav, topBarParams: TopBarParams) {
    val recordingQueue = koinInject<RecordingProcessingQueue>()
    val recordingStorage = koinInject<RecordingStorage>()
    val prefs = koinInject<Preferences>()
    val isDebugEnabled by prefs.debugDetailsEnabled.collectAsStateWithLifecycle()
    val settingsBadgeCount by koinInject<IndexTabBadge>().count.collectAsState(0)
    val scope = rememberCoroutineScope()
    val launchWavImportDialog = rememberOpenDocumentLauncher {
        it?.firstOrNull()?.let { file ->
            val id = "imported-${Clock.System.now()}"
            scope.launch(Dispatchers.IO) {
                recordingStorage.openRecordingSink(
                    id = id,
                    sampleRate = 16000,
                    mimeType = "audio/wav",
                ).buffered().use { sink ->
                    file.source.buffered().use {
                        it.skip(44) // Skip WAV header
                        it.transferTo(sink)
                    }
                }
                recordingQueue.queueLocalAudioProcessing(id)
                topBarParams.showSnackbar("Imported WAV file")
            }
        }
    }
    IndexThemeHost {
        JotHomeScreen(
            coreNav = coreNav,
            settingsBadge = settingsBadgeCount > 0,
            extraActions = {
                if (isDebugEnabled) {
                    IconButton(
                        onClick = { launchWavImportDialog(listOf("audio/*")) },
                    ) {
                        Icon(Icons.Default.AudioFile, contentDescription = "Debug")
                    }
                }
            },
        )
    }
}
