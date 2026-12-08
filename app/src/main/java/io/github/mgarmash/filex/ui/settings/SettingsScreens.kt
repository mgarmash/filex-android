@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.settings

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.BuildConfig
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.repo.AccountRepository
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.data.settings.Theme
import io.github.mgarmash.filex.model.ServerInfo
import java.io.File
import kotlinx.coroutines.launch

private const val LICENSEE_ASSET_PATH = "app/cash/licensee/artifacts.json"

@Composable
fun SettingsRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val viewModel: SettingsViewModel = viewModel(
        factory = SettingsViewModel.Factory(
            container = container,
            pinsDirectory = File(context.filesDir, "pins"),
            viewCacheDirectory = File(context.cacheDir, "open"),
        ),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val serverUrl by container.accountRepository.serverUrl.collectAsStateWithLifecycle()
    val serverInfo by container.accountRepository.serverInfo.collectAsStateWithLifecycle()
    val authState by container.accountRepository.authState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val exportFailedMessage = stringResource(R.string.diagnostics_export_failed)

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is SettingsEvent.DiagnosticReportReady -> shareDiagnosticReport(context, event.file)
                SettingsEvent.DiagnosticReportFailed -> snackbarHostState.showSnackbar(exportFailedMessage)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            SettingsTopBar(title = stringResource(R.string.settings_title), onBack = onBack)
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        SettingsContent(
            state = state,
            authState = authState,
            serverUrl = serverUrl,
            serverInfo = serverInfo,
            accountRepository = container.accountRepository,
            onSyncIntervalChange = viewModel::setSyncInterval,
            onWifiOnlyChange = viewModel::setWifiOnly,
            onChargingOnlyChange = viewModel::setChargingOnly,
            onTransfersChange = viewModel::setTransfers,
            onViewCacheLimitChange = viewModel::setViewCacheLimitBytes,
            onClearViewCache = viewModel::clearViewCache,
            onClearThumbnailCache = viewModel::clearThumbnailCache,
            onThemeChange = viewModel::setTheme,
            onDiagnosticsHttpLoggingChange = viewModel::setDiagnosticsHttpLogging,
            onSyncUpdateNotificationsChange = viewModel::setSyncUpdateNotifications,
            onExportDiagnostics = viewModel::exportDiagnostics,
            onNotifications = onNotifications,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@Composable
private fun SettingsContent(
    state: SettingsUiState,
    authState: AuthState,
    serverUrl: String?,
    serverInfo: ServerInfo?,
    accountRepository: AccountRepository,
    onSyncIntervalChange: (SyncInterval) -> Unit,
    onWifiOnlyChange: (Boolean) -> Unit,
    onChargingOnlyChange: (Boolean) -> Unit,
    onTransfersChange: (Int) -> Unit,
    onViewCacheLimitChange: (Long) -> Unit,
    onClearViewCache: () -> Unit,
    onClearThumbnailCache: () -> Unit,
    onThemeChange: (Theme) -> Unit,
    onDiagnosticsHttpLoggingChange: (Boolean) -> Unit,
    onSyncUpdateNotificationsChange: (Boolean) -> Unit,
    onExportDiagnostics: () -> Unit,
    onNotifications: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val account = when (authState) {
        is AuthState.SignedIn -> authState.account
        is AuthState.Reauthenticate -> authState.account
        AuthState.SignedOut -> null
    }
    val context = LocalContext.current

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SettingsSection(stringResource(R.string.settings_account_section)) {
            InfoRow(stringResource(R.string.server_url_label), serverUrl ?: stringResource(R.string.unknown))
            HorizontalDivider()
            InfoRow(
                stringResource(R.string.settings_signed_in_as),
                account?.email ?: stringResource(R.string.unknown),
            )
            HorizontalDivider()
            InfoRow(
                stringResource(R.string.settings_server_version),
                serverInfo?.release?.ifBlank { serverInfo.version } ?: stringResource(R.string.unknown),
            )
            SignOutControl(
                repository = accountRepository,
                serverUrl = serverUrl,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )
        }

        SettingsSection(stringResource(R.string.settings_sync_section)) {
            ChoiceRow(
                title = stringResource(R.string.settings_sync_interval),
                value = syncIntervalLabel(state.syncInterval),
                onClick = { dialog = SettingsDialog.SyncInterval },
            )
            HorizontalDivider()
            SwitchRow(
                title = stringResource(R.string.settings_wifi_only),
                checked = state.wifiOnly,
                onCheckedChange = onWifiOnlyChange,
                testTag = "settings-wifi-only",
            )
            HorizontalDivider()
            SwitchRow(
                title = stringResource(R.string.settings_charging_only),
                checked = state.chargingOnly,
                onCheckedChange = onChargingOnlyChange,
                testTag = "settings-charging-only",
            )
            HorizontalDivider()
            ChoiceRow(
                title = stringResource(R.string.settings_parallel_transfers),
                value = state.transfers.toString(),
                onClick = { dialog = SettingsDialog.Transfers },
            )
            HorizontalDivider()
            SwitchRow(
                title = stringResource(R.string.settings_sync_update_notifications),
                summary = stringResource(R.string.settings_sync_update_notifications_summary),
                checked = state.syncUpdateNotifications,
                onCheckedChange = onSyncUpdateNotificationsChange,
                testTag = "settings-sync-update-notifications",
            )
        }

        SettingsSection(stringResource(R.string.settings_storage_section)) {
            InfoRow(
                stringResource(R.string.settings_offline_copies),
                formatBytesOrUnknown(context, state.offlineBytes),
            )
            HorizontalDivider()
            InfoRow(
                stringResource(R.string.settings_view_cache_size),
                formatBytesOrUnknown(context, state.viewCacheBytes),
            )
            ChoiceRow(
                title = stringResource(R.string.settings_view_cache_limit),
                value = Formatter.formatShortFileSize(context, state.viewCacheLimitBytes),
                onClick = { dialog = SettingsDialog.ViewCacheLimit },
            )
            OutlinedButton(
                onClick = onClearViewCache,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("settings-clear-view-cache"),
            ) {
                Text(stringResource(R.string.settings_clear_cache))
            }
            HorizontalDivider()
            InfoRow(
                stringResource(R.string.settings_thumbnails_cache),
                formatBytesOrUnknown(context, state.thumbnailCacheBytes),
            )
            OutlinedButton(
                onClick = onClearThumbnailCache,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("settings-clear-thumbnails"),
            ) {
                Text(stringResource(R.string.settings_clear_thumbnails))
            }
        }

        SettingsSection(stringResource(R.string.settings_notifications_section)) {
            NavigationRow(
                title = stringResource(R.string.notification_settings_title),
                summary = stringResource(R.string.notifications_settings_summary),
                onClick = onNotifications,
            )
        }

        SettingsSection(stringResource(R.string.settings_appearance_section)) {
            ChoiceRow(
                title = stringResource(R.string.settings_theme),
                value = themeLabel(state.theme),
                onClick = { dialog = SettingsDialog.Theme },
            )
        }

        SettingsSection(stringResource(R.string.settings_diagnostics_section)) {
            if (state.debugBuild) {
                SwitchRow(
                    title = stringResource(R.string.diagnostics_http_logging),
                    summary = stringResource(R.string.diagnostics_http_logging_summary),
                    checked = state.diagnosticsHttpLogging,
                    onCheckedChange = onDiagnosticsHttpLoggingChange,
                    testTag = "settings-http-logging",
                )
                HorizontalDivider()
            }
            Button(
                onClick = onExportDiagnostics,
                enabled = !state.exportingDiagnostics,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .testTag("settings-export-diagnostics"),
            ) {
                if (state.exportingDiagnostics) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(stringResource(R.string.export_diagnostic_report))
                }
            }
        }
    }

    when (dialog) {
        SettingsDialog.SyncInterval -> ChoiceDialog(
            title = stringResource(R.string.settings_sync_interval),
            options = SyncInterval.entries,
            selected = state.syncInterval,
            optionLabel = { syncIntervalLabel(it) },
            onSelect = onSyncIntervalChange,
            onDismiss = { dialog = null },
        )
        SettingsDialog.Transfers -> ChoiceDialog(
            title = stringResource(R.string.settings_parallel_transfers),
            options = listOf(1, 2, 3, 4),
            selected = state.transfers,
            optionLabel = { it.toString() },
            onSelect = onTransfersChange,
            onDismiss = { dialog = null },
        )
        SettingsDialog.ViewCacheLimit -> ChoiceDialog(
            title = stringResource(R.string.settings_view_cache_limit),
            options = listOf(256L * 1024L * 1024L, 1024L * 1024L * 1024L, 4L * 1024L * 1024L * 1024L),
            selected = state.viewCacheLimitBytes,
            optionLabel = { Formatter.formatShortFileSize(context, it) },
            onSelect = onViewCacheLimitChange,
            onDismiss = { dialog = null },
        )
        SettingsDialog.Theme -> ChoiceDialog(
            title = stringResource(R.string.settings_theme),
            options = Theme.entries,
            selected = state.theme,
            optionLabel = { themeLabel(it) },
            onSelect = onThemeChange,
            onDismiss = { dialog = null },
        )
        null -> Unit
    }
}

