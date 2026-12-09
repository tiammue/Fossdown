package com.fossdown.ui.edit

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat as AndroidDateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.CalendarToday
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.fossdown.R
import com.fossdown.data.DisplayUnit
import com.fossdown.data.EventMode
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.data.WeekDotMode
import com.fossdown.domain.ProgressCalculator
import com.fossdown.ui.components.EventProgressCard
import com.fossdown.ui.components.availableIconKeys
import com.fossdown.ui.components.iconForKey
import kotlinx.coroutines.delay
import java.text.DateFormat
import java.util.Calendar
import java.util.concurrent.TimeUnit

private val accentChoices = listOf(
    0xFF7CFFB2, 0xFF4FC3F7, 0xFFFF6B6B, 0xFFFFD166, 0xFFC792EA,
    0xFFFF9F1C, 0xFF2EC4B6, 0xFF80ED99, 0xFF5E60CE, 0xFFFFFFFF
)
private val backgroundChoices = listOf(
    0xFF121212, 0xFF1B2430, 0xFF0E0E0E, 0xFF1C1C1E,
    0xFF102A43, 0xFF2B2118, 0xFF1E1B2E, 0xFFF7F4EF, 0xFFFFFFFF
)

private val timerPresets: List<Pair<String, Long>> = listOf(
    "15m" to TimeUnit.MINUTES.toMillis(15),
    "1h" to TimeUnit.HOURS.toMillis(1),
    "6h" to TimeUnit.HOURS.toMillis(6),
    "24h" to TimeUnit.DAYS.toMillis(1),
    "7d" to TimeUnit.DAYS.toMillis(7),
    "30d" to TimeUnit.DAYS.toMillis(30)
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditEventScreen(
    viewModel: EditEventViewModel,
    onDone: () -> Unit,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val dateFormat = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
    val dateTimeFormat = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    var confirmDelete by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* User choice respected; NotificationHelper gracefully handles denied state. */ }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    val fastTick = state.mode == EventMode.TIMER ||
        state.displayUnit == DisplayUnit.HOURS ||
        state.displayUnit == DisplayUnit.DAYS_HOURS
    LaunchedEffect(lifecycleOwner, fastTick) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                nowMillis = System.currentTimeMillis()
                delay(if (fastTick) 1_000L else 15_000L)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.id > 0) "Edit event" else "New event") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (state.id > 0) {
                        IconButton(
                            onClick = { confirmDelete = true },
                            enabled = !state.isSaving
                        ) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = stringResource(R.string.delete)
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.save(onDone) },
                        enabled = state.loaded && !state.isSaving && !state.isEndBeforeStart
                    ) {
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.save)
                        )
                    }
                }
            )
        }
    ) { padding ->
        if (!state.loaded) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val previewEvent = remember(state) { state.toProgressEvent() }
        val previewSnapshot = remember(previewEvent, nowMillis) {
            ProgressCalculator.snapshot(previewEvent, nowMillis)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Sticky live preview so theme/color/style changes stay visible while scrolling.
            Surface(
                color = MaterialTheme.colorScheme.background,
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                        EventProgressCard(
                            event = previewEvent,
                            snapshot = previewSnapshot,
                            compact = true
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SectionLabel("Basics")
                OutlinedTextField(
                    value = state.title,
                    onValueChange = { viewModel.update { s -> s.copy(title = it) } },
                    label = { Text("Title") },
                    placeholder = { Text("e.g. Summer vacation") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EventMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.mode == mode,
                            onClick = { viewModel.selectMode(mode) },
                            label = {
                                Text(
                                    when (mode) {
                                        EventMode.COUNTDOWN -> stringResource(R.string.countdown)
                                        EventMode.COUNT_UP -> stringResource(R.string.count_up)
                                        EventMode.TIMER -> stringResource(R.string.timer)
                                    }
                                )
                            }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel("Schedule")

                if (state.mode == EventMode.TIMER) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        timerPresets.forEach { (label, duration) ->
                            AssistChip(
                                onClick = { viewModel.applyTimerDuration(duration) },
                                label = { Text("+$label") }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    DateFieldCard(
                        label = "Start",
                        value = if (state.allDay) {
                            dateFormat.format(state.startMillis)
                        } else {
                            dateTimeFormat.format(state.startMillis)
                        },
                        allDay = state.allDay,
                        isError = false,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            pickDateTime(context, state.startMillis, state.allDay) { millis ->
                                viewModel.update { it.copy(startMillis = millis) }
                            }
                        }
                    )

                    if (state.requiresEnd) {
                        DateFieldCard(
                            label = if (state.mode == EventMode.TIMER) "Ends at" else "End",
                            value = if (state.allDay) {
                                dateFormat.format(state.endMillis)
                            } else {
                                dateTimeFormat.format(state.endMillis)
                            },
                            allDay = state.allDay,
                            isError = state.isEndBeforeStart,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                pickDateTime(context, state.endMillis, state.allDay) { millis ->
                                    viewModel.update { it.copy(endMillis = millis) }
                                }
                            }
                        )
                    }
                }

                if (state.isEndBeforeStart) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.error.copy(alpha = 0.14f))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.end_before_start_error),
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (state.mode == EventMode.COUNT_UP) {
                    SwitchRow(
                        label = "Open-ended count up",
                        checked = !state.hasEnd,
                        onCheckedChange = { open -> viewModel.update { it.copy(hasEnd = !open) } }
                    )
                }

                if (state.mode != EventMode.TIMER) {
                    SwitchRow(
                        label = "All-day event",
                        checked = state.allDay,
                        onCheckedChange = viewModel::setAllDay
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel("Display")

                FieldCaption("Primary unit")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DisplayUnit.entries.forEach { unit ->
                        FilterChip(
                            selected = state.displayUnit == unit,
                            onClick = {
                                viewModel.update { s ->
                                    s.copy(
                                        displayUnit = unit,
                                        remainingUnits = s.remainingUnits.filter { it != unit }
                                    )
                                }
                            },
                            label = { Text(unitLabel(unit)) }
                        )
                    }
                }

                FieldCaption("Extra lines (up to 2)")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DisplayUnit.entries.forEach { unit ->
                        if (unit == state.displayUnit) return@forEach
                        FilterChip(
                            selected = unit in state.remainingUnits,
                            onClick = { viewModel.toggleRemainingUnit(unit) },
                            label = { Text(unitLabel(unit)) }
                        )
                    }
                }

                if (state.displayUnit == DisplayUnit.WEEKS || DisplayUnit.WEEKS in state.remainingUnits) {
                    SwitchRow(
                        label = "Weeks with 1 decimal",
                        checked = state.weeksOneDecimal,
                        onCheckedChange = { checked ->
                            viewModel.update { it.copy(weeksOneDecimal = checked) }
                        }
                    )
                }

                FieldCaption("Progress style")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ProgressStyle.entries.forEach { style ->
                        FilterChip(
                            selected = state.progressStyle == style,
                            onClick = { viewModel.update { it.copy(progressStyle = style) } },
                            label = {
                                Text(
                                    when (style) {
                                        ProgressStyle.BAR -> "Bar"
                                        ProgressStyle.DOTS -> "Dots"
                                        ProgressStyle.CIRCLE -> "Circle"
                                        ProgressStyle.SEGMENTS -> "Segments"
                                    }
                                )
                            }
                        )
                    }
                }

                if (state.displayUnit == DisplayUnit.WEEKS && state.progressStyle == ProgressStyle.DOTS) {
                    FieldCaption("Current week dot")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        WeekDotMode.entries.forEach { mode ->
                            FilterChip(
                                selected = state.weekDotMode == mode,
                                onClick = { viewModel.update { it.copy(weekDotMode = mode) } },
                                label = {
                                    Text(
                                        when (mode) {
                                            WeekDotMode.GREY_UNTIL_DONE -> "Grey until done"
                                            WeekDotMode.PARTIAL -> "Partial fill"
                                        }
                                    )
                                }
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel("Appearance")

                FieldCaption("Theme")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ThemeStyle.entries.forEach { theme ->
                        FilterChip(
                            selected = state.theme == theme,
                            onClick = { viewModel.update { it.copy(theme = theme) } },
                            label = {
                                Text(
                                    when (theme) {
                                        ThemeStyle.SWISS -> "Swiss"
                                        ThemeStyle.MINIMAL -> "Minimal"
                                        ThemeStyle.AQUA -> "Aqua"
                                        ThemeStyle.GRID -> "Grid"
                                        ThemeStyle.RETRO -> "Retro OS"
                                    }
                                )
                            }
                        )
                    }
                }

                FieldCaption("Accent color")
                ColorRow(accentChoices, state.accentColor) { color ->
                    viewModel.update { it.copy(accentColor = color) }
                }

                FieldCaption("Background color")
                ColorRow(backgroundChoices, state.backgroundColor) { color ->
                    val text = if (isLight(color)) 0xFF111111 else 0xFFFFFFFF
                    viewModel.update { it.copy(backgroundColor = color, textColor = text) }
                }

                FieldCaption("Icon")
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    availableIconKeys.forEach { key ->
                        FilterChip(
                            selected = state.iconKey == key,
                            onClick = { viewModel.update { it.copy(iconKey = key, showIcon = true) } },
                            leadingIcon = {
                                Icon(
                                    imageVector = iconForKey(key),
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            label = { Text(key.replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }

                SwitchRow(
                    label = "Show icon",
                    checked = state.showIcon,
                    onCheckedChange = { checked -> viewModel.update { it.copy(showIcon = checked) } }
                )

                if (state.progressStyle != ProgressStyle.DOTS) {
                    SwitchRow(
                        label = when (state.progressStyle) {
                            ProgressStyle.CIRCLE -> "Rounded stroke"
                            else -> "Rounded progress bar"
                        },
                        checked = state.barRounded,
                        onCheckedChange = { checked -> viewModel.update { it.copy(barRounded = checked) } }
                    )
                }

                if (state.requiresEnd) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SectionLabel("Reminders")
                    if (state.mode != EventMode.COUNT_UP) {
                        SwitchRow(
                            label = "Remind 1 day before",
                            checked = state.notifyDayBefore,
                            onCheckedChange = { checked ->
                                if (checked) requestNotificationPermissionIfNeeded()
                                viewModel.update { it.copy(notifyDayBefore = checked) }
                            }
                        )
                    }
                    SwitchRow(
                        label = "Notify when complete",
                        checked = state.notifyOnComplete,
                        onCheckedChange = { checked ->
                            if (checked) requestNotificationPermissionIfNeeded()
                            viewModel.update { it.copy(notifyOnComplete = checked) }
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                SectionLabel("Notes")
                OutlinedTextField(
                    value = state.notes,
                    onValueChange = { viewModel.update { s -> s.copy(notes = it) } },
                    label = { Text("Notes") },
                    placeholder = { Text("Optional context shown on your card") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2
                )

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.delete_event_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.delete_event_body,
                        state.title.ifBlank { "Untitled" }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        viewModel.delete(onDone)
                    }
                ) {
                    Text(
                        stringResource(R.string.delete),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold
    )
}

@Composable
private fun FieldCaption(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun SwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun DateFieldCard(
    label: String,
    value: String,
    allDay: Boolean,
    isError: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val borderColor = if (isError) scheme.error else scheme.outline
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(scheme.surface)
            .border(1.dp, borderColor, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = if (allDay) Icons.Outlined.CalendarToday else Icons.Outlined.Schedule,
                contentDescription = null,
                tint = if (isError) scheme.error else scheme.primary,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isError) scheme.error else scheme.onSurfaceVariant
            )
        }
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            color = scheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ColorRow(colors: List<Long>, selected: Long, onSelect: (Long) -> Unit) {
    val outline = MaterialTheme.colorScheme.outline
    val primary = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        colors.forEach { color ->
            val isSelected = selected == color
            val light = isLight(color)
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(Color(color))
                    .border(
                        width = if (isSelected) 2.5.dp else 1.dp,
                        color = if (isSelected) primary else outline.copy(alpha = 0.6f),
                        shape = CircleShape
                    )
                    .clickable { onSelect(color) },
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = if (light) Color(0xFF111111) else Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

private fun unitLabel(unit: DisplayUnit): String = when (unit) {
    DisplayUnit.DAYS -> "Days"
    DisplayUnit.WEEKS -> "Weeks"
    DisplayUnit.HOURS -> "Hours"
    DisplayUnit.DAYS_HOURS -> "Days + hours"
    DisplayUnit.PERCENT -> "Percent"
}

private fun isLight(color: Long): Boolean {
    val c = Color(color)
    val luminance = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    return luminance > 0.65f
}

private fun pickDateTime(
    context: android.content.Context,
    initial: Long,
    allDay: Boolean,
    onPicked: (Long) -> Unit
) {
    val cal = Calendar.getInstance().apply { timeInMillis = initial }
    DatePickerDialog(
        context,
        { _, y, m, d ->
            cal.set(Calendar.YEAR, y)
            cal.set(Calendar.MONTH, m)
            cal.set(Calendar.DAY_OF_MONTH, d)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            if (allDay) {
                cal.set(Calendar.HOUR_OF_DAY, 0)
                cal.set(Calendar.MINUTE, 0)
                onPicked(cal.timeInMillis)
            } else {
                TimePickerDialog(
                    context,
                    { _, hour, minute ->
                        cal.set(Calendar.HOUR_OF_DAY, hour)
                        cal.set(Calendar.MINUTE, minute)
                        cal.set(Calendar.SECOND, 0)
                        cal.set(Calendar.MILLISECOND, 0)
                        onPicked(cal.timeInMillis)
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    AndroidDateFormat.is24HourFormat(context)
                ).show()
            }
        },
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH),
        cal.get(Calendar.DAY_OF_MONTH)
    ).show()
}
