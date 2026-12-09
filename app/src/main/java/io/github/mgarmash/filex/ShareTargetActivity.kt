package io.github.mgarmash.filex

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.data.repo.UploadCollisionDecision
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import io.github.mgarmash.filex.work.ServerConnection
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Folder picker target for the system share sheet. */
class ShareTargetActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val shared = intent.sharedUris()
        if (shared.isEmpty()) {
            finish()
            return
        }
        val container = (application as FilexApp).container
        setContent {
            FilexTheme {
                SharePickerScreen(
                    container = container,
                    sharedUris = shared,
                    requestNotificationPermission = ::requestNotificationPermission,
                    finish = { finish() },
                )
            }
        }
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun Intent.sharedUris(): List<Uri> = when (action) {
        Intent.ACTION_SEND -> listOfNotNull(parcelableUri(Intent.EXTRA_STREAM))
        Intent.ACTION_SEND_MULTIPLE -> parcelableUriList(Intent.EXTRA_STREAM)
        else -> emptyList()
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableUri(name: String): Uri? = if (Build.VERSION.SDK_INT >= 33) {
        getParcelableExtra(name, Uri::class.java)
    } else {
        getParcelableExtra(name)
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableUriList(name: String): List<Uri> = if (Build.VERSION.SDK_INT >= 33) {
        getParcelableArrayListExtra(name, Uri::class.java).orEmpty()
    } else {
        getParcelableArrayListExtra<Uri>(name).orEmpty()
    }
}

private data class SharedUpload(val uri: Uri, val displayName: String)
private data class PickerRow(val label: String, val path: RemotePath)
private data class Collision(val upload: SharedUpload, val existing: RemoteEntry)

@Composable
private fun SharePickerScreen(
    container: AppContainer,
    sharedUris: List<Uri>,
    requestNotificationPermission: () -> Unit,
    finish: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var signedIn by remember { mutableStateOf<Boolean?>(null) }
    var accounts by remember { mutableStateOf<List<ServerAccount>>(emptyList()) }
    var selectedAccountId by remember { mutableStateOf<AccountId?>(null) }
    var accountPickerVisible by remember { mutableStateOf(false) }
    var connection by remember { mutableStateOf<ServerConnection?>(null) }
    var stack by remember { mutableStateOf<List<RemotePath>>(emptyList()) }
    var rows by remember { mutableStateOf<List<PickerRow>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var writable by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<List<SharedUpload>>(emptyList()) }
    var listingEntries by remember { mutableStateOf<List<RemoteEntry>>(emptyList()) }
    var collision by remember { mutableStateOf<Collision?>(null) }

    LaunchedEffect(Unit) {
        container.accountRepository.initialized.first { it }
        val signingOut = container.accountRepository.signingOutAccountIds.first()
        val availableAccounts = container.accountRepository.observeAccounts().first()
            .filter { it.id !in signingOut }
        if (availableAccounts.isEmpty()) {
            Toast.makeText(context, R.string.share_sign_in_first, Toast.LENGTH_LONG).show()
            finish()
        } else {
            accounts = availableAccounts
            selectedAccountId = chooseInitialShareAccount(
                accounts = availableAccounts,
                lastShareAccountId = container.settingsStore.lastShareAccountId.first(),
                activeAccountId = container.accountRepository.activeAccountId.value,
            )
            accountPickerVisible = availableAccounts.size > 1
            signedIn = true
        }
    }

    LaunchedEffect(selectedAccountId, accountPickerVisible) {
        val accountId = selectedAccountId
        connection = if (accountId != null && !accountPickerVisible) {
            stack = emptyList()
            rows = emptyList()
            listingEntries = emptyList()
            pending = emptyList()
            collision = null
            container.connectionProvider.connection(accountId)
        } else {
            null
        }
    }

    LaunchedEffect(stack, connection) {
        val api = connection?.api ?: return@LaunchedEffect
        loading = true
        error = null
        try {
            if (stack.isEmpty()) {
                rows = api.storages().map { PickerRow(it, RemotePath(it, "")) }
                writable = false
            } else {
                val current = stack.last()
                val listing = api.list(current)
                rows = listing.entries.filter { it.type == EntryType.DIR }.map { PickerRow(it.path.name, it.path) }
                writable = !listing.readOnly
                listingEntries = listing.entries
            }
        } catch (e: Exception) {
            error = e.message
            rows = emptyList()
            writable = false
        }
        loading = false
    }

    if (signedIn != true) return

    if (accountPickerVisible) {
        ShareAccountPicker(
            accounts = accounts,
            selectedAccountId = selectedAccountId,
            onSelect = { selectedAccountId = it },
            onContinue = { accountPickerVisible = false },
            onCancel = finish,
        )
        return
    }

    lateinit var processNext: () -> Unit
    processNext = processNext@{
        val item = pending.firstOrNull()
        if (item == null) {
            Toast.makeText(context, R.string.uploads_enqueued, Toast.LENGTH_SHORT).show()
            finish()
            return@processNext
        }
        val existing = listingEntries.firstOrNull { it.type == EntryType.FILE && it.path.name == item.displayName }
        if (existing != null) {
            collision = Collision(item, existing)
            return@processNext
        }
        collision = null
        scope.launch {
            container.transferRepository.enqueueUpload(
                accountId = connection?.accountId ?: return@launch,
                dir = stack.last(),
                uri = item.uri,
                displayName = item.displayName,
                decision = UploadCollisionDecision.KEEP_BOTH,
            )
            pending = pending.drop(1)
            processNext()
        }
    }

    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(stringResource(R.string.choose_upload_folder), style = MaterialTheme.typography.headlineSmall)
                if (stack.isNotEmpty()) {
                    TextButton(onClick = { stack = stack.dropLast(1) }) { Text(stringResource(R.string.back)) }
                }
            }
            Text(
                text = stack.lastOrNull()?.toString() ?: stringResource(R.string.files),
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 12.dp),
            )
            when {
                loading -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                error != null -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(error.orEmpty(), color = MaterialTheme.colorScheme.error)
                }
                rows.isEmpty() -> Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.empty_folder))
                }
                else -> LazyColumn(modifier = Modifier.weight(1f)) {
                    items(rows, key = { it.path.toString() }) { row ->
                        Text(
                            text = if (row.path.isRoot) row.label else row.path.name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .semantics(mergeDescendants = true) {}
                                .clickable(
                                    onClickLabel = stringResource(R.string.open_folder),
                                    role = Role.Button,
                                ) { stack = stack + row.path }
                                .padding(vertical = 14.dp),
                        )
                    }
                }
            }
            Button(
                onClick = {
                    requestNotificationPermission()
                    selectedAccountId?.let { accountId ->
                        scope.launch { container.settingsStore.setLastShareAccount(accountId) }
                    }
                    pending = sharedUris.map { SharedUpload(it, context.displayNameFor(it)) }
                    processNext()
                },
                enabled = writable && pending.isEmpty(),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.upload_here))
            }
        }
    }

    collision?.let { current ->
        AlertDialog(
            onDismissRequest = {
                collision = null
                pending = pending.drop(1)
                processNext()
            },
            title = { Text(stringResource(R.string.file_exists_title)) },
            text = { Text(stringResource(R.string.file_exists_message, current.upload.displayName)) },
            confirmButton = {
                TextButton(onClick = {
                    val item = current.upload
                    collision = null
                    scope.launch {
                        container.transferRepository.enqueueUpload(
                            accountId = connection?.accountId ?: return@launch,
                            dir = stack.last(),
                            uri = item.uri,
                            displayName = item.displayName,
                            decision = UploadCollisionDecision.REPLACE,
                            replacedSignature = TransferRepository.remoteSignature(current.existing.size, current.existing.lastModified),
                        )
                        pending = pending.drop(1)
                        processNext()
                    }
                }) { Text(stringResource(R.string.replace)) }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val item = current.upload
                        val used = listingEntries.map { it.path.name }.toSet()
                        var index = 2
                        var name = TransferRepository.numberedCopyName(item.displayName, index)
                        while (name in used) {
                            index++
                            name = TransferRepository.numberedCopyName(item.displayName, index)
                        }
                        collision = null
                        scope.launch {
                            container.transferRepository.enqueueUpload(
                                accountId = connection?.accountId ?: return@launch,
                                dir = stack.last(),
                                uri = item.uri,
                                displayName = name,
                                decision = UploadCollisionDecision.KEEP_BOTH,
                            )
                            pending = pending.drop(1)
                            processNext()
                        }
                    }) { Text(stringResource(R.string.keep_both)) }
                    TextButton(onClick = {
                        collision = null
                        pending = pending.drop(1)
                        processNext()
                    }) { Text(stringResource(R.string.cancel)) }
                }
            },
        )
    }
}


