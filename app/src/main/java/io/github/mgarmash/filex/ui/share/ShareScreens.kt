@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package io.github.mgarmash.filex.ui.share

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.api.CreatedShare
import io.github.mgarmash.filex.data.db.ShareCacheState
import io.github.mgarmash.filex.data.repo.ShareError
import io.github.mgarmash.filex.data.repo.ShareLink
import io.github.mgarmash.filex.data.repo.ShareLinkOptions
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.RemotePath
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Date

private enum class ShareExpiryChoice { NONE, ONE_DAY, SEVEN_DAYS, CUSTOM }

@Composable
fun SharesRoute(
    container: AppContainer,
    accountId: AccountId,
    accountLabel: String?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val viewModel: ShareViewModel = viewModel(
        factory = ShareViewModel.Factory(accountId, container.shareRepository),
    )
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val shareLinkLabel = stringResource(R.string.share_link)
    val uriHandler = LocalUriHandler.current
    val snackbarHostState = remember { SnackbarHostState() }
    var revokeCandidate by remember { mutableStateOf<ShareLink?>(null) }

    val revokedMessage = stringResource(R.string.share_revoked)
    val failedMessage = stringResource(R.string.action_failed)
    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            val message = when (event) {
                SharesEvent.ShareRevoked -> revokedMessage
                is SharesEvent.ActionFailed -> failedMessage
            }
            snackbarHostState.showSnackbar(message)
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        accountLabel?.let { stringResource(R.string.shares_for_account_format, it) }
                            ?: stringResource(R.string.shares_title),
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        SharesContent(
            state = state,
            onRefresh = viewModel::refresh,
            onShowExpiredChange = viewModel::setShowExpired,
            onCopy = { share ->
                copyShareText(
                    context = context,
                    label = shareLinkLabel,
                    text = share.url,
                    sensitive = false,
                )
            },
            onSend = { share ->
                sendShareText(
                    context = context,
                    text = share.url,
                    chooserTitle = shareLinkLabel,
                )
            },
            onOpen = { share -> uriHandler.openUri(share.url) },
            onRevoke = { share -> revokeCandidate = share },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }

    revokeCandidate?.let { share ->
        AlertDialog(
            onDismissRequest = { if (!state.actionInProgress) revokeCandidate = null },
            title = { Text(stringResource(R.string.share_revoke_confirm_title, shareDisplayName(share.remotePath))) },
            text = { Text(stringResource(R.string.share_revoke_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        revokeCandidate = null
                        viewModel.revoke(share.id)
                    },
                    enabled = !state.actionInProgress,
                    modifier = Modifier.testTag("confirm-revoke-share"),
                ) {
                    Text(stringResource(R.string.share_revoke))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { revokeCandidate = null },
                    enabled = !state.actionInProgress,
                ) {
                    Text(stringResource(R.string.cancel))
                }
            },
        )
    }
}

