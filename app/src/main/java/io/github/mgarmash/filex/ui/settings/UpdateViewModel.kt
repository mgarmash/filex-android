package io.github.mgarmash.filex.ui.settings

import android.content.Context
import android.net.ConnectivityManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.data.settings.DownloadedUpdate
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailure
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.update.ApkSignatureVerifier
import io.github.mgarmash.filex.update.ApkVerificationResult
import io.github.mgarmash.filex.update.AppUpdateChecker
import io.github.mgarmash.filex.update.AvailableUpdate
import io.github.mgarmash.filex.update.DownloadedUpdateStateManager
import io.github.mgarmash.filex.update.GitHubApiException
import io.github.mgarmash.filex.update.RELEASE_APPLICATION_ID
import io.github.mgarmash.filex.update.ReleaseCatalog
import io.github.mgarmash.filex.update.UpdateCheckScheduler
import io.github.mgarmash.filex.update.UpdateDownloadError
import io.github.mgarmash.filex.update.UpdateDownloadScheduler
import io.github.mgarmash.filex.update.UpdateDownloadWorker
import io.github.mgarmash.filex.update.UpdateIntents
import io.github.mgarmash.filex.update.UpdateSelection
import java.io.File
import java.io.IOException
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
import kotlinx.coroutines.withContext

enum class UpdateCheckError { NETWORK, SERVER, UNEXPECTED }

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data object MeteredDeferred : UpdateCheckState
    data object UnsupportedBuild : UpdateCheckState
    data object UpToDate : UpdateCheckState
    data object NoCompatibleAsset : UpdateCheckState
    data class Available(val update: AvailableUpdate) : UpdateCheckState
    data class Failed(val error: UpdateCheckError) : UpdateCheckState
}

sealed interface UpdateDownloadState {
    data object Idle : UpdateDownloadState
    data object Queued : UpdateDownloadState
    data class Running(val bytesDone: Long, val percent: Int) : UpdateDownloadState
    data class Failed(val error: UpdateDownloadError) : UpdateDownloadState
}

data class UpdateUiState(
    val currentVersionName: String,
    val currentVersionCode: Int,
    val releaseUpdatesSupported: Boolean,
    val unmeteredOnly: Boolean = true,
    val backgroundChecksEnabled: Boolean = true,
    val checkState: UpdateCheckState = UpdateCheckState.Idle,
    val downloadState: UpdateDownloadState = UpdateDownloadState.Idle,
    val downloadedUpdate: DownloadedUpdate? = null,
    val downloadedUpdateVerificationFailure: DownloadedUpdateVerificationFailure? = null,
)

sealed interface UpdateEvent {
    data class InstallDownloadedUpdate(val apkPath: String) : UpdateEvent
    data object OpenUnknownAppSources : UpdateEvent
    data object DownloadInvalid : UpdateEvent
}