@Composable
internal fun ShareAccountPicker(
    accounts: List<ServerAccount>,
    selectedAccountId: AccountId?,
    onSelect: (AccountId) -> Unit,
    onContinue: () -> Unit,
    onCancel: () -> Unit,
) {
    Scaffold { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
        ) {
            Text(stringResource(R.string.choose_share_account), style = MaterialTheme.typography.headlineSmall)
            LazyColumn(modifier = Modifier.weight(1f).padding(top = 12.dp)) {
                items(accounts, key = { it.id.value }) { account ->
                    val selected = account.id == selectedAccountId
                    Text(
                        text = listOf(account.displayName ?: account.serverUrl, account.email).filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodyLarge,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .semantics(mergeDescendants = true) {}
                            .clickable(role = Role.Button) { onSelect(account.id) }
                            .padding(vertical = 14.dp)
                            .testTag("share-account-${account.id.value}"),
                    )
                }
            }
            Button(
                onClick = onContinue,
                enabled = selectedAccountId != null,
                modifier = Modifier.fillMaxWidth().testTag("share-account-continue"),
            ) {
                Text(stringResource(R.string.continue_button))
            }
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().testTag("share-account-cancel")) {
                Text(stringResource(R.string.cancel))
            }
        }
    }
}

private fun android.content.Context.displayNameFor(uri: Uri): String {
    val queried = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getString(index) else null
        }
    }.getOrNull()
    return queried?.substringAfterLast('/')?.takeIf { it.isNotBlank() && it != "." && it != ".." && !it.contains('/') }
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() && !it.contains('/') }
        ?: getString(R.string.default_shared_file_name)
}
