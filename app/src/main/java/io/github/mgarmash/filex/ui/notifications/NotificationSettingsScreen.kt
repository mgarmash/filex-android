@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.notifications

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.settings.DEFAULT_NOTIFICATION_CATEGORIES
import io.github.mgarmash.filex.data.settings.NotificationCategory
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.push.PushRegistrationFailureReason
import io.github.mgarmash.filex.push.UnifiedPushControllerState
import io.github.mgarmash.filex.push.UnifiedPushError
import io.github.mgarmash.filex.push.UnifiedPushPhase
import io.github.mgarmash.filex.ui.account.displayLabel
import io.github.mgarmash.filex.ui.account.hostLabel
import io.github.mgarmash.filex.ui.account.userLabel
import java.util.Date
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

private const val UNIFIEDPUSH_DISTRIBUTORS_URL = "https://unifiedpush.org/users/distributors/"

data class NotificationSettingsAccountItem(
    val account: ServerAccount,
    val requiresReauth: Boolean,
)

@Composable
fun NotificationSettingsRoute(
    container: AppContainer,
    onBack: () -> Unit,
    accountId: AccountId? = null,
    modifier: Modifier = Modifier,
) {
    val categories by container.settingsStore.notificationCategories.collectAsStateWithLifecycle(
        initialValue = DEFAULT_NOTIFICATION_CATEGORIES,
    )
    val accounts by container.accountRepository.observeAccounts().collectAsStateWithLifecycle(initialValue = emptyList())
    val authStates by container.accountRepository.observeAuthStates().collectAsStateWithLifecycle(initialValue = emptyMap())
    var chosenAccountId by remember(accountId) { mutableStateOf(accountId) }
    val effectiveAccountId = chosenAccountId?.takeIf { id -> accounts.any { it.id == id } }
        ?: accountId?.takeIf { id -> accounts.any { it.id == id } }
        ?: accounts.firstOrNull()?.id
    val unifiedPushController = remember(container, effectiveAccountId) {
        effectiveAccountId?.let(container::unifiedPushController)
    }
    val unifiedPushState by remember(unifiedPushController) {
        unifiedPushController?.state ?: flowOf(UnifiedPushControllerState())
    }.collectAsStateWithLifecycle(initialValue = UnifiedPushControllerState())
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    NotificationSettingsContent(
        accountItems = accounts.map { account ->
            NotificationSettingsAccountItem(
                account = account,
                requiresReauth = authStates[account.id] is AuthState.Reauthenticate,
            )
        },
        currentAccountId = effectiveAccountId,
        onAccountSelected = { chosenAccountId = it },
        enabledCategories = categories,
        onCategoryChange = { category, enabled ->
            scope.launch {
                val current = container.settingsStore.notificationCategories.first()
                container.settingsStore.setNotificationCategories(
                    if (enabled) current + category else current - category,
                )
            }
        },
        unifiedPushState = unifiedPushState,
        onInstantPushChange = { enabled ->
            unifiedPushController?.let { controller ->
                if (enabled) {
                    activity?.let(controller::enable)
                } else {
                    controller.disable()
                }
            }
        },
        onInstantPushCredentials = { password, totp ->
            unifiedPushController?.submitCredentials(password, totp)
        },
        onInstantPushCancel = {
            unifiedPushController?.cancelEnable()
        },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun NotificationSettingsContent(
    accountItems: List<NotificationSettingsAccountItem> = emptyList(),
    currentAccountId: AccountId? = null,
    onAccountSelected: (AccountId) -> Unit = {},
    enabledCategories: Set<NotificationCategory>,
    onCategoryChange: (NotificationCategory, Boolean) -> Unit,
    unifiedPushState: UnifiedPushControllerState,
    onInstantPushChange: (Boolean) -> Unit,
    onInstantPushCredentials: (String, String?) -> Unit,
    onInstantPushCancel: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val permissionRequired = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    fun notificationsPermissionGranted(): Boolean =
        !permissionRequired ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    var permissionGranted by remember { mutableStateOf(notificationsPermissionGranted()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                permissionGranted = notificationsPermissionGranted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        permissionGranted = granted
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            contentDescription = stringResource(R.string.back),
                        )
                    }
                },
                title = { Text(stringResource(R.string.notification_settings_title)) },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.notification_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(
                            when {
                                !permissionRequired -> R.string.notification_permission_not_required
                                permissionGranted -> R.string.notification_permission_allowed
                                else -> R.string.notification_permission_denied
                            },
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (permissionRequired && !permissionGranted) {
                        Button(
                            onClick = { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            modifier = Modifier.padding(top = 12.dp),
                        ) {
                            Text(stringResource(R.string.allow_notifications))
                        }
                    }
                }
            }

            if (accountItems.size > 1) {
                Text(
                    stringResource(R.string.choose_notification_account),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    accountItems.forEachIndexed { index, item ->
                        ListItem(
                            headlineContent = { Text(item.account.displayLabel()) },
                            supportingContent = {
                                Column {
                                    Text("${item.account.hostLabel()} · ${item.account.userLabel()}")
                                    if (item.requiresReauth) {
                                        Text(
                                            stringResource(R.string.account_needs_sign_in),
                                            color = MaterialTheme.colorScheme.error,
                                        )
                                    }
                                }
                            },
                            leadingContent = {
                                RadioButton(
                                    selected = item.account.id == currentAccountId,
                                    onClick = null,
                                )
                            },
                            modifier = Modifier
                                .semantics(mergeDescendants = true) {}
                                .clickable(
                                    role = Role.RadioButton,
                                    onClickLabel = item.account.displayLabel(),
                                ) { onAccountSelected(item.account.id) },
                        )
                        if (index < accountItems.lastIndex) HorizontalDivider()
                    }
                }
            }

            InstantPushCard(
                state = unifiedPushState,
                onChange = onInstantPushChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
            )

            Text(
                text = stringResource(R.string.notification_categories_title),
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            NotificationCategory.entries.forEachIndexed { index, category ->
                NotificationCategoryRow(
                    category = category,
                    enabled = category in enabledCategories,
                    onChange = { enabled -> onCategoryChange(category, enabled) },
                )
                if (index < NotificationCategory.entries.lastIndex) HorizontalDivider()
            }

            ListItem(
                headlineContent = { Text(stringResource(R.string.android_channel_settings)) },
                supportingContent = { Text(stringResource(R.string.android_channel_settings_body)) },
                modifier = Modifier
                    .semantics(mergeDescendants = true) {}
                    .clickable(
                        onClickLabel = stringResource(R.string.android_channel_settings),
                        role = Role.Button,
                    ) {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        context.startActivity(intent)
                    }
                    .padding(top = 8.dp),
            )

            Text(
                text = stringResource(R.string.notification_delivery_limits),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
            )
        }
    }

    if (unifiedPushState.phase == UnifiedPushPhase.CREDENTIALS_REQUIRED) {
        InstantPushCredentialsDialog(
            state = unifiedPushState,
            onSubmit = onInstantPushCredentials,
            onCancel = onInstantPushCancel,
        )
    }
}

