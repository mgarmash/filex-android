package io.github.mgarmash.filex.ui.transfers

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Upload
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.repo.TransferRepository
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.work.OpenFileBus
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File
import kotlinx.coroutines.launch

internal fun finishedTransferOwnerAccountIds(rows: List<TransferRow>): List<AccountId> = rows
    .filter { it.state == TransferState.DONE || it.state == TransferState.FAILED || it.state == TransferState.CANCELLED }
    .map { it.accountId }
    .distinct()

@Composable
fun TransfersScreen(
    repository: TransferRepository,
    accountLabels: Map<AccountId, String>,
    openFileBus: OpenFileBus,
    modifier: Modifier = Modifier,
) {
    val rows by repository.observeQueue().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val speedTracker = remember { TransferSpeedTracker() }
    LaunchedEffect(rows) { speedTracker.update(rows) }

    Column(modifier = modifier.padding(horizontal = 16.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.transfers), style = MaterialTheme.typography.headlineSmall)
            TextButton(
                onClick = {
                    scope.launch {
                        finishedTransferOwnerAccountIds(rows).forEach { repository.clearFinished(it) }
                    }
                },
                enabled = finishedTransferOwnerAccountIds(rows).isNotEmpty(),
            ) {
                Text(stringResource(R.string.clear_finished))
            }
        }
        if (rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.no_transfers), style = MaterialTheme.typography.bodyLarge)
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(rows, key = { it.id }) { row ->
                    TransferRowCard(
                        row = row,
                        accountLabel = accountLabels[row.accountId] ?: row.accountId.value,
                        speedBytesPerSecond = speedTracker.speeds[row.id],
                        onCancel = { scope.launch { repository.cancel(row.accountId, row.id) } },
                        onRetry = { scope.launch { repository.retry(row.accountId, row.id) } },
                        onOpen = {
                            openFileBus.emit(
                                OpenFileRequest(
                                    File(row.localUri),
                                    row.mime,
                                    forceExternal = row.purpose == TransferPurpose.OPEN_EXTERNAL,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun TransferRowCard(
    row: TransferRow,
    accountLabel: String,
    speedBytesPerSecond: Long?,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onOpen: () -> Unit,
) {
    val context = LocalContext.current
    val active = row.state == TransferState.QUEUED || row.state == TransferState.RUNNING
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = if (row.direction == TransferDirection.DOWN) Icons.Default.Download else Icons.Default.Upload,
                contentDescription = stringResource(
                    if (row.direction == TransferDirection.DOWN) R.string.direction_download else R.string.direction_upload,
                ),
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = row.displayName,
                modifier = Modifier.weight(1f),
                maxLines = 1,
                style = MaterialTheme.typography.bodyLarge,
            )
            Text(stateLabel(row.state))
        }
        val progress = if (row.size > 0) (row.bytesDone.toFloat() / row.size.toFloat()).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(
            progress = { if (row.size > 0) progress else 0f },
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
        )
        Text(
            text = accountLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        val sizeText = if (row.size > 0) {
            stringResource(
                R.string.transfer_progress_bytes,
                Formatter.formatShortFileSize(context, row.bytesDone),
                Formatter.formatShortFileSize(context, row.size),
            )
        } else {
            Formatter.formatShortFileSize(context, row.bytesDone)
        }
        val speedText = speedBytesPerSecond?.takeIf { active && it > 0 }?.let {
            stringResource(R.string.transfer_speed, Formatter.formatShortFileSize(context, it))
        }
        Text(
            text = listOfNotNull(sizeText, speedText).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 4.dp),
        )
        row.error?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (active) {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("transfer-cancel-${row.id}")) {
                    Text(stringResource(R.string.cancel))
                }
            }
            if (row.state == TransferState.FAILED || row.state == TransferState.CANCELLED) {
                TextButton(onClick = onRetry, modifier = Modifier.testTag("transfer-retry-${row.id}")) {
                    Text(stringResource(R.string.retry))
                }
            }
            if (row.state == TransferState.DONE && row.direction == TransferDirection.DOWN && row.purpose != TransferPurpose.SAVE_AS) {
                TextButton(onClick = onOpen) { Text(stringResource(R.string.open)) }
            }
        }
    }
}

@Composable
private fun stateLabel(state: TransferState): String = stringResource(
    when (state) {
        TransferState.QUEUED -> R.string.state_queued
        TransferState.RUNNING -> R.string.state_running
        TransferState.DONE -> R.string.state_done
        TransferState.FAILED -> R.string.state_failed
        TransferState.CANCELLED -> R.string.state_cancelled
    },
)

private class TransferSpeedTracker {
    private data class Point(val bytes: Long, val at: Long)

    private val previous = mutableMapOf<Long, Point>()
    val speeds = mutableStateMapOf<Long, Long>()

    fun update(rows: List<TransferRow>) {
        val activeIds = rows.filter { it.state == TransferState.RUNNING || it.state == TransferState.QUEUED }.map { it.id }.toSet()
        previous.keys.retainAll(activeIds)
        speeds.keys.retainAll(activeIds)
        rows.filter { it.id in activeIds }.forEach { row ->
            val last = previous[row.id]
            if (last != null && row.updatedAt > last.at && row.bytesDone >= last.bytes) {
                val elapsed = row.updatedAt - last.at
                if (elapsed > 0) speeds[row.id] = (row.bytesDone - last.bytes) * 1000L / elapsed
            }
            previous[row.id] = Point(row.bytesDone, row.updatedAt)
        }
    }
}
