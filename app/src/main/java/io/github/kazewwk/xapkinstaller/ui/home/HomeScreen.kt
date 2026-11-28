package io.github.kazewwk.xapkinstaller.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.RecentItem
import io.github.kazewwk.xapkinstaller.ui.components.AppIcon
import io.github.kazewwk.xapkinstaller.ui.components.ContentColumn
import io.github.kazewwk.xapkinstaller.ui.components.Pill
import io.github.kazewwk.xapkinstaller.ui.components.StatusBanner
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tone
import io.github.kazewwk.xapkinstaller.ui.components.dashedBorder
import io.github.kazewwk.xapkinstaller.ui.components.relativeTime
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerColors

@Composable
fun HomeScreen(
    canInstall: Boolean,
    recent: List<RecentItem>,
    onAction: (Action) -> Unit,
    modifier: Modifier = Modifier,
) {
    ContentColumn(modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        if (!canInstall) PermissionBanner { onAction(Action.InstallPermission) }
        PickerCard { onAction(Action.Browse) }
        OpenWithHint()
        if (recent.isNotEmpty()) RecentList(recent)
    }
}

/** Warning banner for the "install unknown apps" permission; reused on the detail page. */
@Composable
fun PermissionBanner(onOpen: () -> Unit) {
    val warning = InstallerColors.extended
    StatusBanner(
        tone = Tone.Warning,
        icon = R.drawable.ic_shield,
        title = stringResource(R.string.unknown_permission_title),
        text = stringResource(R.string.unknown_permission_body),
        actions = {
            Button(
                onClick = onOpen,
                modifier = Modifier.heightIn(min = 40.dp),
                colors = ButtonDefaults.buttonColors(containerColor = warning.warning, contentColor = warning.onWarning),
            ) { Text(stringResource(R.string.go_to_settings)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickerCard(onBrowse: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.browse_files), onClick = onBrowse)
            .dashedBorder(colors.primary.copy(alpha = 0.35f), 1.5.dp, 28.dp),
        shape = shape,
        color = colors.surfaceContainerLow.copy(alpha = 0.72f),
        contentColor = colors.onSurface,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .drawBehind {
                    drawRect(
                        Brush.radialGradient(
                            listOf(colors.primary.copy(alpha = 0.10f), colors.primary.copy(alpha = 0f)),
                            center = Offset(size.width / 2, size.height * 0.30f),
                            radius = size.width * 0.55f,
                        ),
                    )
                }
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Box(Modifier.size(104.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.07f)))
                Box(Modifier.size(84.dp).clip(CircleShape).background(colors.primary.copy(alpha = 0.10f)))
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(colors.primary, colors.primary.copy(alpha = 0.82f)))),
                    contentAlignment = Alignment.Center,
                ) { Symbol(R.drawable.ic_tray_down, Modifier.size(30.dp), tint = colors.onPrimary) }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                stringResource(R.string.select_package),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.picker_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(16.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.semantics(mergeDescendants = true) {},
            ) {
                listOf("XAPK", "APKS", "APKM", "APK").forEach { Pill(it, tone = Tone.Accent) }
            }
            Spacer(Modifier.height(24.dp))
            Button(
                onClick = onBrowse,
                modifier = Modifier.heightIn(min = 52.dp).testTag("browse"),
                contentPadding = PaddingValues(start = 24.dp, end = 28.dp),
            ) {
                Symbol(R.drawable.ic_folder_open, Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.browse_files), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun OpenWithHint() {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.Top) {
        Symbol(R.drawable.ic_info, Modifier.padding(top = 1.dp).size(18.dp), tint = color)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(R.string.open_with_hint), style = MaterialTheme.typography.bodySmall, color = color)
    }
}

@Composable
private fun RecentList(recent: List<RecentItem>) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            stringResource(R.string.recent_installs),
            style = MaterialTheme.typography.titleSmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 8.dp),
        )
        Surface(color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(vertical = 4.dp)) {
                recent.forEachIndexed { index, item ->
                    if (index > 0) HorizontalDivider(Modifier.padding(start = 76.dp, end = 16.dp), color = colors.outlineVariant.copy(alpha = 0.6f))
                    RecentRow(item)
                }
            }
        }
    }
}

@Composable
private fun RecentRow(item: RecentItem) {
    val entry = item.entry
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(item.icon, entry.name, 44.dp)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.recent_meta, entry.version, relativeTime(entry.timestamp)),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 2,
            )
        }
        Spacer(Modifier.width(12.dp))
        if (entry.success) {
            Pill(stringResource(R.string.recent_success), tone = Tone.Success, icon = R.drawable.ic_check)
        } else {
            Pill(stringResource(R.string.recent_failure), tone = Tone.Error, icon = R.drawable.ic_close)
        }
    }
}