private enum class SettingsDialog { SyncInterval, Transfers, ViewCacheLimit, Theme }

@Composable
fun AboutRoute(
    container: AppContainer,
    onBack: () -> Unit,
    onLicenses: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val serverInfo by container.accountRepository.serverInfo.collectAsStateWithLifecycle()
    val uriHandler = LocalUriHandler.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            SettingsTopBar(title = stringResource(R.string.about_title), onBack = onBack)
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            SettingsSection(stringResource(R.string.about_title)) {
                InfoRow(
                    stringResource(R.string.about_app_version),
                    stringResource(R.string.version_format, BuildConfig.VERSION_NAME, BuildConfig.BUILD_TYPE),
                )
                HorizontalDivider()
                InfoRow(
                    stringResource(R.string.about_server_release),
                    serverInfo?.release ?: stringResource(R.string.unknown),
                )
                HorizontalDivider()
                InfoRow(stringResource(R.string.about_license), "MIT")
                HorizontalDivider()
                ListItem(
                    headlineContent = { Text(stringResource(R.string.about_source)) },
                    supportingContent = { Text(stringResource(R.string.about_source_url)) },
                    trailingContent = {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
                    },
                    modifier = Modifier
                        .semantics(mergeDescendants = true) {}
                        .clickable(
                            onClickLabel = stringResource(R.string.open_in_browser),
                            role = Role.Button,
                        ) {
                            uriHandler.openUri("https://github.com/mgarmash/filex-android")
                        },
                )
                HorizontalDivider()
                NavigationRow(
                    title = stringResource(R.string.open_source_licenses),
                    summary = stringResource(R.string.open_source_licenses_summary),
                    onClick = onLicenses,
                )
            }
        }
    }
}

