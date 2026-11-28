package io.github.kazewwk.xapkinstaller.ui.home

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.RecentItem
import io.github.kazewwk.xapkinstaller.ui.components.AppIcon
import io.github.kazewwk.xapkinstaller.ui.components.PageColumn
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tag
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import io.github.kazewwk.xapkinstaller.ui.theme.LocalWarningColors

@Composable
fun HomeScreen(
    canInstall: Boolean,
    recent: List<RecentItem>,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    PageColumn(modifier) {
        if (!canInstall) PermissionCard { onAction(Action.InstallPermission) }
        PickerCard { onAction(Action.Browse) }
        val hintColor = MaterialTheme.colorScheme.onSurfaceVariant
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(horizontal = 4.dp)) {
            Symbol(R.drawable.ic_info, Modifier.size(18.dp), tint = hintColor)
            Text(stringResource(R.string.open_with_hint), style = MaterialTheme.typography.bodySmall, color = hintColor)
        }
        if (recent.isNotEmpty()) RecentList(recent)
    }
}

@Composable
fun PermissionCard(onOpen: () -> Unit) {
    val warning = LocalWarningColors.current
    Surface(
        modifier = Modifier.fillMaxWidth(), shape = CardShape,
        color = warning.container, contentColor = warning.onContainer,
    ) {
        if (LocalDensity.current.fontScale > 1.3f) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PermissionMessage()
                FilledTonalButton(onOpen, Modifier.align(Alignment.End).heightIn(min = 48.dp)) {
                    Text(stringResource(R.string.go_to_settings))
                }
            }
        } else {
            Row(
                Modifier.padding(16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PermissionMessage(Modifier.weight(1f))
                FilledTonalButton(onOpen, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.go_to_settings)) }
            }
        }
    }
}

@Composable
private fun PermissionMessage(modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Symbol(R.drawable.ic_shield, Modifier.size(24.dp), tint = LocalWarningColors.current.onContainer)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.unknown_permission_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.unknown_permission_body), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun PickerCard(onBrowse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val strokeColor = colors.outlineVariant
    Card(
        onClick = onBrowse,
        modifier = Modifier.fillMaxWidth().drawWithCache {
            val stroke = 1.5.dp.toPx()
            val dash = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 4.dp.toPx()))
            onDrawWithContent {
                drawContent()
                drawRoundRect(
                    color = strokeColor,
                    topLeft = Offset(stroke / 2, stroke / 2),
                    size = Size(size.width - stroke, size.height - stroke),
                    cornerRadius = CornerRadius(28.dp.toPx() - stroke / 2),
                    style = Stroke(stroke, pathEffect = dash),
                )
            }
        },
        shape = RoundedCornerShape(28.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainerLow),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 220.dp).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Surface(Modifier.size(56.dp), shape = CircleShape, color = colors.primaryContainer) {
                Box(contentAlignment = Alignment.Center) {
                    Symbol(R.drawable.ic_download, Modifier.size(28.dp), tint = colors.onPrimaryContainer)
                }
            }
            Text(
                stringResource(R.string.select_package), Modifier.padding(top = 16.dp),
                style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
            )
            Text(
                stringResource(R.string.supported_formats), Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodyMedium, textAlign = TextAlign.Center, color = colors.onSurfaceVariant,
            )
            Button(onBrowse, Modifier.padding(top = 16.dp).heightIn(min = 48.dp)) {
                Text(stringResource(R.string.browse_files), textAlign = TextAlign.Center)
            }
        }
    }
}

@Composable
private fun RecentList(recent: List<RecentItem>) {
    val colors = MaterialTheme.colorScheme
    val large = LocalDensity.current.fontScale > 1.3f
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.recent_installs), Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.titleSmall)
        Surface(color = colors.surfaceContainerLow, shape = CardShape) {
            Column {
                recent.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 16.dp), color = colors.outlineVariant)
                    val entry = item.entry
                    val time = if (System.currentTimeMillis() - entry.timestamp < DateUtils.MINUTE_IN_MILLIS) {
                        stringResource(R.string.moments_ago)
                    } else DateUtils.getRelativeTimeSpanString(
                        entry.timestamp, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS,
                    ).toString()
                    ListItem(
                        supportingContent = {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(stringResource(R.string.recent_meta, entry.version, time))
                                if (large) RecentOutcome(entry.success)
                            }
                        },
                        leadingContent = { AppIcon(item.icon, entry.name, 40.dp) },
                        trailingContent = if (large) null else ({ RecentOutcome(entry.success) }),
                        colors = ListItemDefaults.colors(containerColor = colors.surfaceContainerLow),
                    ) {
                        Text(entry.name)
                    }
                }
            }
        }
    }
}

@Composable
private fun RecentOutcome(success: Boolean) {
    val colors = MaterialTheme.colorScheme
    if (success) Tag(stringResource(R.string.recent_success), colors.tertiaryContainer, colors.onTertiaryContainer)
    else Tag(stringResource(R.string.recent_failure), colors.errorContainer, colors.onErrorContainer)
}
