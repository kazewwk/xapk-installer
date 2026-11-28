package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.Diagnostics
import io.github.kazewwk.xapkinstaller.ui.ObbResult
import io.github.kazewwk.xapkinstaller.ui.ResultData
import io.github.kazewwk.xapkinstaller.ui.components.PageColumn
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.copyText
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import io.github.kazewwk.xapkinstaller.ui.theme.LocalWarningColors

@Composable
fun ResultScreen(data: ResultData, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    val success = data.status == InstallStatus.SUCCESS
    val colors = MaterialTheme.colorScheme
    val (icon, background, foreground) = when (data.status) {
        InstallStatus.SUCCESS -> Triple(R.drawable.ic_check, colors.tertiaryContainer, colors.onTertiaryContainer)
        InstallStatus.ABORTED -> Triple(R.drawable.ic_close, colors.surfaceContainerHigh, colors.onSurface)
        else -> Triple(R.drawable.ic_error, colors.errorContainer, colors.onErrorContainer)
    }
    PageColumn(
        modifier, horizontalAlignment = Alignment.CenterHorizontally,
        padding = PaddingValues(start = 16.dp, end = 16.dp, top = 32.dp, bottom = 24.dp),
    ) {
        Surface(Modifier.size(72.dp), color = background, contentColor = foreground, shape = CircleShape) {
            Box(contentAlignment = Alignment.Center) { Symbol(icon, Modifier.size(40.dp)) }
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                resultTitle(data),
                modifier = if (success) Modifier.testTag("result_title").semantics { testTagsAsResourceId = true } else Modifier,
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            resultMessage(data)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
            }
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            suggestedAction(data)?.let { action ->
                Button(onClick = { onAction(action.second) }, modifier = PrimaryAction) {
                    Text(stringResource(action.first), textAlign = TextAlign.Center)
                }
            }
            OutlinedButton(onClick = { onAction(Action.Finish) }, modifier = PrimaryAction) {
                Text(stringResource(R.string.done))
            }
        }
        data.obbResult?.let { ObbNotice(it, data.header?.packageName.orEmpty()) }
        if (!success) data.diagnostics?.let { ErrorDetails(it) }
    }
}

@Composable
private fun resultTitle(data: ResultData): String = stringResource(if (data.readError) R.string.read_error_title else {
    when (data.status) {
        InstallStatus.SUCCESS -> R.string.success_title
        InstallStatus.ABORTED -> R.string.aborted_title
        InstallStatus.BLOCKED -> R.string.blocked_title
        InstallStatus.CONFLICT -> R.string.conflict_title
        InstallStatus.INCOMPATIBLE -> R.string.incompatible_title
        InstallStatus.INVALID -> R.string.invalid_title
        InstallStatus.STORAGE -> R.string.storage_title
        InstallStatus.TIMEOUT -> R.string.timeout_title
        InstallStatus.FAILURE -> R.string.failure_title
    }
})

@Composable
private fun resultMessage(data: ResultData): String? {
    if (data.readError) return stringResource(when (data.readProblem) {
        ReadProblem.ENCRYPTED_APKM -> R.string.encrypted_apkm
        ReadProblem.MISSING_BASE -> R.string.missing_base
        ReadProblem.PERMISSION -> R.string.source_permission
        ReadProblem.CACHE_SPACE -> R.string.cache_space
        ReadProblem.INVALID_ARCHIVE, null -> R.string.read_error_message
    })
    return when (data.status) {
        InstallStatus.SUCCESS -> data.header?.let { stringResource(R.string.success_summary, it.name, it.version.label) }
        InstallStatus.ABORTED -> if (data.diagnostics?.statusCode != null) stringResource(R.string.aborted_message) else null
        InstallStatus.BLOCKED -> stringResource(R.string.blocked_message)
        InstallStatus.CONFLICT -> stringResource(R.string.conflict_message)
        InstallStatus.INCOMPATIBLE -> stringResource(R.string.incompatible_message)
        InstallStatus.INVALID -> stringResource(R.string.invalid_message)
        InstallStatus.STORAGE -> stringResource(R.string.storage_message)
        InstallStatus.TIMEOUT -> null
        InstallStatus.FAILURE -> data.diagnostics?.message?.takeIf(String::isNotBlank) ?: stringResource(R.string.failure_message)
    }
}

private fun suggestedAction(data: ResultData): Pair<Int, Action>? = when {
    data.readError -> R.string.browse_files to Action.Browse
    data.status == InstallStatus.SUCCESS && data.canOpen -> R.string.open_app to Action.OpenPackage
    data.status == InstallStatus.ABORTED || data.status == InstallStatus.TIMEOUT -> R.string.retry to Action.Retry
    data.status == InstallStatus.CONFLICT -> R.string.uninstall_old to Action.Uninstall
    data.status == InstallStatus.STORAGE -> R.string.storage_settings to Action.StorageSettings
    else -> null
}

@Composable
private fun ErrorDetails(details: Diagnostics) {
    val context = LocalContext.current
    val none = stringResource(R.string.no_value)
    val content = listOf(
        stringResource(R.string.diagnostic_code, details.statusCode?.toString() ?: none),
        stringResource(R.string.diagnostic_message, details.message?.takeIf(String::isNotBlank) ?: none),
        stringResource(R.string.diagnostic_splits, details.splitIds.joinToString().ifEmpty { none }),
        stringResource(R.string.diagnostic_device, details.device.sdk, details.device.abis.joinToString().ifEmpty { none }),
    ).joinToString("\n")
    var expanded by rememberSaveable(details.statusCode, details.message) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = { copyText(context, content, R.string.error_details, R.string.copied_error) },
            modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp),
        ) {
            Text(stringResource(R.string.copy_error))
        }
        Surface(Modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape) {
            Column {
                ExpandableHeading(stringResource(R.string.error_details), expanded, { expanded = !expanded })
                if (expanded) Surface(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest, shape = RoundedCornerShape(12.dp),
                ) {
                    SelectionContainer(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(12.dp)) {
                        Text(content, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun ObbNotice(result: ObbResult, packageName: String) {
    val warning = LocalWarningColors.current
    Surface(Modifier.fillMaxWidth(), color = warning.container, contentColor = warning.onContainer, shape = CardShape) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (result) {
                is ObbResult.Downloads -> {
                    Text(stringResource(R.string.obb_downloads_title), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.obb_downloads_message, "Android/obb/$packageName/"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    SelectionContainer {
                        Text(
                            stringResource(R.string.obb_saved_to, result.path),
                            fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                is ObbResult.Uncopied -> {
                    Text(stringResource(R.string.obb_uncopied_title), style = MaterialTheme.typography.titleSmall)
                    Text(stringResource(R.string.obb_uncopied_message, result.target), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}
