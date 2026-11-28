package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.core.archive.PackageHeader
import io.github.kazewwk.xapkinstaller.core.device.Check
import io.github.kazewwk.xapkinstaller.core.device.Severity
import io.github.kazewwk.xapkinstaller.core.split.SplitApk
import io.github.kazewwk.xapkinstaller.core.split.SplitSelector
import io.github.kazewwk.xapkinstaller.core.split.SplitType
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.DetailData
import io.github.kazewwk.xapkinstaller.ui.Screen
import io.github.kazewwk.xapkinstaller.ui.components.AppIcon
import io.github.kazewwk.xapkinstaller.ui.components.BottomActionBar
import io.github.kazewwk.xapkinstaller.ui.components.ContentColumn
import io.github.kazewwk.xapkinstaller.ui.components.InfoRow
import io.github.kazewwk.xapkinstaller.ui.components.Pill
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.ProgressRing
import io.github.kazewwk.xapkinstaller.ui.components.SectionCard
import io.github.kazewwk.xapkinstaller.ui.components.StatTile
import io.github.kazewwk.xapkinstaller.ui.components.StatusBanner
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tone
import io.github.kazewwk.xapkinstaller.ui.components.androidVersion
import io.github.kazewwk.xapkinstaller.ui.components.androidVersionWithApi
import io.github.kazewwk.xapkinstaller.ui.components.copyText
import io.github.kazewwk.xapkinstaller.ui.components.sizeLabel
import io.github.kazewwk.xapkinstaller.ui.components.toneColors
import io.github.kazewwk.xapkinstaller.ui.home.PermissionBanner
import io.github.kazewwk.xapkinstaller.ui.theme.MonoText
import io.github.kazewwk.xapkinstaller.ui.theme.tabular
import java.util.Locale

/* ------------------------------------------------------------------ reading */