class UpdateViewModel(
    private val settingsStore: SettingsStore,
    private val updateChecker: AppUpdateChecker,
    private val updateDownloadScheduler: UpdateDownloadScheduler,
    private val updateCheckScheduler: UpdateCheckScheduler,
    private val apkSignatureVerifier: ApkSignatureVerifier,
    private val downloadedUpdateStateManager: DownloadedUpdateStateManager,
    currentVersionName: String,
    currentVersionCode: Int,
    releaseUpdatesSupported: Boolean,
    private val isMeteredConnection: () -> Boolean,
    private val canRequestPackageInstalls: () -> Boolean,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        UpdateUiState(
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
            releaseUpdatesSupported = releaseUpdatesSupported,
        ),
    )
    val uiState: StateFlow<UpdateUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UpdateEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<UpdateEvent> = _events.asSharedFlow()

    private var automaticCheckAttempted = false

    init {
        viewModelScope.launch {
            settingsStore.updateUnmeteredOnly.collect { value ->
                _uiState.update { it.copy(unmeteredOnly = value) }
            }
        }
        viewModelScope.launch {
            settingsStore.updateBackgroundChecksEnabled.collect { value ->
                _uiState.update { it.copy(backgroundChecksEnabled = value) }
            }
        }
        viewModelScope.launch {
            settingsStore.downloadedUpdate.collect { update ->
                if (update == null) {
                    _uiState.update { it.copy(downloadedUpdate = null) }
                    return@collect
                }
                val stillUpgrade = ReleaseCatalog.isVersionNameUpgrade(
                    candidateVersionName = update.versionName,
                    currentVersionName = _uiState.value.currentVersionName,
                    currentVersionCode = _uiState.value.currentVersionCode,
                )
                val fileExists = withContext(ioDispatcher) { File(update.apkPath).isFile }
                when {
                    !stillUpgrade -> withContext(ioDispatcher) {
                        downloadedUpdateStateManager.discardAsNoLongerUpgrade(update)
                    }
                    !fileExists -> withContext(ioDispatcher) {
                        downloadedUpdateStateManager.discardInvalid(
                            update = update,
                            verification = null,
                            fileExists = false,
                            source = "settings-observer",
                        )
                    }
                    else -> _uiState.update { it.copy(downloadedUpdate = update) }
                }
            }
        }
        viewModelScope.launch {
            settingsStore.downloadedUpdateVerificationFailure.collect { failure ->
                _uiState.update { it.copy(downloadedUpdateVerificationFailure = failure) }
            }
        }
        viewModelScope.launch {
            updateDownloadScheduler.observeDownloads().collect { infos ->
                _uiState.update { state ->
                    state.copy(downloadState = infos.firstOrNull().toDownloadState())
                }
            }
        }
    }

    fun checkForUpdatesAutomatically() {
        if (automaticCheckAttempted) return
        automaticCheckAttempted = true
        when {
            !_uiState.value.releaseUpdatesSupported -> _uiState.update { it.copy(checkState = UpdateCheckState.UnsupportedBuild) }
            isMeteredConnection() -> _uiState.update { it.copy(checkState = UpdateCheckState.MeteredDeferred) }
            else -> checkForUpdates()
        }
    }

    fun checkForUpdates() {
        if (!_uiState.value.releaseUpdatesSupported) {
            _uiState.update { it.copy(checkState = UpdateCheckState.UnsupportedBuild) }
            return
        }
        if (_uiState.value.checkState == UpdateCheckState.Checking) return
        viewModelScope.launch {
            _uiState.update { it.copy(checkState = UpdateCheckState.Checking) }
            try {
                val selection = updateChecker.check(
                    currentVersionName = _uiState.value.currentVersionName,
                    currentVersionCode = _uiState.value.currentVersionCode,
                )
                val checkState = when (selection) {
                    is UpdateSelection.Available -> UpdateCheckState.Available(selection.update)
                    UpdateSelection.UpToDate -> UpdateCheckState.UpToDate
                    UpdateSelection.NoCompatibleAsset -> UpdateCheckState.NoCompatibleAsset
                }
                _uiState.update { it.copy(checkState = checkState) }
            } catch (error: CancellationException) {
                throw error
            } catch (error: GitHubApiException) {
                _uiState.update { it.copy(checkState = UpdateCheckState.Failed(UpdateCheckError.SERVER)) }
            } catch (error: IOException) {
                _uiState.update { it.copy(checkState = UpdateCheckState.Failed(UpdateCheckError.NETWORK)) }
            } catch (error: Exception) {
                _uiState.update { it.copy(checkState = UpdateCheckState.Failed(UpdateCheckError.UNEXPECTED)) }
            }
        }
    }

    fun setUnmeteredOnly(value: Boolean) {
        viewModelScope.launch {
            settingsStore.setUpdateUnmeteredOnly(value)
            updateCheckScheduler.reschedule()
        }
    }

    fun setBackgroundChecksEnabled(value: Boolean) {
        viewModelScope.launch {
            settingsStore.setUpdateBackgroundChecksEnabled(value)
            updateCheckScheduler.reschedule()
        }
    }

    fun enqueueDownload(update: AvailableUpdate) {
        when (_uiState.value.downloadState) {
            UpdateDownloadState.Queued,
            is UpdateDownloadState.Running,
            -> return
            else -> Unit
        }
        _uiState.update { it.copy(downloadedUpdateVerificationFailure = null) }
        viewModelScope.launch { downloadedUpdateStateManager.clearVerificationFailure() }
        updateDownloadScheduler.enqueue(update, _uiState.value.unmeteredOnly)
    }

    fun installDownloadedUpdate() {
        val update = _uiState.value.downloadedUpdate ?: return
        viewModelScope.launch {
            val apk = File(update.apkPath)
            val fileExists = withContext(ioDispatcher) { apk.isFile }
            val verification = if (fileExists) {
                withContext(ioDispatcher) {
                    apkSignatureVerifier.verifyDownloadedApk(apk, update.versionCode)
                }
            } else {
                null
            }
            if (fileExists && verification == ApkVerificationResult.MATCH) {
                downloadedUpdateStateManager.logInstallVerificationPassed(update, source = "settings-install")
            }
            if (!fileExists || verification != ApkVerificationResult.MATCH) {
                withContext(ioDispatcher) {
                    downloadedUpdateStateManager.discardInvalid(
                        update = update,
                        verification = verification,
                        fileExists = fileExists,
                        source = "settings-install",
                    )
                }
                _events.emit(UpdateEvent.DownloadInvalid)
            } else if (!canRequestPackageInstalls()) {
                _events.emit(UpdateEvent.OpenUnknownAppSources)
            } else {
                _events.emit(UpdateEvent.InstallDownloadedUpdate(update.apkPath))
            }
        }
    }

    private fun WorkInfo?.toDownloadState(): UpdateDownloadState {
        val info = this ?: return UpdateDownloadState.Idle
        return when (info.state) {
            WorkInfo.State.SUCCEEDED,
            WorkInfo.State.CANCELLED,
            -> UpdateDownloadState.Idle
            WorkInfo.State.ENQUEUED,
            WorkInfo.State.BLOCKED,
            -> UpdateDownloadState.Queued
            WorkInfo.State.RUNNING -> UpdateDownloadState.Running(
                bytesDone = info.progress.getLong(UpdateDownloadWorker.PROGRESS_BYTES, 0L),
                percent = info.progress.getInt(UpdateDownloadWorker.PROGRESS_PERCENT, 0),
            )
            WorkInfo.State.FAILED -> UpdateDownloadState.Failed(
                info.outputData.getString(UpdateDownloadWorker.KEY_ERROR)
                    ?.let { value -> runCatching { UpdateDownloadError.valueOf(value) }.getOrNull() }
                    ?: UpdateDownloadError.NETWORK,
            )
        }
    }

    class Factory(
        private val container: AppContainer,
        private val context: Context,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(UpdateViewModel::class.java))
            val connectivity = context.getSystemService(ConnectivityManager::class.java)
            @Suppress("UNCHECKED_CAST")
            return UpdateViewModel(
                settingsStore = container.settingsStore,
                updateChecker = container.appUpdateChecker,
                updateDownloadScheduler = container.updateDownloadScheduler,
                updateCheckScheduler = container.updateCheckScheduler,
                apkSignatureVerifier = container.apkSignatureVerifier,
                downloadedUpdateStateManager = container.downloadedUpdateStateManager,
                currentVersionName = io.github.mgarmash.filex.BuildConfig.VERSION_NAME,
                currentVersionCode = io.github.mgarmash.filex.BuildConfig.VERSION_CODE,
                releaseUpdatesSupported = context.packageName == RELEASE_APPLICATION_ID,
                isMeteredConnection = { connectivity?.isActiveNetworkMetered ?: true },
                canRequestPackageInstalls = { UpdateIntents.canRequestPackageInstalls(context) },
            ) as T
        }
    }
}
