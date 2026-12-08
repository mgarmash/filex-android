package io.github.mgarmash.filex.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import coil3.ImageLoader
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.data.repo.DiagnosticsRepository
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.data.settings.Theme
import io.github.mgarmash.filex.work.SyncScheduler
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class SettingsUiState(
    val syncInterval: SyncInterval = SyncInterval.H1,
    val wifiOnly: Boolean = false,
    val chargingOnly: Boolean = false,
    val transfers: Int = 3,
    val viewCacheLimitBytes: Long = 1024L * 1024L * 1024L,
    val theme: Theme = Theme.SYSTEM,
    val diagnosticsHttpLogging: Boolean = false,
    val syncUpdateNotifications: Boolean = false,
    val offlineBytes: Long? = null,
    val viewCacheBytes: Long? = null,
    val thumbnailCacheBytes: Long? = null,
    val exportingDiagnostics: Boolean = false,
    val debugBuild: Boolean = false,
)

sealed interface SettingsEvent {
    data class DiagnosticReportReady(val file: File) : SettingsEvent
    data object DiagnosticReportFailed : SettingsEvent
}

class SettingsViewModel(
    private val settingsStore: SettingsStore,
    private val syncScheduler: SyncScheduler,
    private val diagnosticsRepository: DiagnosticsRepository,
    private val pinsDirectory: File,
    private val viewCacheDirectory: File,
    private val imageLoader: ImageLoader,
    debugBuild: Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(SettingsUiState(debugBuild = debugBuild))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val syncRescheduleMutex = Mutex()

    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    init {
        viewModelScope.launch { settingsStore.syncInterval.collect { value -> _uiState.update { it.copy(syncInterval = value) } } }
        viewModelScope.launch { settingsStore.wifiOnly.collect { value -> _uiState.update { it.copy(wifiOnly = value) } } }
        viewModelScope.launch { settingsStore.chargingOnly.collect { value -> _uiState.update { it.copy(chargingOnly = value) } } }
        viewModelScope.launch { settingsStore.transfers.collect { value -> _uiState.update { it.copy(transfers = value.coerceIn(1, 4)) } } }
        viewModelScope.launch { settingsStore.viewCacheLimitBytes.collect { value -> _uiState.update { it.copy(viewCacheLimitBytes = value) } } }
        viewModelScope.launch { settingsStore.theme.collect { value -> _uiState.update { it.copy(theme = value) } } }
        viewModelScope.launch { settingsStore.diagnosticsHttpLogging.collect { value -> _uiState.update { it.copy(diagnosticsHttpLogging = value) } } }
        viewModelScope.launch { settingsStore.syncUpdateNotifications.collect { value -> _uiState.update { it.copy(syncUpdateNotifications = value) } } }
        refreshStorageSizes()
    }

    fun setSyncInterval(value: SyncInterval) {
        viewModelScope.launch { applySyncInterval(value) }
    }

    internal suspend fun applySyncInterval(value: SyncInterval) {
        settingsStore.setSyncInterval(value)
        rescheduleSync()
    }

    fun setWifiOnly(value: Boolean) {
        viewModelScope.launch { applyWifiOnly(value) }
    }

    internal suspend fun applyWifiOnly(value: Boolean) {
        settingsStore.setWifiOnly(value)
        rescheduleSync()
    }

    fun setChargingOnly(value: Boolean) {
        viewModelScope.launch { applyChargingOnly(value) }
    }

    internal suspend fun applyChargingOnly(value: Boolean) {
        settingsStore.setChargingOnly(value)
        rescheduleSync()
    }

    fun setTransfers(value: Int) {
        if (value !in 1..4) return
        viewModelScope.launch { applyTransfers(value) }
    }

    internal suspend fun applyTransfers(value: Int) {
        settingsStore.setTransfers(value)
        rescheduleSync()
    }

    fun setViewCacheLimitBytes(value: Long) {
        viewModelScope.launch { settingsStore.setViewCacheLimitBytes(value) }
    }

    fun setTheme(value: Theme) {
        viewModelScope.launch { settingsStore.setTheme(value) }
    }

    fun setDiagnosticsHttpLogging(value: Boolean) {
        viewModelScope.launch { settingsStore.setDiagnosticsHttpLogging(value) }
    }

    fun setSyncUpdateNotifications(value: Boolean) {
        viewModelScope.launch { settingsStore.setSyncUpdateNotifications(value) }
    }

    fun clearViewCache() {
        viewModelScope.launch {
            withContext(ioDispatcher) { clearCompletedFiles(viewCacheDirectory) }
            refreshStorageSizes()
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            withContext(ioDispatcher) {
                imageLoader.memoryCache?.clear()
                imageLoader.diskCache?.clear()
            }
            refreshStorageSizes()
        }
    }

    fun exportDiagnostics() {
        if (_uiState.value.exportingDiagnostics) return
        viewModelScope.launch {
            _uiState.update { it.copy(exportingDiagnostics = true) }
            try {
                val file = diagnosticsRepository.exportReport()
                _events.emit(SettingsEvent.DiagnosticReportReady(file))
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                _events.emit(SettingsEvent.DiagnosticReportFailed)
            } finally {
                _uiState.update { it.copy(exportingDiagnostics = false) }
            }
        }
    }

    fun refreshStorageSizes() {
        viewModelScope.launch {
            val sizes = withContext(ioDispatcher) {
                Triple(
                    directorySize(pinsDirectory),
                    directorySize(viewCacheDirectory),
                    imageLoader.diskCache?.size ?: 0L,
                )
            }
            _uiState.update {
                it.copy(
                    offlineBytes = sizes.first,
                    viewCacheBytes = sizes.second,
                    thumbnailCacheBytes = sizes.third,
                )
            }
        }
    }

    private suspend fun rescheduleSync() {
        syncRescheduleMutex.withLock {
            syncScheduler.reschedule(
                interval = settingsStore.syncInterval.first(),
                wifiOnly = settingsStore.wifiOnly.first(),
                chargingOnly = settingsStore.chargingOnly.first(),
            )
        }
    }

    private fun directorySize(directory: File): Long {
        if (!directory.exists()) return 0L
        return directory.walkTopDown()
            .filter { it.isFile }
            .sumOf { it.length() }
    }

    private fun clearCompletedFiles(directory: File) {
        if (!directory.exists()) return
        directory.walkBottomUp().forEach { file ->
            when {
                file.isFile && !file.name.startsWith(ACTIVE_PARTIAL_PREFIX) -> file.delete()
                file.isDirectory && file != directory && file.listFiles()?.isEmpty() == true -> file.delete()
            }
        }
    }

    private companion object {
        const val ACTIVE_PARTIAL_PREFIX = ".filex-part-"
    }

    class Factory(
        private val container: AppContainer,
        private val pinsDirectory: File,
        private val viewCacheDirectory: File,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(SettingsViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return SettingsViewModel(
                settingsStore = container.settingsStore,
                syncScheduler = container.syncScheduler,
                diagnosticsRepository = container.diagnosticsRepository,
                pinsDirectory = pinsDirectory,
                viewCacheDirectory = viewCacheDirectory,
                imageLoader = container.imageLoader,
                debugBuild = io.github.mgarmash.filex.BuildConfig.DEBUG,
            ) as T
        }
    }
}