@Composable
fun ReadingScreen(data: Screen.Reading, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val fraction = data.progress.fraction
    ContentColumn(
        modifier.verticalScroll(rememberScrollState()).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 72.dp, bottom = 24.dp),
        spacing = 20.dp,
    ) {
        ProgressRing(fraction, size = 136.dp, stroke = 5.dp) {
            Box(
                Modifier.size(84.dp).clip(CircleShape).background(colors.primaryContainer),
                contentAlignment = Alignment.Center,
            ) { Symbol(R.drawable.ic_download, Modifier.size(36.dp), tint = colors.onPrimaryContainer) }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.reading_package), style = MaterialTheme.typography.titleMedium)
            Text(
                data.filename.ifBlank { stringResource(R.string.no_value) },
                style = MonoText.label,
                color = colors.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            if (fraction != null) {
                Text(
                    stringResource(R.string.percent, (fraction * 100).toInt()),
                    style = MaterialTheme.typography.bodyMedium.tabular,
                    color = colors.primary,
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ detail */

@Composable
fun PackageDetailScreen(data: DetailData, canInstall: Boolean, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize()) {
        ContentColumn(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 168.dp),
        ) {
            PackageHero(data.header)
            StatRow(data)
            PreflightBanner(data)
            if (!canInstall) PermissionBanner { onAction(Action.InstallPermission) }
            PackageInformation(data)
            SplitSection(data, onAction)
        }
        PackageActions(data, canInstall, onAction, Modifier.align(Alignment.BottomCenter))
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun PackageHero(header: PackageHeader, modifier: Modifier = Modifier, compact: Boolean = false) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    Column(
        modifier.fillMaxWidth().padding(top = if (compact) 4.dp else 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        AppIcon(header.icon, header.name, if (compact) 72.dp else 96.dp, elevated = true)
        Spacer(Modifier.height(if (compact) 14.dp else 18.dp))
        Text(
            header.name,
            style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (!compact) {
            val copy = { copyText(context, header.packageName, R.string.copy_package_name, R.string.package_name_copied) }
            Text(
                header.packageName,
                style = MonoText.label,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .clip(MaterialTheme.shapes.small)
                    .combinedClickable(
                        onClickLabel = stringResource(R.string.copy_package_name),
                        onLongClickLabel = stringResource(R.string.copy_package_name),
                        onLongClick = copy,
                        onClick = copy,
                    )
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Pill(stringResource(R.string.version_badge, header.version.label, header.version.code), tone = Tone.Accent)
                Pill(header.format.name, tone = Tone.Neutral)
                if (header.hasObb) Pill(stringResource(R.string.with_obb), tone = Tone.Accent)
            }
        } else {
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.version_badge, header.version.label, header.version.code),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun StatRow(data: DetailData) {
    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        val tile = Modifier.weight(1f).fillMaxHeight()
        StatTile(stringResource(R.string.stat_install_size), sizeLabel(data.selectedBytes + data.obbBytes), tile)
        StatTile(stringResource(R.string.stat_splits), stringResource(R.string.stat_splits_value, data.selected.size, data.splits.size), tile)
        StatTile(stringResource(R.string.min_system), androidVersion(data.minSdk), tile)
    }
}

private data class BannerStyle(val tone: Tone, val icon: Int)

private fun bannerStyle(check: Check): BannerStyle = when (check) {
    Check.MIN_SDK, Check.ABI, Check.SIGNATURE -> BannerStyle(Tone.Error, R.drawable.ic_error)
    Check.DOWNGRADE -> BannerStyle(Tone.Warning, R.drawable.ic_arrow_down)
    Check.SPACE -> BannerStyle(Tone.Warning, R.drawable.ic_warning)
    Check.UPDATE -> BannerStyle(Tone.Success, R.drawable.ic_arrow_up)
    Check.REINSTALL -> BannerStyle(Tone.Neutral, R.drawable.ic_refresh)
    Check.NEW_INSTALL -> BannerStyle(Tone.Accent, R.drawable.ic_download)
    Check.INSTALL_STATE_UNKNOWN -> BannerStyle(Tone.Neutral, R.drawable.ic_info)
}

@Composable
private fun PreflightBanner(data: DetailData) {
    val primary = data.preflight.primary
    val style = bannerStyle(primary)
    StatusBanner(tone = style.tone, icon = style.icon, text = checkText(primary, data, emphasize = true))
}

@Composable
private fun PackageInformation(data: DetailData) {
    val none = stringResource(R.string.no_value)
    val selectedArch = data.splits.filter { it.type == SplitType.ABI && it.entry.path in data.selected }
        .mapNotNull(SplitApk::qualifier).distinct().joinToString()
    SectionCard(title = stringResource(R.string.package_information)) {
        InfoRow(stringResource(R.string.file_size), sizeLabel(data.fileBytes))
        InfoRow(stringResource(R.string.selected_size), sizeLabel(data.selectedBytes))
        if (data.header.hasObb) InfoRow(stringResource(R.string.obb_size), sizeLabel(data.obbBytes))
        InfoRow(stringResource(R.string.min_system), androidVersionWithApi(data.minSdk))
        InfoRow(stringResource(R.string.target_system), androidVersionWithApi(data.targetSdk))
        InfoRow(stringResource(R.string.device_architecture), data.device.abis.joinToString().ifBlank { none })
        InfoRow(stringResource(R.string.selected_architecture), selectedArch.ifBlank { none })
        val others = data.preflight.checks.drop(1)
        if (others.isNotEmpty()) {
            HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
            others.forEach { check ->
                val style = bannerStyle(check)
                val tint = when (check.severity) {
                    Severity.BLOCK, Severity.WARNING -> toneColors(style.tone).solid
                    Severity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                }
                Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
                    Symbol(style.icon, Modifier.padding(top = 1.dp).size(18.dp), tint = tint)
                    Spacer(Modifier.width(10.dp))
                    Text(checkText(check, data, emphasize = false), style = MaterialTheme.typography.bodySmall, color = tint)
                }
            }
        }
    }
}

@Composable
private fun checkText(check: Check, data: DetailData, emphasize: Boolean): AnnotatedString {
    val previous = data.preflight.installed?.label.orEmpty()
    val version = data.header.version.label
    val plain = when (check) {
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
    if (!emphasize || check != Check.UPDATE || version.isEmpty()) return AnnotatedString(plain)
    val at = plain.lastIndexOf(version)
    if (at < 0) return AnnotatedString(plain)
    return buildAnnotatedString {
        append(plain.substring(0, at))
        withStyle(SpanStyle(fontWeight = FontWeight.SemiBold)) { append(version) }
        append(plain.substring(at + version.length))
    }
}

/* ------------------------------------------------------------------ splits */

private val typeOrder = listOf(SplitType.FEATURE, SplitType.ABI, SplitType.DENSITY, SplitType.LANGUAGE, SplitType.UNKNOWN)

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitSection(data: DetailData, onAction: (Action) -> Unit) {
    var expanded by rememberSaveable(data.header.packageName) { mutableStateOf(false) }
    val colors = MaterialTheme.colorScheme
    val recommended = remember(data.splits, data.device) { SplitSelector.recommended(data.splits, data.device) }
    val stateLabel = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = colors.surfaceContainerLow) {
        Column {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 60.dp)
                    .toggleable(expanded, role = Role.Button) { expanded = it }
                    .semantics { stateDescription = stateLabel }
                    .padding(start = 16.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.split_apks), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.split_section_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                Pill(stringResource(R.string.selected_count, data.selected.size, data.splits.size), tone = Tone.Neutral)
                Spacer(Modifier.width(4.dp))
                Symbol(R.drawable.ic_expand_more, Modifier.size(28.dp).padding(2.dp).rotate(rotation), tint = colors.onSurfaceVariant)
            }
            AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.6f))
                    data.splits.firstOrNull { it.type == SplitType.BASE }?.let { base ->
                        SplitGroup(stringResource(R.string.type_base)) {
                            Pill(
                                stringResource(R.string.split_chip, "base", sizeLabel(base.entry.size)),
                                tone = Tone.Neutral,
                                icon = R.drawable.ic_lock,
                                modifier = Modifier.height(32.dp),
                            )
                        }
                    }
                    val groups = data.splits.filter { it.type != SplitType.BASE }.groupBy(SplitApk::type)
                    typeOrder.forEach { type ->
                        val items = groups[type] ?: return@forEach
                        SplitGroup(typeLabel(type)) {
                            items.forEach { split ->
                                SplitChip(split, split.entry.path in data.selected) { onAction(Action.ToggleSplit(split.entry.path)) }
                            }
                        }
                    }
                    if (data.selected != recommended) {
                        TextButton(
                            onClick = { onAction(Action.RestoreSplits) },
                            modifier = Modifier.align(Alignment.End).heightIn(min = 48.dp),
                        ) {
                            Symbol(R.drawable.ic_refresh, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(stringResource(R.string.restore_splits))
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SplitGroup(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SplitChip(split: SplitApk, selected: Boolean, onToggle: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onToggle,
        label = {
            Text(
                stringResource(R.string.split_chip, splitName(split), sizeLabel(split.entry.size)),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
            )
        },
        leadingIcon = if (selected) ({ Symbol(R.drawable.ic_check, Modifier.size(FilterChipDefaults.IconSize)) }) else null,
        modifier = Modifier.heightIn(min = 40.dp),
        shape = MaterialTheme.shapes.small,
    )
}

@Composable
private fun splitName(split: SplitApk): String {
    val locale = LocalConfiguration.current.locales[0]
    val base = when (split.type) {
        SplitType.LANGUAGE -> {
            val config = split.id.substringAfterLast("config.")
            val tag = config.replace('_', '-').replace("-r", "-")
            Locale.forLanguageTag(tag).getDisplayName(locale).takeIf { it.isNotBlank() && it != tag } ?: config
        }
        SplitType.ABI, SplitType.DENSITY -> split.qualifier ?: split.id
        else -> split.id
    }
    return if (split.feature != null && split.type != SplitType.FEATURE) "${split.feature} · $base" else base
}

@Composable
private fun typeLabel(type: SplitType): String = stringResource(when (type) {
    SplitType.BASE -> R.string.type_base
    SplitType.FEATURE -> R.string.type_feature
    SplitType.ABI -> R.string.type_abi
    SplitType.DENSITY -> R.string.type_density
    SplitType.LANGUAGE -> R.string.type_language
    SplitType.UNKNOWN -> R.string.type_other
})

/* ------------------------------------------------------------------ actions */

@Composable
fun PackageActions(data: DetailData, canInstall: Boolean, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    val checks = data.preflight.checks
    val primary = data.preflight.primary
    val label = when {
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
    val blocked = primary == Check.MIN_SDK || primary == Check.ABI
    val destructive = canInstall && primary == Check.SIGNATURE
    BottomActionBar(modifier) {
        Text(
            stringResource(R.string.total_write, sizeLabel(data.selectedBytes + data.obbBytes)),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall.tabular,
        )
        Button(
            onClick = { onAction(action) },
            modifier = PrimaryAction.testTag("primary_action"),
            enabled = !blocked,
            shape = MaterialTheme.shapes.large,
            colors = if (destructive) {
                ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError,
                )
            } else ButtonDefaults.buttonColors(),
        ) {
            Text(stringResource(label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
    }
}
