package com.fossdown.ui.edit

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fossdown.data.DisplayUnit
import com.fossdown.data.EventMode
import com.fossdown.data.EventRepository
import com.fossdown.data.ProgressEvent
import com.fossdown.data.ProgressStyle
import com.fossdown.data.ThemeStyle
import com.fossdown.data.WeekDotMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.concurrent.TimeUnit

private fun startOfDayMillis(millis: Long = System.currentTimeMillis()): Long {
    return Calendar.getInstance().apply {
        timeInMillis = millis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }.timeInMillis
}

data class EditEventUiState(
    val id: Long = 0,
    val title: String = "",
    val mode: EventMode = EventMode.COUNTDOWN,
    val startMillis: Long = startOfDayMillis(),
    val endMillis: Long = startOfDayMillis() + TimeUnit.DAYS.toMillis(30),
    val hasEnd: Boolean = true,
    val allDay: Boolean = true,
    val theme: ThemeStyle = ThemeStyle.MINIMAL,
    val accentColor: Long = 0xFF7CFFB2,
    val backgroundColor: Long = 0xFF121212,
    val textColor: Long = 0xFFFFFFFF,
    val displayUnit: DisplayUnit = DisplayUnit.DAYS,
    val remainingUnits: List<DisplayUnit> = emptyList(),
    val weeksOneDecimal: Boolean = false,
    val showIcon: Boolean = true,
    val iconKey: String = "flag",
    val progressStyle: ProgressStyle = ProgressStyle.BAR,
    val weekDotMode: WeekDotMode = WeekDotMode.PARTIAL,
    val barRounded: Boolean = true,
    val notes: String = "",
    val archived: Boolean = false,
    val notifyDayBefore: Boolean = true,
    val notifyOnComplete: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val loaded: Boolean = false,
    val isSaving: Boolean = false
) {
    val requiresEnd: Boolean
        get() = mode != EventMode.COUNT_UP || hasEnd

    val isEndBeforeStart: Boolean
        get() = requiresEnd && endMillis <= startMillis

    fun toProgressEvent(idOverride: Long = id): ProgressEvent = ProgressEvent(
        id = idOverride,
        title = title.trim().ifBlank { "Untitled" },
        mode = mode,
        startEpochMillis = startMillis,
        endEpochMillis = if (requiresEnd) endMillis else null,
        allDay = allDay,
        theme = theme,
        accentColor = accentColor,
        backgroundColor = backgroundColor,
        textColor = textColor,
        displayUnit = displayUnit,
        remainingUnits = remainingUnits.filter { it != displayUnit }.take(2),
        weeksOneDecimal = weeksOneDecimal,
        showIcon = showIcon,
        iconKey = iconKey,
        progressStyle = progressStyle,
        weekDotMode = weekDotMode,
        barRounded = barRounded,
        notes = notes.trim(),
        archived = archived,
        notifyDayBefore = notifyDayBefore,
        notifyOnComplete = notifyOnComplete,
        createdAt = createdAt
    )
}

