package io.github.mgarmash.filex.ui.offline

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.data.settings.SyncInterval

enum class PinFreshness { IN_SYNC, QUEUED, SYNCING, STALE_ERROR, OFFLINE_UNKNOWN }

data class PinBadgeState(
    val availability: Availability,
    val freshness: PinFreshness? = null,
    val lastSuccessAt: Long? = null,
    val pinId: Long? = null,
    val favorite: Boolean = false,
)

fun classifyPinFreshness(pin: PinRow, interval: SyncInterval, nowMillis: Long): PinFreshness = when (pin.status) {
    PinStatus.QUEUED -> PinFreshness.QUEUED
    PinStatus.SYNCING -> PinFreshness.SYNCING
    PinStatus.ERROR, PinStatus.REMOTE_MISSING, PinStatus.LOCAL_MISSING,
    PinStatus.HOLDING, PinStatus.AUTH_REQUIRED,
    -> PinFreshness.STALE_ERROR
    PinStatus.IDLE -> {
        val lastSuccessAt = pin.lastSuccessAt ?: return PinFreshness.OFFLINE_UNKNOWN
        val intervalMillis = interval.millisOrNull()
        if (intervalMillis != null && nowMillis - lastSuccessAt > intervalMillis) {
            PinFreshness.STALE_ERROR
        } else {
            PinFreshness.IN_SYNC
        }
    }
}

fun aggregatePinFreshness(pins: List<PinRow>, interval: SyncInterval, nowMillis: Long): PinFreshness? {
    if (pins.isEmpty()) return null
    val states = pins.map { classifyPinFreshness(it, interval, nowMillis) }
    return when {
        states.any { it == PinFreshness.STALE_ERROR } -> PinFreshness.STALE_ERROR
        states.any { it == PinFreshness.SYNCING } -> PinFreshness.SYNCING
        states.any { it == PinFreshness.QUEUED } -> PinFreshness.QUEUED
        states.any { it == PinFreshness.OFFLINE_UNKNOWN } -> PinFreshness.OFFLINE_UNKNOWN
        else -> PinFreshness.IN_SYNC
    }
}

fun freshnessWithNetwork(freshness: PinFreshness, networkAvailable: Boolean): PinFreshness =
    if (!networkAvailable && freshness == PinFreshness.IN_SYNC) PinFreshness.OFFLINE_UNKNOWN else freshness

