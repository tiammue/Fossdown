package com.fossdown.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.fossdown.BuildConfig
import com.fossdown.data.EventRepository
import com.fossdown.data.ProgressEvent
import com.fossdown.update.ApkInstaller
import com.fossdown.update.AppUpdate
import com.fossdown.update.InstallPrepResult
import com.fossdown.update.UpdateCheckResult
import com.fossdown.update.UpdateChecker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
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

class HomeViewModel(
    application: Application,
    private val repository: EventRepository
) : AndroidViewModel(application) {
    val events: StateFlow<List<ProgressEvent>> = repository.observeActive()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _updateState = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val updateState: StateFlow<UpdateUiState> = _updateState.asStateFlow()

    val currentVersion: String = BuildConfig.VERSION_NAME

    init {
        ApkInstaller.clearCachedUpdates(application)
        checkForUpdates(manual = false)
    }

    fun checkForUpdates(manual: Boolean = true) {
        viewModelScope.launch {
            if (manual) {
                _updateState.value = UpdateUiState.Checking
            }
            when (val result = UpdateChecker.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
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
        }
    }

    fun installUpdate(update: AppUpdate) {
        val url = update.apkDownloadUrl
        if (url.isNullOrBlank()) {
            _updateState.value = UpdateUiState.Error("No APK attached to this release", update)
            return
        }
        viewModelScope.launch {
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
                        // Keep banner available; installer UI takes over.
                        _updateState.value = UpdateUiState.Available(update, showDialog = false)
                    }
                }
            }
        }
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
                _updateState.value = UpdateUiState.Idle
            }
            else -> Unit
        }
    }

    fun delete(event: ProgressEvent) {
        viewModelScope.launch { repository.delete(event) }
    }

    companion object {
        fun factory(
            application: Application,
            repository: EventRepository
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return HomeViewModel(application, repository) as T
                }
            }
    }
}