@Composable
fun LicensesRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val licenses by produceState<List<LicenseEntry>?>(initialValue = null) {
        value = runCatching {
            context.assets.open(LICENSEE_ASSET_PATH).bufferedReader().use { it.readText() }
        }.map(::parseLicenseeArtifacts).getOrElse { emptyList() }
    }
    val uriHandler = LocalUriHandler.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            SettingsTopBar(title = stringResource(R.string.open_source_licenses), onBack = onBack)
        },
    ) { innerPadding ->
        when {
            licenses == null -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            licenses.orEmpty().isEmpty() -> Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                Text(stringResource(R.string.licenses_unavailable))
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                items(licenses.orEmpty()) { entry ->
                    ListItem(
                        headlineContent = {
                            Text(
                                stringResource(
                                    R.string.license_entry_format,
                                    entry.name,
                                    entry.license ?: stringResource(R.string.unknown),
                                ),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        supportingContent = {
                            Text(entry.url ?: entry.coordinates)
                        },
                        modifier = Modifier
                            .semantics(mergeDescendants = true) {}
                            .clickable(
                                enabled = entry.url != null,
                                onClickLabel = stringResource(R.string.open_in_browser),
                                role = Role.Button,
                            ) {
                                entry.url?.let(uriHandler::openUri)
                            },
                    )
                    HorizontalDivider()
                }
            }
        }
    }
}