class EditEventViewModel(
    application: Application,
    private val repository: EventRepository,
    private val eventId: Long
) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(EditEventUiState())
    val state: StateFlow<EditEventUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            if (eventId > 0) {
                repository.getById(eventId)?.let { event ->
                    _state.value = event.toUiState().copy(loaded = true)
                } ?: run { _state.update { it.copy(loaded = true) } }
            } else {
                _state.update { it.copy(loaded = true) }
            }
        }
    }

    fun update(transform: (EditEventUiState) -> EditEventUiState) {
        _state.update(transform)
    }

    fun selectMode(mode: EventMode) {
        _state.update { s ->
            if (mode == s.mode) return@update s
            val now = System.currentTimeMillis()
            when (mode) {
                EventMode.TIMER -> {
                    val nextStart = if (s.id <= 0L || s.allDay) now else s.startMillis
                    val nextEnd = if (s.endMillis <= nextStart || s.allDay) {
                        nextStart + TimeUnit.HOURS.toMillis(1)
                    } else {
                        s.endMillis
                    }
                    s.copy(
                        mode = mode,
                        hasEnd = true,
                        allDay = false,
                        startMillis = nextStart,
                        endMillis = nextEnd,
                        displayUnit = if (s.displayUnit == DisplayUnit.DAYS) DisplayUnit.HOURS else s.displayUnit
                    )
                }
                EventMode.COUNT_UP -> {
                    s.copy(
                        mode = mode,
                        hasEnd = if (s.id <= 0L) false else s.hasEnd
                    )
                }
                EventMode.COUNTDOWN -> {
                    val safeEnd = if (s.endMillis <= s.startMillis) {
                        s.startMillis + TimeUnit.DAYS.toMillis(30)
                    } else {
                        s.endMillis
                    }
                    s.copy(
                        mode = mode,
                        hasEnd = true,
                        endMillis = safeEnd
                    )
                }
            }
        }
    }

    fun setAllDay(allDay: Boolean) {
        _state.update { s ->
            if (!allDay) {
                s.copy(allDay = false)
            } else {
                val start = startOfDayMillis(s.startMillis)
                var end = startOfDayMillis(s.endMillis)
                if (end <= start) {
                    end = start + TimeUnit.DAYS.toMillis(1)
                }
                s.copy(allDay = true, startMillis = start, endMillis = end)
            }
        }
    }

    fun applyTimerDuration(durationMillis: Long) {
        val now = System.currentTimeMillis()
        _state.update { s ->
            s.copy(
                mode = EventMode.TIMER,
                hasEnd = true,
                allDay = false,
                startMillis = now,
                endMillis = now + durationMillis
            )
        }
    }

    fun toggleRemainingUnit(unit: DisplayUnit) {
        _state.update { state ->
            if (unit == state.displayUnit) return@update state
            val next = state.remainingUnits.toMutableList()
            if (unit in next) {
                next.remove(unit)
            } else {
                if (next.size >= 2) return@update state
                next.add(unit)
            }
            state.copy(remainingUnits = next)
        }
    }

    fun save(onSaved: () -> Unit) {
        val current = _state.value
        if (current.isSaving || current.isEndBeforeStart) return
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                val event = current.toProgressEvent(idOverride = if (eventId > 0) eventId else 0L)
                repository.save(event)
                onSaved()
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val current = _state.value
        if (current.isSaving) return
        if (eventId <= 0) {
            onDeleted()
            return
        }
        _state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            try {
                repository.getById(eventId)?.let { repository.delete(it) }
                onDeleted()
            } finally {
                _state.update { it.copy(isSaving = false) }
            }
        }
    }

    companion object {
        fun factory(
            application: Application,
            repository: EventRepository,
            eventId: Long
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return EditEventViewModel(application, repository, eventId) as T
                }
            }
    }
}

private fun ProgressEvent.toUiState() = EditEventUiState(
    id = id,
    title = title,
    mode = mode,
    startMillis = startEpochMillis,
    endMillis = endEpochMillis ?: (startEpochMillis + TimeUnit.DAYS.toMillis(30)),
    hasEnd = endEpochMillis != null,
    allDay = allDay,
    theme = theme,
    accentColor = accentColor,
    backgroundColor = backgroundColor,
    textColor = textColor,
    displayUnit = displayUnit,
    remainingUnits = remainingUnits.filter { it != displayUnit },
    weeksOneDecimal = weeksOneDecimal,
    showIcon = showIcon,
    iconKey = iconKey,
    progressStyle = progressStyle,
    weekDotMode = weekDotMode,
    barRounded = barRounded,
    notes = notes,
    archived = archived,
    notifyDayBefore = notifyDayBefore,
    notifyOnComplete = notifyOnComplete,
    createdAt = createdAt
)
