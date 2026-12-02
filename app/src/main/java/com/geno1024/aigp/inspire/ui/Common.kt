package com.geno1024.aigp.inspire.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.geno1024.aigp.inspire.R
import com.geno1024.aigp.inspire.core.ModelInfo
import java.util.Locale

/** Relative time for session lists, e.g. "3 min ago". */
@Composable
fun relativeTime(millis: Long): String {
    if (millis <= 0L) return ""
    val diff = (System.currentTimeMillis() - millis).coerceAtLeast(0L)
    return when {
        diff < 60_000L -> stringResource(R.string.time_just_now)
        diff < 3_600_000L -> stringResource(R.string.time_minutes_ago, (diff / 60_000L).toInt())
        diff < 86_400_000L -> stringResource(R.string.time_hours_ago, (diff / 3_600_000L).toInt())
        else -> stringResource(R.string.time_days_ago, (diff / 86_400_000L).toInt())
    }
}

/** Compact token counts: 950, 12.4k, 1.2M. */
fun formatTokens(value: Long): String = when {
    value < 1_000L -> value.toString()
    value < 1_000_000L -> {
        val thousands = value / 1000.0
        if (thousands < 10.0) String.format(Locale.ROOT, "%.1fk", thousands)
        else String.format(Locale.ROOT, "%.0fk", thousands)
    }

    else -> String.format(Locale.ROOT, "%.1fM", value / 1_000_000.0)
}

fun ModelInfo.label(): String {
    val display = name?.takeIf { it.isNotBlank() } ?: id
    return if (providerId.isNotBlank()) "$display · $providerId" else display
}

/** Shared loading row used by the workspace list and the project drawer. */
@Composable
internal fun LoadingRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(
            modifier = Modifier
                .padding(end = 12.dp)
                .size(18.dp),
            strokeWidth = 2.dp,
        )
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