fun formatLastSyncRelative(lastSuccessAt: Long, nowMillis: Long = System.currentTimeMillis()): String =
    DateUtils.getRelativeTimeSpanString(
        lastSuccessAt,
        nowMillis,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()

private fun SyncInterval.millisOrNull(): Long? = when (this) {
    SyncInterval.M15 -> 15L * 60L * 1000L
    SyncInterval.M30 -> 30L * 60L * 1000L
    SyncInterval.H1 -> 60L * 60L * 1000L
    SyncInterval.H6 -> 6L * 60L * 60L * 1000L
    SyncInterval.MANUAL -> null
}

private data class FreshnessVisual(
    val icon: ImageVector,
    val label: String,
    val tint: Color,
    val container: Color,
    val content: Color,
)

@Composable
private fun freshnessVisual(freshness: PinFreshness, lastSuccessAt: Long?): FreshnessVisual {
    val colors = MaterialTheme.colorScheme
    return when (freshness) {
        PinFreshness.IN_SYNC -> {
            val label = lastSuccessAt?.let {
                stringResource(R.string.pin_freshness_in_sync_at_format, formatLastSyncRelative(it))
            } ?: stringResource(R.string.pin_freshness_in_sync)
            FreshnessVisual(
                icon = Icons.Default.Check,
                label = label,
                tint = colors.primary,
                container = colors.primaryContainer,
                content = colors.onPrimaryContainer,
            )
        }
        PinFreshness.QUEUED -> FreshnessVisual(
            icon = Icons.Default.Schedule,
            label = stringResource(R.string.pin_freshness_queued),
            tint = colors.tertiary,
            container = colors.tertiaryContainer,
            content = colors.onTertiaryContainer,
        )
        PinFreshness.SYNCING -> FreshnessVisual(
            icon = Icons.Default.Sync,
            label = stringResource(R.string.pin_freshness_syncing),
            tint = colors.tertiary,
            container = colors.tertiaryContainer,
            content = colors.onTertiaryContainer,
        )
        PinFreshness.STALE_ERROR -> FreshnessVisual(
            icon = Icons.Default.ErrorOutline,
            label = stringResource(R.string.pin_freshness_stale_error),
            tint = colors.error,
            container = colors.errorContainer,
            content = colors.onErrorContainer,
        )
        PinFreshness.OFFLINE_UNKNOWN -> FreshnessVisual(
            icon = Icons.Default.CloudOff,
            label = stringResource(R.string.pin_freshness_offline_unknown),
            tint = colors.onSurfaceVariant,
            container = colors.surfaceVariant,
            content = colors.onSurfaceVariant,
        )
    }
}

@Composable
fun PinBadgeIcon(
    badge: PinBadgeState,
    serverUnreachable: Boolean,
    modifier: Modifier = Modifier,
) {
    val freshness = when {
        badge.availability == Availability.ISSUE -> PinFreshness.STALE_ERROR
        badge.freshness == PinFreshness.IN_SYNC && serverUnreachable -> PinFreshness.OFFLINE_UNKNOWN
        badge.freshness != null -> badge.freshness
        badge.availability == Availability.SYNCING -> PinFreshness.SYNCING
        else -> null
    }
    val colors = MaterialTheme.colorScheme
    val visual = when {
        freshness != null -> freshnessVisual(freshness, badge.lastSuccessAt)
        badge.availability == Availability.OFFLINE -> FreshnessVisual(
            icon = Icons.Default.Check,
            label = stringResource(R.string.availability_offline),
            tint = colors.primary,
            container = colors.primaryContainer,
            content = colors.onPrimaryContainer,
        )
        badge.availability == Availability.PARTIAL -> FreshnessVisual(
            icon = Icons.Default.Archive,
            label = stringResource(R.string.availability_partial),
            tint = colors.primary,
            container = colors.primaryContainer,
            content = colors.onPrimaryContainer,
        )
        badge.availability == Availability.SYNCING -> freshnessVisual(PinFreshness.SYNCING, badge.lastSuccessAt)
        badge.availability == Availability.ISSUE -> freshnessVisual(PinFreshness.STALE_ERROR, badge.lastSuccessAt)
        else -> FreshnessVisual(
            icon = Icons.Default.Cloud,
            label = stringResource(R.string.availability_online),
            tint = colors.onSurfaceVariant,
            container = colors.surfaceVariant,
            content = colors.onSurfaceVariant,
        )
    }
    val icon = if (freshness == PinFreshness.IN_SYNC && badge.availability == Availability.PARTIAL) {
        Icons.Default.Archive
    } else {
        visual.icon
    }
    Icon(
        imageVector = icon,
        contentDescription = visual.label,
        tint = visual.tint,
        modifier = modifier
            .size(22.dp)
            .semantics { stateDescription = visual.label }
            .testTag("availability-${badge.availability}"),
    )
}

@Composable
fun PinFreshnessChip(
    freshness: PinFreshness,
    lastSuccessAt: Long?,
    networkAvailable: Boolean,
    modifier: Modifier = Modifier,
) {
    val effective = freshnessWithNetwork(freshness, networkAvailable)
    val visual = freshnessVisual(effective, lastSuccessAt)
    Surface(
        color = visual.container,
        contentColor = visual.content,
        shape = RoundedCornerShape(percent = 50),
        modifier = modifier,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Icon(visual.icon, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
                text = when (effective) {
                    PinFreshness.IN_SYNC -> stringResource(R.string.pin_freshness_in_sync)
                    PinFreshness.QUEUED -> stringResource(R.string.pin_freshness_queued)
                    PinFreshness.SYNCING -> stringResource(R.string.pin_freshness_syncing)
                    PinFreshness.STALE_ERROR -> stringResource(R.string.pin_freshness_stale_error_short)
                    PinFreshness.OFFLINE_UNKNOWN -> stringResource(R.string.pin_freshness_unknown_short)
                },
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
    }
}