@Composable
private fun SettingsTopBar(title: String, onBack: () -> Unit) {
    TopAppBar(
        title = { Text(title) },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                    contentDescription = stringResource(R.string.back),
                )
            }
        },
    )
}

@Composable
private fun SettingsSection(title: String, content: @Composable () -> Unit) {
    Column {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(start = 4.dp, bottom = 6.dp),
        )
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(content = { content() })
        }
    }
}

@Composable
private fun InfoRow(title: String, value: String) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
    )
}

@Composable
private fun ChoiceRow(title: String, value: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(value) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .clickable(
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            ),
    )
}

@Composable
private fun NavigationRow(title: String, summary: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(summary) },
        trailingContent = {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {}
            .clickable(
                onClickLabel = title,
                role = Role.Button,
                onClick = onClick,
            ),
    )
}

@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    summary: String? = null,
) {
    val stateText = stringResource(if (checked) R.string.switch_state_on else R.string.switch_state_off)
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = summary?.let { { Text(it) } },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics {},
            )
        },
        modifier = Modifier
            .semantics(mergeDescendants = true) {
                stateDescription = stateText
            }
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .testTag(testTag),
    )
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                options.forEach { option ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics(mergeDescendants = true) {}
                            .selectable(
                                selected = option == selected,
                                role = Role.RadioButton,
                            ) {
                                onSelect(option)
                                onDismiss()
                            }
                            .padding(vertical = 6.dp),
                    ) {
                        RadioButton(
                            selected = option == selected,
                            onClick = null,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                        Text(
                            text = optionLabel(option),
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun SignOutControl(
    repository: AccountRepository,
    serverUrl: String?,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val uriHandler = LocalUriHandler.current
    var confirmVisible by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }

    OutlinedButton(
        onClick = { confirmVisible = true },
        modifier = modifier.testTag("settings-sign-out"),
    ) {
        Text(stringResource(R.string.sign_out))
    }

    if (confirmVisible) {
        AlertDialog(
            onDismissRequest = { if (!signingOut) confirmVisible = false },
            title = { Text(stringResource(R.string.sign_out_confirm_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.sign_out_confirm_body))
                    TextButton(
                        onClick = { serverUrl?.let { uriHandler.openUri("$it/drive/") } },
                        enabled = serverUrl != null,
                    ) {
                        Text(stringResource(R.string.open_web_ui))
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        signingOut = true
                        scope.launch {
                            repository.activeAccountId.value?.let { repository.signOut(it) }
                        }
                    },
                    enabled = !signingOut,
                ) {
                    Text(stringResource(R.string.confirm_sign_out))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmVisible = false }, enabled = !signingOut) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
private fun syncIntervalLabel(interval: SyncInterval): String = when (interval) {
    SyncInterval.M15 -> stringResource(R.string.sync_interval_15_min)
    SyncInterval.M30 -> stringResource(R.string.sync_interval_30_min)
    SyncInterval.H1 -> stringResource(R.string.sync_interval_1_hour)
    SyncInterval.H6 -> stringResource(R.string.sync_interval_6_hours)
    SyncInterval.MANUAL -> stringResource(R.string.sync_interval_manual)
}

@Composable
private fun themeLabel(theme: Theme): String = when (theme) {
    Theme.SYSTEM -> stringResource(R.string.theme_system)
    Theme.LIGHT -> stringResource(R.string.theme_light)
    Theme.DARK -> stringResource(R.string.theme_dark)
}


private fun formatBytesOrUnknown(context: Context, bytes: Long?): String =
    bytes?.let { Formatter.formatShortFileSize(context, it) } ?: context.getString(R.string.calculating)

private fun shareDiagnosticReport(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newUri(context.contentResolver, context.getString(R.string.diagnostic_report), uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    try {
        context.startActivity(Intent.createChooser(send, context.getString(R.string.export_diagnostic_report)))
    } catch (_: ActivityNotFoundException) {
    }
}