@Composable
fun SharesContent(
    state: SharesUiState,
    onRefresh: () -> Unit,
    onShowExpiredChange: (Boolean) -> Unit,
    onCopy: (ShareLink) -> Unit,
    onSend: (ShareLink) -> Unit,
    onOpen: (ShareLink) -> Unit,
    onRevoke: (ShareLink) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        val showExpiredState = stringResource(if (state.showExpired) R.string.switch_state_on else R.string.switch_state_off)
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .semantics(mergeDescendants = true) {
                    stateDescription = showExpiredState
                }
                .toggleable(
                    value = state.showExpired,
                    role = Role.Switch,
                    onValueChange = onShowExpiredChange,
                )
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("show-expired-switch"),
        ) {
            Text(
                text = stringResource(R.string.share_show_expired),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = state.showExpired,
                onCheckedChange = null,
                modifier = Modifier.clearAndSetSemantics {},
            )
        }
        state.refreshError?.let {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = stringResource(R.string.shares_refresh_error),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            when {
                state.refreshing && state.shares.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.shares.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = stringResource(
                                if (state.showExpired) R.string.shares_empty_title else R.string.shares_empty_active_title,
                            ),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = stringResource(R.string.shares_empty_body),
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    items(items = state.shares, key = { it.id }) { share ->
                        ShareRow(
                            share = share,
                            onCopy = { onCopy(share) },
                            onSend = { onSend(share) },
                            onOpen = { onOpen(share) },
                            onRevoke = { onRevoke(share) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ShareRow(
    share: ShareLink,
    onCopy: () -> Unit,
    onSend: () -> Unit,
    onOpen: () -> Unit,
    onRevoke: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().testTag("share-row-${share.id}")) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = shareDisplayName(share.remotePath),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                    Text(
                        text = share.remotePath,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.MiddleEllipsis,
                    )
                }
                ShareStateBadge(share.state)
            }
            Text(
                text = stringResource(R.string.share_created_format, formatShareTime(share.createdAt)),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 10.dp),
            )
            Text(
                text = stringResource(
                    R.string.share_expiry_format,
                    share.expiresAt?.let(::formatShareTime) ?: stringResource(R.string.share_no_expiry),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                text = pluralStringResource(
                    R.plurals.share_downloads_format,
                    share.downloadCount,
                    share.downloadCount,
                    share.maxDownloads?.toString() ?: stringResource(R.string.share_unlimited),
                ),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (share.hasPin) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Icon(
                        Icons.Default.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(end = 4.dp),
                    )
                    Text(
                        text = stringResource(R.string.share_pin_protected),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
            ) {
                TextButton(onClick = onCopy, modifier = Modifier.testTag("share-copy-${share.id}")) {
                    Text(stringResource(R.string.copy))
                }
                TextButton(onClick = onSend, modifier = Modifier.testTag("share-send-${share.id}")) {
                    Text(stringResource(R.string.share))
                }
                TextButton(onClick = onOpen, modifier = Modifier.testTag("share-open-${share.id}")) {
                    Text(stringResource(R.string.open_in_browser))
                }
                TextButton(onClick = onRevoke, modifier = Modifier.testTag("share-revoke-${share.id}")) {
                    Text(
                        text = stringResource(R.string.share_revoke),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareStateBadge(state: ShareCacheState) {
    val label = when (state) {
        ShareCacheState.ACTIVE -> stringResource(R.string.share_state_active)
        ShareCacheState.EXPIRED -> stringResource(R.string.share_state_expired)
        ShareCacheState.EXHAUSTED -> stringResource(R.string.share_state_exhausted)
        ShareCacheState.REVOKED -> stringResource(R.string.share_state_revoked)
        ShareCacheState.UNKNOWN -> stringResource(R.string.unknown)
    }
    val tint = when (state) {
        ShareCacheState.ACTIVE -> MaterialTheme.colorScheme.primary
        ShareCacheState.EXPIRED,
        ShareCacheState.EXHAUSTED,
        ShareCacheState.REVOKED,
        -> MaterialTheme.colorScheme.error
        ShareCacheState.UNKNOWN -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = tint,
        border = BorderStroke(1.dp, tint),
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.semantics {
            stateDescription = label
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
fun ShareLinkCreateDialog(
    serverMaxTtlDays: Int?,
    busy: Boolean,
    error: ShareError?,
    onDismiss: () -> Unit,
    onCreate: (ShareLinkOptions) -> Unit,
) {
    var expiryChoice by remember { mutableStateOf(ShareExpiryChoice.NONE) }
    var customDateMillis by remember { mutableStateOf<Long?>(null) }
    var datePickerVisible by remember { mutableStateOf(false) }
    var maxDownloadsText by remember { mutableStateOf("") }
    var protectWithPin by remember { mutableStateOf(false) }
    val maxDownloads = maxDownloadsText.toIntOrNull()
    val maxDownloadsValid = maxDownloadsText.isEmpty() || (maxDownloads != null && maxDownloads in 1..9_999)
    val customValid = expiryChoice != ShareExpiryChoice.CUSTOM || customDateMillis != null
    val capDays = serverMaxTtlDays?.takeIf { it > 0 }
    val sevenDaysVisible = capDays == null || capDays >= 7

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text(stringResource(R.string.share_create_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = stringResource(R.string.share_expiry_label),
                    style = MaterialTheme.typography.titleSmall,
                )
                ExpiryChoiceRow(
                    label = stringResource(R.string.share_expiry_none),
                    selected = expiryChoice == ShareExpiryChoice.NONE,
                    enabled = !busy,
                    testTag = "share-expiry-none",
                    onClick = { expiryChoice = ShareExpiryChoice.NONE },
                )
                ExpiryChoiceRow(
                    label = stringResource(R.string.share_expiry_one_day),
                    selected = expiryChoice == ShareExpiryChoice.ONE_DAY,
                    enabled = !busy,
                    testTag = "share-expiry-one-day",
                    onClick = { expiryChoice = ShareExpiryChoice.ONE_DAY },
                )
                if (sevenDaysVisible) {
                    ExpiryChoiceRow(
                        label = stringResource(R.string.share_expiry_seven_days),
                        selected = expiryChoice == ShareExpiryChoice.SEVEN_DAYS,
                        enabled = !busy,
                        testTag = "share-expiry-seven-days",
                        onClick = { expiryChoice = ShareExpiryChoice.SEVEN_DAYS },
                    )
                }
                ExpiryChoiceRow(
                    label = stringResource(R.string.share_expiry_custom),
                    selected = expiryChoice == ShareExpiryChoice.CUSTOM,
                    enabled = !busy,
                    testTag = "share-expiry-custom",
                    onClick = { expiryChoice = ShareExpiryChoice.CUSTOM },
                )
                if (expiryChoice == ShareExpiryChoice.CUSTOM) {
                    OutlinedButton(
                        onClick = { datePickerVisible = true },
                        enabled = !busy,
                        modifier = Modifier.testTag("share-custom-date-button"),
                    ) {
                        Text(
                            customDateMillis?.let(::formatDatePickerDate)
                                ?: stringResource(R.string.share_select_date),
                        )
                    }
                    capDays?.let {
                        Text(
                            text = pluralStringResource(R.plurals.share_max_days_format, it, it),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                OutlinedTextField(
                    value = maxDownloadsText,
                    onValueChange = { value ->
                        maxDownloadsText = value.filter(Char::isDigit).take(4)
                    },
                    label = { Text(stringResource(R.string.share_max_downloads_label)) },
                    supportingText = { Text(stringResource(R.string.share_max_downloads_help)) },
                    isError = !maxDownloadsValid,
                    singleLine = true,
                    enabled = !busy,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share-max-downloads-field"),
                )
                if (!maxDownloadsValid) {
                    Text(
                        text = stringResource(R.string.share_max_downloads_invalid),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val protectState = stringResource(if (protectWithPin) R.string.switch_state_on else R.string.switch_state_off)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            stateDescription = protectState
                        }
                        .toggleable(
                            value = protectWithPin,
                            enabled = !busy,
                            role = Role.Checkbox,
                        ) { protectWithPin = it }
                        .testTag("share-pin-toggle"),
                ) {
                    Checkbox(
                        checked = protectWithPin,
                        onCheckedChange = null,
                        enabled = !busy,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Text(stringResource(R.string.share_protect_with_pin))
                }
                error?.let {
                    Text(
                        text = stringResource(
                            if (it == ShareError.FORBIDDEN) {
                                R.string.share_not_allowed
                            } else {
                                R.string.share_create_failed
                            },
                        ),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("share-create-error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onCreate(
                        ShareLinkOptions(
                            pin = protectWithPin,
                            expiresAt = shareExpiryInstant(expiryChoice, customDateMillis),
                            maxDownloads = maxDownloads,
                        ),
                    )
                },
                enabled = !busy && maxDownloadsValid && customValid,
                modifier = Modifier.testTag("share-create-submit"),
            ) {
                Text(stringResource(R.string.create))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !busy) {
                Text(stringResource(R.string.cancel))
            }
        },
    )

    if (datePickerVisible) {
        ShareDatePickerDialog(
            maxDays = capDays,
            initialSelectedDateMillis = customDateMillis,
            onDismiss = { datePickerVisible = false },
            onDateSelected = { millis ->
                customDateMillis = millis
                datePickerVisible = false
            },
        )
    }
}

@Composable
private fun ExpiryChoiceRow(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    testTag: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {}
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag(testTag),
    ) {
        RadioButton(
            selected = selected,
            onClick = null,
            enabled = enabled,
            modifier = Modifier.clearAndSetSemantics {},
        )
        Text(label)
    }
}

@Composable
private fun ShareDatePickerDialog(
    maxDays: Int?,
    initialSelectedDateMillis: Long?,
    onDismiss: () -> Unit,
    onDateSelected: (Long) -> Unit,
) {
    val zone = ZoneId.systemDefault()
    val today = remember { LocalDate.now(zone) }
    val lastDate = remember(maxDays) { maxDays?.let { today.plusDays(it.toLong()) } }
    val selectableDates = remember(maxDays) {
        object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long): Boolean {
                val date = Instant.ofEpochMilli(utcTimeMillis).atZone(ZoneOffset.UTC).toLocalDate()
                return !date.isBefore(today) && (lastDate == null || !date.isAfter(lastDate))
            }

            override fun isSelectableYear(year: Int): Boolean =
                year >= today.year && (lastDate == null || year <= lastDate.year)
        }
    }
    val pickerState = rememberDatePickerState(
        initialSelectedDateMillis = initialSelectedDateMillis,
        selectableDates = selectableDates,
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = { pickerState.selectedDateMillis?.let(onDateSelected) },
                enabled = pickerState.selectedDateMillis != null,
                modifier = Modifier.testTag("share-date-confirm"),
            ) {
                Text(stringResource(R.string.continue_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    ) {
        DatePicker(state = pickerState)
    }
}

@Composable
fun CreatedShareSheet(
    share: CreatedShare,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val shareLinkLabel = stringResource(R.string.share_link)
    val uriHandler = LocalUriHandler.current
    var includePin by remember { mutableStateOf(false) }
    val pin = share.passwordPin?.takeUnless { it.isEmpty() }
    val shareText = if (pin != null && includePin) {
        stringResource(R.string.share_text_with_pin_format, share.url, pin)
    } else {
        share.url
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(
                text = stringResource(R.string.share_created_title),
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(bottom = 16.dp),
            )
            Text(
                text = stringResource(R.string.share_url_label),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            SelectionContainer {
                Text(
                    text = share.url,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .testTag("created-share-url"),
                )
            }
            if (share.expiryClamped) {
                Text(
                    text = stringResource(
                        R.string.share_expiry_clamped_format,
                        share.expiresAt?.toEpochMilli()?.let(::formatShareTime) ?: stringResource(R.string.unknown),
                    ),
                    color = MaterialTheme.colorScheme.tertiary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
            if (pin != null) {
                Text(
                    text = stringResource(R.string.share_pin_value_format, pin),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .testTag("created-share-pin"),
                )
                Text(
                    text = stringResource(R.string.share_pin_once_warning),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp),
                )
                val includeState = stringResource(if (includePin) R.string.switch_state_on else R.string.switch_state_off)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics(mergeDescendants = true) {
                            stateDescription = includeState
                        }
                        .toggleable(
                            value = includePin,
                            role = Role.Checkbox,
                        ) { includePin = it }
                        .testTag("include-pin-toggle"),
                ) {
                    Checkbox(
                        checked = includePin,
                        onCheckedChange = null,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                    Text(stringResource(R.string.share_include_pin))
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        copyShareText(
                            context = context,
                            label = shareLinkLabel,
                            text = shareText,
                            sensitive = includePin && pin != null,
                        )
                    },
                    modifier = Modifier.testTag("created-share-copy"),
                ) {
                    Text(stringResource(R.string.copy))
                }
                OutlinedButton(
                    onClick = {
                        sendShareText(
                            context = context,
                            text = shareText,
                            chooserTitle = shareLinkLabel,
                        )
                    },
                    modifier = Modifier.testTag("created-share-send"),
                ) {
                    Text(stringResource(R.string.share))
                }
                Button(
                    onClick = { uriHandler.openUri(share.url) },
                    modifier = Modifier.testTag("created-share-open"),
                ) {
                    Text(stringResource(R.string.open_in_browser))
                }
            }
        }
    }
}

private fun shareExpiryInstant(choice: ShareExpiryChoice, customDateMillis: Long?): Instant? = when (choice) {
    ShareExpiryChoice.NONE -> null
    ShareExpiryChoice.ONE_DAY -> Instant.now().plus(1, ChronoUnit.DAYS)
    ShareExpiryChoice.SEVEN_DAYS -> Instant.now().plus(7, ChronoUnit.DAYS)
    ShareExpiryChoice.CUSTOM -> customDateMillis?.let { millis ->
        val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
        date.atTime(LocalTime.of(23, 59, 59)).atZone(ZoneId.systemDefault()).toInstant()
    }
}

private fun formatDatePickerDate(millis: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    return DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()))
}

internal fun formatShareTime(timestamp: Long): String {
    if (timestamp <= 0L) return "—"
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(timestamp))
}

internal fun shareDisplayName(remotePath: String): String {
    val parsed = runCatching { RemotePath.parse(remotePath) }.getOrNull()
    return parsed?.name?.takeUnless { it.isEmpty() }
        ?: remotePath.substringAfterLast('/').ifEmpty { remotePath }
}
