package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.core.archive.PackageHeader
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.Severity
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.DetailData
import io.github.kazewwk.xapkinstaller.ui.Screen
import io.github.kazewwk.xapkinstaller.ui.components.ActionBar
import io.github.kazewwk.xapkinstaller.ui.components.AppIcon
import io.github.kazewwk.xapkinstaller.ui.components.PageColumn
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tag
import io.github.kazewwk.xapkinstaller.ui.components.TransferBar
import io.github.kazewwk.xapkinstaller.ui.components.androidVersion
import io.github.kazewwk.xapkinstaller.ui.components.androidVersionWithApi
import io.github.kazewwk.xapkinstaller.ui.components.copyText
import io.github.kazewwk.xapkinstaller.ui.components.sizeLabel
import io.github.kazewwk.xapkinstaller.ui.home.PermissionCard
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import io.github.kazewwk.xapkinstaller.ui.theme.LocalWarningColors

@Composable
fun ReadingScreen(data: Screen.Reading, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        Text(
            data.filename.ifBlank { stringResource(R.string.no_value) },
            style = MaterialTheme.typography.bodyMedium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        TransferBar(data.progress)
        Text(stringResource(R.string.reading_package), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun PackageDetailScreen(data: DetailData, canInstall: Boolean, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        PackageHeading(data.header)
        PreflightBanner(data, onAction)
        if (!canInstall) PermissionCard { onAction(Action.InstallPermission) }
        PackageInformation(data)
        SplitSection(data, onAction)
    }
}

@Composable
fun PackageActions(data: DetailData, canInstall: Boolean, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    val checks = data.preflight.checks
    val primary = data.preflight.primary
    val button = when {
        !canInstall -> R.string.allow_install
        primary == Check.SIGNATURE -> R.string.uninstall_old
        Check.DOWNGRADE in checks -> R.string.downgrade
        Check.UPDATE in checks -> R.string.update
        Check.REINSTALL in checks -> R.string.reinstall
        else -> R.string.install
    }
    val action = when {
        !canInstall -> Action.InstallPermission
        primary == Check.SIGNATURE -> Action.Uninstall
        else -> Action.Install
    }
    ActionBar(modifier = modifier, content = {
        Text(
            stringResource(R.string.total_write, sizeLabel(data.selectedBytes + data.obbBytes)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { onAction(action) },
            modifier = PrimaryAction.testTag("primary_action").semantics { testTagsAsResourceId = true },
            enabled = primary != Check.MIN_SDK && primary != Check.ABI,
            colors = ButtonDefaults.buttonColors(
                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        ) {
            Text(stringResource(button), textAlign = TextAlign.Center)
        }
    })
}

@Composable
fun PackageHeading(header: PackageHeader) {
    val colors = MaterialTheme.colorScheme
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(header.icon, header.name, 64.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    header.name, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val copyPackageName = {
                    copyText(context, header.packageName, R.string.copy_package_name, R.string.package_name_copied)
                }
                Text(
                    header.packageName,
                    modifier = Modifier.combinedClickable(
                        onClickLabel = stringResource(R.string.copy_package_name),
                        onLongClickLabel = stringResource(R.string.copy_package_name),
                        onLongClick = copyPackageName,
                        onClick = copyPackageName,
                    ).heightIn(min = 48.dp).padding(vertical = 12.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontFamily = FontFamily.Monospace,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Tag(
                        stringResource(R.string.version_badge, header.version.label, header.version.code),
                        colors.primaryContainer, colors.onPrimaryContainer,
                    )
                    Tag(header.format.name)
                    if (header.hasObb) Tag(
                        stringResource(R.string.with_obb), colors.secondaryContainer, colors.onSecondaryContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun PreflightBanner(data: DetailData, onAction: (Action) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val warning = LocalWarningColors.current
    val primary = data.preflight.primary
    val (background, foreground, icon) = when (primary.severity) {
        Severity.BLOCK -> Triple(colors.errorContainer, colors.onErrorContainer, R.drawable.ic_error)
        Severity.WARNING -> Triple(warning.container, warning.onContainer, R.drawable.ic_warning)
        Severity.INFO -> if (primary == Check.UPDATE) {
            Triple(colors.tertiaryContainer, colors.onTertiaryContainer, R.drawable.ic_info)
        } else Triple(colors.surfaceContainerHigh, colors.onSurface, R.drawable.ic_info)
    }
    val button = when (primary) {
        Check.SIGNATURE -> R.string.uninstall_old to Action.Uninstall
        Check.DOWNGRADE -> R.string.downgrade to Action.Install
        else -> null
    }
    Surface(
        Modifier.fillMaxWidth(), color = background, contentColor = foreground, shape = CardShape,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Symbol(icon, Modifier.size(24.dp))
                Text(checkText(primary, data), style = MaterialTheme.typography.bodyMedium)
            }
            if (button != null) FilledTonalButton(
                onClick = { onAction(button.second) },
                modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
            ) {
                Text(stringResource(button.first))
            }
        }
    }
}

@Composable
private fun PackageInformation(data: DetailData) {
    val colors = MaterialTheme.colorScheme
    val selectedArch = data.splits.filter { it.type == SplitType.ABI && it.entry.path in data.selected }
        .mapNotNull(SplitApk::qualifier).distinct().joinToString()
    val none = stringResource(R.string.no_value)
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainerLow, shape = CardShape) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.package_information), style = MaterialTheme.typography.titleSmall)
            InfoRow(R.string.file_size, sizeLabel(data.fileBytes))
            InfoRow(R.string.selected_size, sizeLabel(data.selectedBytes))
            InfoRow(R.string.split_apks, pluralStringResource(
                R.plurals.split_count, data.splits.size, data.splits.size, data.selected.size,
            ))
            InfoRow(R.string.min_system, androidVersionWithApi(data.minSdk))
            InfoRow(R.string.target_system, androidVersionWithApi(data.targetSdk))
            InfoRow(R.string.device_architecture, data.device.abis.joinToString().ifBlank { none })
            InfoRow(R.string.selected_architecture, selectedArch.ifBlank { none })
            InfoRow(R.string.obb_size, if (data.header.hasObb) sizeLabel(data.obbBytes) else none)
            for (check in data.preflight.checks.drop(1)) {
                HorizontalDivider(color = colors.outlineVariant)
                val tint = when (check.severity) {
                    Severity.BLOCK -> colors.error
                    Severity.WARNING -> LocalWarningColors.current.warning
                    Severity.INFO -> colors.onSurfaceVariant
                }
                Text(checkText(check, data), color = tint, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun InfoRow(label: Int, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            stringResource(label), Modifier.weight(1f),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium,
        )
        Text(value, Modifier.weight(1f), textAlign = TextAlign.End, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun checkText(check: Check, data: DetailData): String {
    val previous = data.preflight.installed?.label.orEmpty()
    val version = data.header.version.label
    return when (check) {
        Check.MIN_SDK -> stringResource(R.string.needs_sdk, androidVersion(data.minSdk), androidVersion(data.device.sdk))
        Check.ABI -> stringResource(R.string.abi_mismatch, data.device.abis.joinToString())
        Check.SIGNATURE -> stringResource(R.string.signature_mismatch)
        Check.DOWNGRADE -> stringResource(R.string.downgrade_warning, previous, version)
        Check.SPACE -> stringResource(
            R.string.space_warning, sizeLabel(data.preflight.requiredBytes), sizeLabel(data.preflight.freeBytes),
        )
        Check.UPDATE -> stringResource(R.string.update_info, previous, version)
        Check.REINSTALL -> stringResource(R.string.same_version)
        Check.NEW_INSTALL -> stringResource(R.string.new_install)
        Check.INSTALL_STATE_UNKNOWN -> stringResource(R.string.unknown_install_state)
    }
}

@Composable
private fun SplitSection(data: DetailData, onAction: (Action) -> Unit) {
    var expanded by rememberSaveable(data.header.packageName) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainerLow, shape = CardShape) {
        Column {
            ExpandableHeading(
                title = stringResource(R.string.split_apks),
                summary = stringResource(R.string.selected_count, data.selected.size, data.splits.size),
                expanded = expanded,
                toggle = { expanded = !expanded },
            )
            if (expanded) {
                HorizontalDivider(color = colors.outlineVariant)
                data.splits.sortedBy { it.type != SplitType.BASE }.forEach { split ->
                    SplitRow(split, split.entry.path in data.selected) { onAction(Action.ToggleSplit(split.entry.path)) }
                }
                TextButton(
                    onClick = { onAction(Action.RestoreSplits) },
                    modifier = Modifier.align(Alignment.End).padding(8.dp).heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.restore_splits), textAlign = TextAlign.End)
                }
            }
        }
    }
}

@Composable
fun ExpandableHeading(title: String, expanded: Boolean, toggle: () -> Unit, summary: String? = null) {
    val colors = MaterialTheme.colorScheme
    val state = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp)
            .toggleable(expanded, role = Role.Button, onValueChange = { toggle() })
            .semantics { stateDescription = state }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
        if (summary != null) Text(summary, color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        Symbol(
            if (expanded) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
            Modifier.size(24.dp), tint = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun SplitRow(split: SplitApk, checked: Boolean, onToggle: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val enabled = split.type != SplitType.BASE
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled = enabled, role = Role.Checkbox, onValueChange = { onToggle() })
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null, enabled = enabled)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(split.id, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
            Tag(stringResource(when (split.type) {
                SplitType.BASE -> R.string.type_base
                SplitType.FEATURE -> R.string.type_feature
                SplitType.ABI -> R.string.type_abi
                SplitType.DENSITY -> R.string.type_density
                SplitType.LANGUAGE -> R.string.type_language
                SplitType.UNKNOWN -> R.string.type_other
            }), color = colors.surfaceContainerHighest)
        }
        Text(sizeLabel(split.entry.size), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
    }
}