@Composable
private fun InstantPushCard(
    state: UnifiedPushControllerState,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val registration = state.registration
    val inProgress = state.phase != UnifiedPushPhase.IDLE && state.phase != UnifiedPushPhase.ERROR
    val distributor = remember(registration.distributor) { distributorLabel(context, registration.distributor) }
    val registeredAt = registration.registeredAt
    val registeredDate = remember(registeredAt) {
        registeredAt?.let {
            android.text.format.DateFormat.getMediumDateFormat(context).format(Date(it))
        }
    }

    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.instant_notifications_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = when {
                            registration.enabled && registration.reauthRequired ->
                                stringResource(R.string.instant_notifications_reauth_needed)
                            registration.enabled ->
                                stringResource(
                                    R.string.instant_notifications_status_format,
                                    distributor,
                                    registeredDate ?: stringResource(R.string.unknown_time),
                                )
                            else -> stringResource(R.string.instant_notifications_status_polling)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                val switchState = stringResource(
                    if (registration.enabled && !registration.reauthRequired) {
                        R.string.switch_state_on
                    } else {
                        R.string.switch_state_off
                    },
                )
                Switch(
                    checked = registration.enabled && !registration.reauthRequired,
                    enabled = !inProgress,
                    onCheckedChange = onChange,
                    modifier = Modifier.semantics { stateDescription = switchState },
                )
            }

            if (inProgress) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 12.dp))
                instantPushProgressText(state.phase)?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }

            state.error?.let { error ->
                Text(
                    text = instantPushErrorText(error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 12.dp),
                )
                if (error is UnifiedPushError.NoDistributor) {
                    TextButton(onClick = { uriHandler.openUri(UNIFIEDPUSH_DISTRIBUTORS_URL) }) {
                        Text(stringResource(R.string.instant_notifications_get_distributor))
                    }
                }
            }

            if (registration.enabled && registration.reauthRequired && !inProgress) {
                TextButton(
                    onClick = { onChange(true) },
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    Text(stringResource(R.string.instant_notifications_reenable))
                }
            }

            Text(
                text = stringResource(R.string.instant_notifications_disable_server_note),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

@Composable
private fun InstantPushCredentialsDialog(
    state: UnifiedPushControllerState,
    onSubmit: (String, String?) -> Unit,
    onCancel: () -> Unit,
) {
    var password by remember { mutableStateOf("") }
    var totp by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text(stringResource(R.string.instant_notifications_password_title)) },
        text = {
            Column {
                Text(stringResource(R.string.instant_notifications_password_body))
                Text(
                    text = stringResource(R.string.instant_notifications_login_format, state.login),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 12.dp),
                )
                state.error?.let { error ->
                    instantPushCredentialsErrorText(error)?.let {
                        Text(
                            text = it,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text(stringResource(R.string.instant_password_label)) },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                )
                if (state.totpRequired) {
                    OutlinedTextField(
                        value = totp,
                        onValueChange = { totp = it.filter(Char::isDigit).take(8) },
                        label = { Text(stringResource(R.string.instant_totp_label)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSubmit(password, totp.takeUnless { it.isBlank() }) },
                enabled = password.isNotEmpty(),
            ) {
                Text(stringResource(R.string.instant_continue))
            }
        },
        dismissButton = {
            TextButton(onClick = onCancel) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
private fun instantPushProgressText(phase: UnifiedPushPhase): String? = when (phase) {
    UnifiedPushPhase.CHECKING_DISTRIBUTOR -> stringResource(R.string.instant_progress_distributor)
    UnifiedPushPhase.SIGNING_IN -> stringResource(R.string.instant_progress_signing_in)
    UnifiedPushPhase.CHECKING_SERVER -> stringResource(R.string.instant_progress_checking_server)
    UnifiedPushPhase.WAITING_FOR_ENDPOINT -> stringResource(R.string.instant_progress_waiting_endpoint)
    UnifiedPushPhase.SUBSCRIBING -> stringResource(R.string.instant_progress_subscribing)
    UnifiedPushPhase.IDLE,
    UnifiedPushPhase.CREDENTIALS_REQUIRED,
    UnifiedPushPhase.ERROR,
    -> null
}

@Composable
private fun instantPushCredentialsErrorText(error: UnifiedPushError): String? = when (error) {
    UnifiedPushError.TotpRequired -> stringResource(R.string.instant_totp_required)
    UnifiedPushError.InvalidCredentials -> stringResource(R.string.instant_invalid_credentials)
    UnifiedPushError.SignInFailed -> stringResource(R.string.instant_signin_failed)
    else -> null
}

@Composable
private fun instantPushErrorText(error: UnifiedPushError): String = when (error) {
    UnifiedPushError.NoDistributor -> stringResource(R.string.instant_error_no_distributor)
    UnifiedPushError.DistributorUnavailable -> stringResource(R.string.instant_error_distributor_unavailable)
    UnifiedPushError.MissingAccount -> stringResource(R.string.instant_error_missing_account)
    UnifiedPushError.TotpRequired -> stringResource(R.string.instant_totp_required)
    UnifiedPushError.InvalidCredentials -> stringResource(R.string.instant_invalid_credentials)
    UnifiedPushError.CaptchaRequired -> stringResource(R.string.instant_error_captcha)
    UnifiedPushError.SignInFailed -> stringResource(R.string.instant_signin_failed)
    UnifiedPushError.ServerCheckFailed -> stringResource(R.string.instant_error_server_check)
    is UnifiedPushError.PushUnavailable -> pushUnavailableText(error.reason)
    UnifiedPushError.MissingVapidKey -> stringResource(R.string.instant_error_missing_vapid)
    UnifiedPushError.EndpointKeysMissing,
    UnifiedPushError.EndpointKeysInvalid,
    -> stringResource(R.string.instant_error_endpoint_keys)
    is UnifiedPushError.EndpointRefused ->
        stringResource(R.string.instant_error_endpoint_refused_format, error.host)
    is UnifiedPushError.RegistrationFailed -> registrationFailureText(error.reason)
    UnifiedPushError.SubscribeFailed -> stringResource(R.string.instant_error_subscribe_failed)
}

@Composable
private fun pushUnavailableText(reason: String?): String = when (reason) {
    "disabled" -> stringResource(R.string.instant_push_reason_disabled)
    "no_secret_key" -> stringResource(R.string.instant_push_reason_no_secret_key)
    "key_unreadable" -> stringResource(R.string.instant_push_reason_key_unreadable)
    else -> stringResource(R.string.instant_push_reason_unknown_format, reason ?: stringResource(R.string.unknown))
}

@Composable
private fun registrationFailureText(reason: PushRegistrationFailureReason): String = stringResource(
    when (reason) {
        PushRegistrationFailureReason.INTERNAL_ERROR -> R.string.instant_registration_failed_internal
        PushRegistrationFailureReason.NETWORK -> R.string.instant_registration_failed_network
        PushRegistrationFailureReason.ACTION_REQUIRED -> R.string.instant_registration_failed_action_required
        PushRegistrationFailureReason.VAPID_REQUIRED -> R.string.instant_registration_failed_vapid
        PushRegistrationFailureReason.UNKNOWN -> R.string.instant_registration_failed_unknown
    },
)

private fun distributorLabel(context: Context, packageName: String?): String {
    if (packageName.isNullOrBlank()) return context.getString(R.string.unknown)
    return runCatching {
        val packageManager = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.getApplicationInfo(packageName, 0)
        }
        info.loadLabel(packageManager).toString()
    }.getOrDefault(packageName)
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
private fun NotificationCategoryRow(
    category: NotificationCategory,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val stateText = stringResource(if (enabled) R.string.switch_state_on else R.string.switch_state_off)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                stateDescription = stateText
            }
            .toggleable(
                value = enabled,
                role = Role.Switch,
                onValueChange = onChange,
            )
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = notificationCategoryLabel(category),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = enabled,
            onCheckedChange = null,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

@Composable
private fun notificationCategoryLabel(category: NotificationCategory): String = stringResource(
    when (category) {
        NotificationCategory.INCOMING_FILES -> R.string.notification_category_incoming_files
        NotificationCategory.COMMENTS -> R.string.notification_category_comments
        NotificationCategory.PROBLEMS -> R.string.notification_category_problems
        NotificationCategory.SHARES -> R.string.notification_category_shares
        NotificationCategory.MY_FILE_ACTIVITY -> R.string.notification_category_my_file_activity
        NotificationCategory.SERVER -> R.string.notification_category_server
        NotificationCategory.SYNC -> R.string.notification_category_sync
        NotificationCategory.TRANSFERS -> R.string.notification_category_transfers
    },
)
