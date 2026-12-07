package coredevices.ring.ui.screens.home

import CoreNav
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coreapp.ring.generated.resources.Res
import coreapp.ring.generated.resources.jot_home_items
import coreapp.ring.generated.resources.jot_home_notes
import coreapp.ring.generated.resources.jot_home_processing
import coreapp.ring.generated.resources.jot_home_recent
import coreapp.ring.generated.resources.jot_home_see_all
import coreapp.ring.generated.resources.jot_home_settings
import coreapp.ring.generated.resources.jot_home_up_next
import coreapp.ring.generated.resources.jot_ring_syncing_hint
import coreapp.ring.generated.resources.jot_ring_syncing_memo
import coreapp.ring.generated.resources.jot_ring_syncing_title
import coredevices.ring.data.entity.room.indexfeed.CachedItem
import coredevices.ring.service.indexfeed.DefaultListsBootstrap.Companion.LIST_TODOS_ID
import coredevices.ring.sr116.Sr116RingService
import coredevices.ring.sr116.Sr116Status
import coredevices.ring.ui.components.chat.IndexComposeBarHost
import coredevices.ring.ui.navigation.RingRoutes
import coredevices.ring.ui.screens.settings.Sr116StatusDot
import coredevices.ring.ui.screens.settings.sr116StatusText
import coredevices.ring.ui.theme.IndexTheme
import coredevices.ring.ui.viewmodel.IndexFeedViewModel
import coredevices.ring.ui.viewmodel.IndexFeedViewModel.UiState.NotesList
import coredevices.ring.ui.viewmodel.IndexFeedViewModel.UiState.RecordingPeek
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

/**
 * Jot's only top-level screen, laid out like Habigram's Today: a dated title, the ring's state,
 * what's due, notes, and what was captured recently, with the mic bar at the bottom.
 */
@Composable
fun JotHomeScreen(
    coreNav: CoreNav,
    settingsBadge: Boolean,
    extraActions: @Composable RowScope.() -> Unit = {},
) {
    val vm = koinViewModel<IndexFeedViewModel>()
    val state by vm.state.collectAsStateWithLifecycle()
    val ring = koinInject<Sr116RingService>()
    val ringStatus by ring.status.collectAsState()
    val savedRing by ring.savedRing.collectAsState()
    val colors = IndexTheme.colors

    val empty = state.recordings.isEmpty() && state.pendingTransfers.isEmpty() && state.totalTodos == 0 &&
        state.notesLists.isEmpty() && state.answersPreview.isEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars).only(WindowInsetsSides.Bottom)),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(bottom = 16.dp),
        ) {
            item("header") {
                Header(
                    settingsBadge = settingsBadge,
                    onSettings = { coreNav.navigateTo(RingRoutes.Settings) },
                    extraActions = extraActions,
                )
            }
            item("ring") {
                val status = ringStatus
                if (status is Sr116Status.Downloading) {
                    SyncCard(status)
                } else {
                    RingPill(
                        text = sr116StatusText(status, savedRing?.name),
                        status = status,
                        onClick = { coreNav.navigateTo(RingRoutes.Settings) },
                    )
                }
            }
            if (empty) {
                item("welcome") { JotWelcome(coreNav) }
            } else {
                todos(state.todosPreview, state.totalTodos, coreNav, onToggle = { vm.toggleDoneById(it.firestoreId) })
                notes(state.notesLists, coreNav)
                recent(state.recordings, coreNav)
            }
        }
        IndexComposeBarHost(
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 10.dp),
            onTextSubmit = vm::submitText,
        )
    }
}

