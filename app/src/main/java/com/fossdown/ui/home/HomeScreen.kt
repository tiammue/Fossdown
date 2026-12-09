package com.fossdown.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SystemUpdateAlt
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fossdown.R
import com.fossdown.data.EventFilter
import com.fossdown.data.EventSortOrder
import com.fossdown.data.ProgressEvent
import com.fossdown.domain.ProgressCalculator
import com.fossdown.domain.ProgressSnapshot
import com.fossdown.ui.components.EventProgressCard
import com.fossdown.update.AppUpdate
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    onAdd: () -> Unit,
    onOpen: (Long) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val updateState by viewModel.updateState.collectAsStateWithLifecycle()
    val scheme = MaterialTheme.colorScheme
    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    var menuOpen by remember { mutableStateOf(false) }
    var sortMenuOpen by remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val fastTick = remember(uiState.events) { ProgressCalculator.needsFrequentTick(uiState.events) }
    LaunchedEffect(lifecycleOwner, fastTick) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(if (fastTick) 1_000L else 30_000L)
            }
        }
    }

    val eventPairs: List<Pair<ProgressEvent, ProgressSnapshot>> = remember(uiState.events, nowMillis) {
        uiState.events.map { it to ProgressCalculator.snapshot(it, nowMillis) }
    }

    val activeCount = remember(eventPairs) { eventPairs.count { !it.second.isComplete } }
    val completedCount = remember(eventPairs) { eventPairs.count { it.second.isComplete } }

    val visibleEvents = remember(eventPairs, uiState.preferences.filter, uiState.preferences.sortOrder) {
        val filtered = when (uiState.preferences.filter) {
            EventFilter.ALL -> eventPairs
            EventFilter.ACTIVE -> eventPairs.filter { !it.second.isComplete }
            EventFilter.COMPLETED -> eventPairs.filter { it.second.isComplete }
        }
        when (uiState.preferences.sortOrder) {
            EventSortOrder.NEWEST -> filtered.sortedByDescending { it.first.createdAt }
            EventSortOrder.SOONEST -> filtered.sortedWith(
                compareBy<Pair<ProgressEvent, ProgressSnapshot>>(
                    { it.second.isComplete },
                    { it.first.endEpochMillis == null },
                    { it.second.remainingMillis }
                )
            )
            EventSortOrder.TITLE -> filtered.sortedBy { it.first.title.lowercase() }
        }
    }

    val availableUpdate = when (val state = updateState) {
        is UpdateUiState.Available -> state.update
        is UpdateUiState.Downloading -> state.update
        is UpdateUiState.Installing -> state.update
        is UpdateUiState.NeedsPermission -> state.update
        is UpdateUiState.Error -> state.update
        else -> null
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                scrollBehavior = scrollBehavior,
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineMedium
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (uiState.events.size > 1) {
                        Box {
                            IconButton(onClick = { sortMenuOpen = true }) {
                                Icon(
                                    Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.sort_events)
                                )
                            }
                            DropdownMenu(
                                expanded = sortMenuOpen,
                                onDismissRequest = { sortMenuOpen = false }
                            ) {
                                EventSortOrder.entries.forEach { order ->
                                    val selected = uiState.preferences.sortOrder == order
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                when (order) {
                                                    EventSortOrder.NEWEST -> stringResource(R.string.sort_newest)
                                                    EventSortOrder.SOONEST -> stringResource(R.string.sort_soonest)
                                                    EventSortOrder.TITLE -> stringResource(R.string.sort_title)
                                                }
                                            )
                                        },
                                        trailingIcon = if (selected) {
                                            { Icon(Icons.Rounded.Check, contentDescription = null) }
                                        } else {
                                            null
                                        },
                                        onClick = {
                                            sortMenuOpen = false
                                            viewModel.setSortOrder(order)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.more_options)
                            )
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.check_for_updates)) },
                                onClick = {
                                    menuOpen = false
                                    viewModel.checkForUpdates(manual = true)
                                },
                                leadingIcon = {
                                    Icon(Icons.Rounded.SystemUpdateAlt, contentDescription = null)
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        stringResource(
                                            R.string.version_label,
                                            viewModel.currentVersion
                                        )
                                    )
                                },
                                onClick = { menuOpen = false },
                                enabled = false
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = scheme.background,
                    scrolledContainerColor = scheme.surface
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAdd,
                shape = CircleShape,
                containerColor = scheme.primary,
                contentColor = scheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.add_event))
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            scheme.background,
                            scheme.surfaceVariant.copy(alpha = 0.28f),
                            scheme.background
                        )
                    )
                )
                .padding(padding)
        ) {
            when {
                uiState.isLoading -> {
                    CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                }
                uiState.events.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.HourglassEmpty,
                            contentDescription = null,
                            tint = scheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = stringResource(R.string.no_events),
                            textAlign = TextAlign.Center,
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Button(onClick = onAdd) {
                            Text(stringResource(R.string.create_event))
                        }
                    }
                }
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        if (availableUpdate != null) {
                            item(key = "update_banner") {
                                UpdateBanner(
                                    version = availableUpdate.versionName,
                                    downloading = updateState is UpdateUiState.Downloading,
                                    progress = (updateState as? UpdateUiState.Downloading)?.progress,
                                    onInstall = { viewModel.installUpdate(availableUpdate) }
                                )
                            }
                        }

                        if (!uiState.preferences.widgetTipDismissed) {
                            item(key = "widget_tip") {
                                WidgetTipCard(onDismiss = viewModel::dismissWidgetTip)
                            }
                        }

                        if (completedCount > 0 || uiState.preferences.filter != EventFilter.ALL) {
                            item(key = "filter_row") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilterChip(
                                        selected = uiState.preferences.filter == EventFilter.ALL,
                                        onClick = { viewModel.setFilter(EventFilter.ALL) },
                                        label = {
                                            Text("${stringResource(R.string.filter_all)} (${uiState.events.size})")
                                        }
                                    )
                                    FilterChip(
                                        selected = uiState.preferences.filter == EventFilter.ACTIVE,
                                        onClick = { viewModel.setFilter(EventFilter.ACTIVE) },
                                        label = {
                                            Text("${stringResource(R.string.filter_active)} ($activeCount)")
                                        }
                                    )
                                    FilterChip(
                                        selected = uiState.preferences.filter == EventFilter.COMPLETED,
                                        onClick = { viewModel.setFilter(EventFilter.COMPLETED) },
                                        label = {
                                            Text("${stringResource(R.string.filter_completed)} ($completedCount)")
                                        }
                                    )
                                }
                            }
                        }

                        if (visibleEvents.isEmpty()) {
                            item(key = "empty_filter") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 40.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text(
                                        text = stringResource(R.string.no_matching_events),
                                        color = scheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodyLarge
                                    )
                                    OutlinedButton(onClick = { viewModel.setFilter(EventFilter.ALL) }) {
                                        Text(stringResource(R.string.show_all))
                                    }
                                }
                            }
                        } else {
                            items(visibleEvents, key = { it.first.id }) { (event, snapshot) ->
                                EventProgressCard(
                                    event = event,
                                    snapshot = snapshot,
                                    onClick = { onOpen(event.id) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }

                        item(key = "bottom_spacer") {
                            Spacer(modifier = Modifier.height(76.dp))
                        }
                    }
                }
            }

            if (!uiState.isLoading && uiState.events.isEmpty() && availableUpdate != null) {
                UpdateBanner(
                    version = availableUpdate.versionName,
                    downloading = updateState is UpdateUiState.Downloading,
                    progress = (updateState as? UpdateUiState.Downloading)?.progress,
                    onInstall = { viewModel.installUpdate(availableUpdate) },
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(16.dp)
                )
            }
        }
    }

    UpdateDialogs(updateState = updateState, viewModel = viewModel)
}

