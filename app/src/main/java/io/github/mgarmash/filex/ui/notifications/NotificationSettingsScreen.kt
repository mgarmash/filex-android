@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.notifications

import android.Manifest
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.AppContainer
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.settings.DEFAULT_NOTIFICATION_CATEGORIES
import io.github.mgarmash.filex.data.settings.NotificationCategory
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun NotificationSettingsRoute(
    container: AppContainer,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val categories by container.settingsStore.notificationCategories.collectAsStateWithLifecycle(
        initialValue = DEFAULT_NOTIFICATION_CATEGORIES,
    )
    val scope = rememberCoroutineScope()

    NotificationSettingsContent(
        enabledCategories = categories,
        onCategoryChange = { category, enabled ->
            scope.launch {
                val current = container.settingsStore.notificationCategories.first()
                container.settingsStore.setNotificationCategories(
                    if (enabled) current + category else current - category,
                )
            }
        },
        onBack = onBack,
        modifier = modifier,
    )
}

@Composable
fun NotificationSettingsContent(
    enabledCategories: Set<NotificationCategory>,
    onCategoryChange: (NotificationCategory, Boolean) -> Unit,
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
                    .clickable {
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
}

@Composable
private fun NotificationCategoryRow(
    category: NotificationCategory,
    enabled: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
    ) {
        Text(
            text = notificationCategoryLabel(category),
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = enabled,
            onCheckedChange = onChange,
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