@Composable
private fun Header(settingsBadge: Boolean, onSettings: () -> Unit, extraActions: @Composable RowScope.() -> Unit) {
    val colors = IndexTheme.colors
    val today = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault()).date
    val eyebrow = "${today.dayOfWeek.name}, ${today.month.name} ${today.day}"
    Column(Modifier.padding(start = 20.dp, end = 16.dp, top = 12.dp)) {
        Text(eyebrow, color = colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Jot",
                color = colors.onSurface,
                fontSize = 44.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = (-1.5).sp,
                modifier = Modifier.weight(1f),
            )
            extraActions()
            Box(
                modifier = Modifier
                    .size(46.dp)
                    .clip(CircleShape)
                    .background(colors.surfaceContainerHigh)
                    .clickable(onClick = onSettings),
                contentAlignment = Alignment.Center,
            ) {
                BadgedBox(badge = { if (settingsBadge) Badge() }) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(Res.string.jot_home_settings),
                        tint = colors.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RingPill(text: String, status: Sr116Status, onClick: () -> Unit) {
    val colors = IndexTheme.colors
    Row(
        modifier = Modifier
            .padding(start = 16.dp, top = 10.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(50))
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Sr116StatusDot(status)
        Text(text, color = colors.onSurface, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SyncCard(status: Sr116Status.Downloading) {
    val colors = IndexTheme.colors
    val progress by animateFloatAsState(status.fraction, animationSpec = tween(400))
    val pulse by rememberInfiniteTransition().animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 6.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainer)
            .padding(18.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(10.dp).alpha(pulse).clip(CircleShape).background(colors.primary),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(Res.string.jot_ring_syncing_title),
                color = colors.onSurface,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${(status.fraction * 100).toInt()}%",
                color = colors.primary,
                fontSize = 22.sp,
                fontWeight = FontWeight.Black,
            )
        }
        Spacer(Modifier.height(14.dp))
        Box(
            Modifier
                .fillMaxWidth()
                .height(10.dp)
                .clip(RoundedCornerShape(50))
                .background(colors.surfaceContainerHigh),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(progress)
                    .height(10.dp)
                    .clip(RoundedCornerShape(50))
                    .background(colors.primary),
            )
        }
        Spacer(Modifier.height(10.dp))
        Row {
            Text(
                stringResource(Res.string.jot_ring_syncing_memo, status.memo, status.memos),
                color = colors.onSurface,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                stringResource(Res.string.jot_ring_syncing_hint),
                color = colors.onSurfaceVariant,
                fontSize = 14.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SectionTitle(title: String, onSeeAll: (() -> Unit)?) {
    val colors = IndexTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            title.uppercase(),
            color = colors.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
            modifier = Modifier.weight(1f),
        )
        if (onSeeAll != null) {
            Text(
                stringResource(Res.string.jot_home_see_all),
                color = colors.onSurfaceVariant,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable(onClick = onSeeAll),
            )
        }
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val colors = IndexTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainer)
            .border(1.dp, colors.outlineVariant, RoundedCornerShape(22.dp)),
    ) { content() }
}

private fun LazyListScope.todos(
    todos: List<CachedItem>,
    total: Int,
    coreNav: CoreNav,
    onToggle: (CachedItem) -> Unit,
) {
    if (todos.isEmpty()) return
    item("todos-title") {
        SectionTitle(stringResource(Res.string.jot_home_up_next)) {
            coreNav.navigateTo(RingRoutes.ObjectDetails(LIST_TODOS_ID))
        }
    }
    item("todos") {
        Card {
            todos.forEachIndexed { i, todo ->
                if (i > 0) Divider()
                TodoRow(todo, onToggle = { onToggle(todo) }, onOpen = {
                    coreNav.navigateTo(RingRoutes.ObjectDetails(todo.firestoreId))
                })
            }
        }
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().padding(start = 58.dp).height(1.dp).background(IndexTheme.colors.outlineVariant))
}

@Composable
private fun TodoRow(todo: CachedItem, onToggle: () -> Unit, onOpen: () -> Unit) {
    val colors = IndexTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .then(
                    if (todo.done) Modifier.background(colors.primary)
                    else Modifier.border(2.dp, colors.outline, CircleShape)
                )
                .clickable(onClick = onToggle),
            contentAlignment = Alignment.Center,
        ) {
            if (todo.done) Icon(Icons.Default.Check, null, tint = colors.onPrimary, modifier = Modifier.size(16.dp))
        }
        Spacer(Modifier.width(16.dp))
        Text(
            todo.title,
            color = colors.onSurface,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        todo.dueAt?.let {
            Spacer(Modifier.width(8.dp))
            Text(formatDue(it), color = colors.onSurfaceVariant, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

private fun LazyListScope.notes(lists: List<NotesList>, coreNav: CoreNav) {
    if (lists.isEmpty()) return
    item("notes-title") {
        SectionTitle(stringResource(Res.string.jot_home_notes)) { coreNav.navigateTo(RingRoutes.AllLists) }
    }
    item("notes") {
        Card {
            lists.forEachIndexed { i, notes ->
                if (i > 0) Divider()
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { coreNav.navigateTo(RingRoutes.ObjectDetails(notes.list.firestoreId)) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(notes.list.icon, fontSize = 20.sp, modifier = Modifier.width(42.dp))
                    Text(
                        notes.list.title,
                        color = IndexTheme.colors.onSurface,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        stringResource(Res.string.jot_home_items, notes.items.size),
                        color = IndexTheme.colors.onSurfaceVariant,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

private fun LazyListScope.recent(recordings: List<RecordingPeek>, coreNav: CoreNav) {
    if (recordings.isEmpty()) return
    item("recent-title") {
        SectionTitle(stringResource(Res.string.jot_home_recent)) { coreNav.navigateTo(RingRoutes.FullFeed) }
    }
    items(recordings.take(6), key = { "recent-${it.recording.id}" }) { peek ->
        CaptureCard(peek) { coreNav.navigateTo(RingRoutes.RecordingDetails(peek.recording.id)) }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun CaptureCard(peek: RecordingPeek, onClick: () -> Unit) {
    val colors = IndexTheme.colors
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .clip(RoundedCornerShape(22.dp))
            .background(colors.surfaceContainer)
            .clickable(onClick = onClick)
            .padding(18.dp),
    ) {
        Text(
            peek.transcription.ifBlank { stringResource(Res.string.jot_home_processing) },
            color = colors.onSurface,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        val chip = peek.actionError ?: peek.primaryChip
        if (chip.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(
                chip,
                color = if (peek.actionError != null) colors.error else colors.onPrimaryContainer,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (peek.actionError != null) colors.errorContainer else colors.primaryContainer)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
    }
}