@Composable
private fun WidgetTipCard(onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surface)
            .border(1.dp, scheme.outlineVariant, RoundedCornerShape(16.dp))
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            imageVector = Icons.Rounded.Widgets,
            contentDescription = null,
            tint = scheme.primary,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = stringResource(R.string.widget_help),
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.dismiss),
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
private fun UpdateDialogs(updateState: UpdateUiState, viewModel: HomeViewModel) {
    when (val state = updateState) {
        is UpdateUiState.Checking -> {
            AlertDialog(
                onDismissRequest = viewModel::cancelUpdateOperation,
                title = { Text(stringResource(R.string.check_for_updates)) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text(stringResource(R.string.update_checking))
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::cancelUpdateOperation) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
        is UpdateUiState.UpToDate -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissUpdateMessage,
                title = { Text(stringResource(R.string.update_up_to_date_title)) },
                text = {
                    Text(stringResource(R.string.update_up_to_date_body, state.version))
                },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissUpdateMessage) {
                        Text(stringResource(R.string.ok))
                    }
                }
            )
        }
        is UpdateUiState.Error -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissUpdateMessage,
                title = { Text(stringResource(R.string.update_failed_title)) },
                text = { Text(state.message) },
                confirmButton = {
                    TextButton(onClick = viewModel::dismissUpdateMessage) {
                        Text(stringResource(R.string.ok))
                    }
                },
                dismissButton = {
                    state.update?.let { update ->
                        TextButton(onClick = { viewModel.installUpdate(update) }) {
                            Text(stringResource(R.string.retry_update))
                        }
                    }
                }
            )
        }
        is UpdateUiState.NeedsPermission -> {
            AlertDialog(
                onDismissRequest = viewModel::dismissUpdateMessage,
                title = { Text(stringResource(R.string.update_permission_title)) },
                text = { Text(stringResource(R.string.update_permission_body)) },
                confirmButton = {
                    TextButton(
                        onClick = {
                            viewModel.openInstallPermissionSettings()
                            viewModel.dismissUpdateMessage()
                        }
                    ) {
                        Text(stringResource(R.string.open_settings))
                    }
                },
                dismissButton = {
                    TextButton(onClick = viewModel::dismissUpdateMessage) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
        is UpdateUiState.Downloading -> {
            AlertDialog(
                onDismissRequest = {},
                title = {
                    Text(stringResource(R.string.update_downloading_title, state.update.versionName))
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(stringResource(R.string.update_downloading_body))
                        if (state.progress > 0f) {
                            LinearProgressIndicator(
                                progress = { state.progress.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text("${(state.progress * 100f).roundToInt()}%")
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = viewModel::cancelUpdateOperation) {
                        Text(stringResource(R.string.cancel))
                    }
                }
            )
        }
        is UpdateUiState.Installing -> {
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.update_installing_title)) },
                text = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.5.dp)
                        Text(stringResource(R.string.update_installing_body))
                    }
                },
                confirmButton = {}
            )
        }
        is UpdateUiState.Available -> {
            if (state.showDialog) {
                UpdateAvailableDialog(
                    update = state.update,
                    onInstall = { viewModel.installUpdate(state.update) },
                    onDismiss = viewModel::dismissUpdateMessage
                )
            }
        }
        UpdateUiState.Idle -> Unit
    }
}

@Composable
private fun UpdateAvailableDialog(
    update: AppUpdate,
    onInstall: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(stringResource(R.string.update_available_title, update.versionName))
        },
        text = {
            Box(
                modifier = Modifier
                    .heightIn(max = 260.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = update.body?.trim()?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.update_available_body)
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onInstall) {
                Text(stringResource(R.string.install_update))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.later))
            }
        }
    )
}

@Composable
private fun UpdateBanner(
    version: String,
    downloading: Boolean,
    progress: Float?,
    onInstall: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.primaryContainer)
            .clickable(enabled = !downloading, onClick = onInstall)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.SystemUpdateAlt,
                contentDescription = null,
                tint = scheme.onPrimaryContainer
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.update_available_title, version),
                    style = MaterialTheme.typography.titleMedium,
                    color = scheme.onPrimaryContainer
                )
                Text(
                    text = if (downloading) {
                        stringResource(R.string.update_downloading_body)
                    } else {
                        stringResource(R.string.update_banner_hint)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }
            if (!downloading) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = scheme.primary
                ) {
                    Text(
                        text = stringResource(R.string.install_update),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
        if (downloading && progress != null) {
            if (progress > 0f) {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
