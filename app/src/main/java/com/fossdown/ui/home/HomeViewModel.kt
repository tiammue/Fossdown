package com.fossdown.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fossdown.BuildConfig
import com.fossdown.data.EventFilter
import com.fossdown.data.EventRepository
import com.fossdown.data.EventSortOrder
import com.fossdown.data.HomePreferences
import com.fossdown.data.ProgressEvent
import com.fossdown.data.UserPreferencesRepository
import com.fossdown.notifications.NotificationHelper
import com.fossdown.update.ApkInstaller
import com.fossdown.update.AppUpdate
import com.fossdown.update.InstallOutcome
import com.fossdown.update.InstallPrepResult
import com.fossdown.update.UpdateCheckResult
import com.fossdown.update.UpdateChecker
import com.fossdown.widget.WidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed class UpdateUiState {
    data object Idle : UpdateUiState()
    data object Checking : UpdateUiState()
    data class UpToDate(val version: String) : UpdateUiState()
    data class Available(val update: AppUpdate, val showDialog: Boolean) : UpdateUiState()
    data class Downloading(val update: AppUpdate, val progress: Float) : UpdateUiState()
    data class Installing(val update: AppUpdate) : UpdateUiState()
    data class NeedsPermission(val update: AppUpdate) : UpdateUiState()
    data class Error(val message: String, val update: AppUpdate? = null) : UpdateUiState()
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val events: List<ProgressEvent> = emptyList(),
    val preferences: HomePreferences = HomePreferences()
)

class HomeViewModel(
    application: Application,
    private val repository: EventRepository,
    private val userPreferences: UserPreferencesRepository
) : AndroidViewModel(application) {
    val uiState: StateFlow<HomeUiState> = combine(
        repository.observeActive(),
        userPreferences.preferences
    ) { events, prefs ->
        HomeUiState(
            isLoading = false,
            events = events,
            preferences = prefs
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    val currentVersion: String = BuildConfig.VERSION_NAME

    private var checkJob: Job? = null
    private var downloadJob: Job? = null
    private var lastUpdate: AppUpdate? = null

    init {
        viewModelScope.launch {
            ApkInstaller.installOutcomes.collect { outcome ->
                when (outcome) {
                    is InstallOutcome.Succeeded -> {
                        _updateState.value = UpdateUiState.Idle
                    }
                    is InstallOutcome.Failed -> {
                        _updateState.value = UpdateUiState.Error(outcome.message, lastUpdate)
                    }
                }
            }
        }
        checkForUpdates(manual = false)
    }

    fun setSortOrder(order: EventSortOrder) {
        viewModelScope.launch { userPreferences.setSortOrder(order) }
    }

    fun setFilter(filter: EventFilter) {
        viewModelScope.launch { userPreferences.setFilter(filter) }
    }

    fun dismissWidgetTip() {
        viewModelScope.launch { userPreferences.dismissWidgetTip() }
    }

    fun checkForUpdates(manual: Boolean = true) {
        if (downloadJob?.isActive == true) return
        if (checkJob?.isActive == true) {
            if (manual) _updateState.value = UpdateUiState.Checking
            return
        }
        checkJob = viewModelScope.launch {
            if (manual) {
                _updateState.value = UpdateUiState.Checking
            }
            try {
                when (val result = UpdateChecker.checkForUpdate()) {
                    is UpdateCheckResult.UpdateAvailable -> {
                        lastUpdate = result.update
                        _updateState.value = UpdateUiState.Available(
                            update = result.update,
                            showDialog = manual
                        )
                    }
                    is UpdateCheckResult.UpToDate -> {
                        _updateState.value = if (manual) {
                            UpdateUiState.UpToDate(result.currentVersion)
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                    is UpdateCheckResult.Failed -> {
                        _updateState.value = if (manual) {
                            UpdateUiState.Error(result.message)
                        } else {
                            UpdateUiState.Idle
                        }
                    }
                }
            } catch (_: CancellationException) {
                _updateState.value = lastUpdate?.let {
                    UpdateUiState.Available(it, showDialog = false)
                } ?: UpdateUiState.Idle
            }
        }
    }

    fun installUpdate(update: AppUpdate) {
        if (downloadJob?.isActive == true) return
        lastUpdate = update
        val url = update.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _updateState.value = UpdateUiState.Error("No APK attached to this release", update)
            return
        }
        downloadJob = viewModelScope.launch {
            try {
                _updateState.value = UpdateUiState.Downloading(update, 0f)
                when (
                    val prep = ApkInstaller.downloadApk(getApplication(), url) { progress ->
                        _updateState.value = UpdateUiState.Downloading(update, progress)
                    }
                ) {
                    is InstallPrepResult.NeedsPermission -> {
                        _updateState.value = UpdateUiState.NeedsPermission(update)
                    }
                    is InstallPrepResult.Failed -> {
                        _updateState.value = UpdateUiState.Error(prep.message, update)
                    }
                    is InstallPrepResult.Ready -> {
                        _updateState.value = UpdateUiState.Installing(update)
                        val started = ApkInstaller.startInstall(getApplication(), prep.apkFile)
                        if (!started) {
                            ApkInstaller.clearCachedUpdates(getApplication())
                            _updateState.value = UpdateUiState.Error(
                                "Could not start the installer",
                                update
                            )
                        } else {
                            // Keep banner available while system installer handles confirmation.
                            _updateState.value = UpdateUiState.Available(update, showDialog = false)
                        }
                    }
                }
            } catch (_: CancellationException) {
                _updateState.value = UpdateUiState.Available(update, showDialog = false)
            }
        }
    }

    fun cancelUpdateOperation() {
        checkJob?.cancel()
        downloadJob?.cancel()
        _updateState.value = lastUpdate?.let {
            UpdateUiState.Available(it, showDialog = false)
        } ?: UpdateUiState.Idle
    }

    fun openInstallPermissionSettings() {
        val app = getApplication<Application>()
        app.startActivity(ApkInstaller.installPermissionSettingsIntent(app))
    }

    fun dismissUpdateMessage() {
        when (val current = _updateState.value) {
            is UpdateUiState.Available -> {
                _updateState.value = current.copy(showDialog = false)
            }
            is UpdateUiState.Error -> {
                _updateState.value = current.update?.let {
                    UpdateUiState.Available(it, showDialog = false)
                } ?: UpdateUiState.Idle
            }
            is UpdateUiState.NeedsPermission -> {
                _updateState.value = UpdateUiState.Available(current.update, showDialog = false)
            }
            is UpdateUiState.UpToDate,
            is UpdateUiState.Checking -> {
                checkJob?.cancel()
                _updateState.value = UpdateUiState.Idle
            }
            else -> Unit
        }
    }

    fun delete(event: ProgressEvent) {
        viewModelScope.launch {
            repository.delete(event)
            WidgetUpdater.refreshAll(getApplication())
            NotificationHelper.scheduleAsync(getApplication())
        }
    }

    companion object {
        fun factory(
            application: Application,
            repository: EventRepository,
            userPreferences: UserPreferencesRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(application, repository, userPreferences) as T
                }
            }
    }
}
