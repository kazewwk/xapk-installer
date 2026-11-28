package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.core.archive.ReadProblem
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.Diagnostics
import io.github.kazewwk.xapkinstaller.ui.ObbResult
import io.github.kazewwk.xapkinstaller.ui.ResultData
import io.github.kazewwk.xapkinstaller.ui.components.BadgedIcon
import io.github.kazewwk.xapkinstaller.ui.components.ContentColumn
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.StatusBanner
import io.github.kazewwk.xapkinstaller.ui.components.StatusGlyph
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tone
import io.github.kazewwk.xapkinstaller.ui.components.copyText
import io.github.kazewwk.xapkinstaller.ui.theme.MonoText

@Composable
fun ResultScreen(data: ResultData, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    val (badge, tone) = when {
        data.readError -> R.drawable.ic_error to Tone.Error
        data.status == InstallStatus.SUCCESS -> R.drawable.ic_check to Tone.Success
        data.status == InstallStatus.ABORTED -> R.drawable.ic_close to Tone.Neutral
        else -> R.drawable.ic_error to Tone.Error
    }
    ContentColumn(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 40.dp, bottom = 24.dp),
        spacing = 0.dp,
    ) {
        val header = data.header
        if (header != null && !data.readError) {
            BadgedIcon(header.icon, header.name, badge, tone, size = 104.dp)
        } else {
            StatusGlyph(badge, tone)
        }
        Spacer(Modifier.size(24.dp))
        Text(
            resultTitle(data),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            // The end-to-end test treats result_title as the success marker.
            modifier = Modifier.testTag(if (data.status == InstallStatus.SUCCESS && !data.readError) "result_title" else "result_failure_title"),
        )
        resultMessage(data)?.let {
            Spacer(Modifier.size(8.dp))
            Text(
                it,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
        Spacer(Modifier.size(32.dp))
        var confirmUninstall by rememberSaveable { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            suggestedAction(data)?.let { (label, action) ->
                Button(
                    onClick = { if (action == Action.Uninstall) confirmUninstall = true else onAction(action) },
                    modifier = PrimaryAction.testTag("result_action"),
                    shape = MaterialTheme.shapes.large,
                ) { Text(stringResource(label), style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center) }
            }
            OutlinedButton(
                onClick = { onAction(Action.Finish) },
                modifier = PrimaryAction.testTag("result_done"),
                shape = MaterialTheme.shapes.large,
            ) { Text(stringResource(R.string.done), style = MaterialTheme.typography.titleMedium) }
        }
        if (confirmUninstall) {
            AlertDialog(
                onDismissRequest = { confirmUninstall = false },
                icon = { Symbol(R.drawable.ic_warning) },
                title = { Text(stringResource(R.string.uninstall_confirm_title)) },
                text = { Text(stringResource(R.string.uninstall_confirm_body, header?.name.orEmpty())) },
                confirmButton = {
                    TextButton(onClick = {
                        confirmUninstall = false
                        onAction(Action.Uninstall)
                    }) { Text(stringResource(R.string.uninstall_old), color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = {
                    TextButton(onClick = { confirmUninstall = false }) { Text(stringResource(R.string.cancel)) }
                },
            )
        }
        data.obbResult?.let {
            Spacer(Modifier.size(20.dp))
            ObbNotice(it, header?.packageName.orEmpty())
        }
        if (data.status != InstallStatus.SUCCESS || data.readError) {
            data.diagnostics?.let {
                Spacer(Modifier.size(20.dp))
                ErrorDetails(it)
            }
        }
    }
}

@Composable
private fun resultTitle(data: ResultData): String = stringResource(
    if (data.readError) R.string.read_error_title else when (data.status) {
        InstallStatus.SUCCESS -> R.string.success_title
        InstallStatus.ABORTED -> R.string.aborted_title
        InstallStatus.BLOCKED -> R.string.blocked_title
        InstallStatus.CONFLICT -> R.string.conflict_title
        InstallStatus.INCOMPATIBLE -> R.string.incompatible_title
        InstallStatus.INVALID -> R.string.invalid_title
        InstallStatus.STORAGE -> R.string.storage_title
        InstallStatus.TIMEOUT -> R.string.timeout_title
        else -> R.string.failure_title
    },
)

@Composable
private fun resultMessage(data: ResultData): String? {
    if (data.readError) return stringResource(when (data.readProblem) {
        ReadProblem.ENCRYPTED_APKM -> R.string.encrypted_apkm
        ReadProblem.MISSING_BASE -> R.string.missing_base
        ReadProblem.PERMISSION -> R.string.source_permission
        ReadProblem.CACHE_SPACE -> R.string.cache_space
        ReadProblem.BUNDLETOOL_SET -> R.string.bundletool_unsupported
        else -> R.string.read_error_message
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
        else -> data.diagnostics?.message?.takeIf(String::isNotBlank) ?: stringResource(R.string.failure_message)
    }
}

/** Uninstalling wipes the old app's data, so only offer it when the system says the signatures differ. */
private fun signatureConflict(data: ResultData): Boolean =
    data.status == InstallStatus.CONFLICT &&
        data.diagnostics?.message.orEmpty().let { "UPDATE_INCOMPATIBLE" in it || "SHARED_USER_INCOMPATIBLE" in it }

private fun suggestedAction(data: ResultData): Pair<Int, Action>? = when {
    data.readError -> R.string.browse_files to Action.Browse
    data.status == InstallStatus.SUCCESS && data.canOpen -> R.string.open_app to Action.OpenPackage
    data.status == InstallStatus.ABORTED || data.status == InstallStatus.TIMEOUT -> R.string.retry to Action.Retry
    signatureConflict(data) -> R.string.uninstall_old to Action.Uninstall
    data.status == InstallStatus.STORAGE -> R.string.storage_settings to Action.StorageSettings
    else -> null
}

@Composable
private fun ErrorDetails(details: Diagnostics) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    val none = stringResource(R.string.no_value)
    val content = listOf(
        stringResource(R.string.diagnostic_code, details.statusCode?.toString() ?: none),
        stringResource(R.string.diagnostic_message, details.message?.takeIf(String::isNotBlank) ?: none),
        stringResource(R.string.diagnostic_splits, details.splitIds.joinToString().ifEmpty { none }),
        stringResource(R.string.diagnostic_device, details.device.sdk, details.device.abis.joinToString().ifEmpty { none }),
    ).joinToString("\n")
    var expanded by rememberSaveable(details.statusCode, details.message) { mutableStateOf(false) }
    val stateLabel = stringResource(if (expanded) R.string.expanded else R.string.collapsed)
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "chevron")
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainerLow, shape = MaterialTheme.shapes.large) {
        Column {
            Row(Modifier.fillMaxWidth().padding(end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp)
                        .toggleable(expanded, role = Role.Button) { expanded = it }
                        .semantics { stateDescription = stateLabel }
                        .padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.error_details), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Symbol(R.drawable.ic_expand_more, Modifier.size(24.dp).rotate(rotation), tint = colors.onSurfaceVariant)
                }
                IconButton(onClick = { copyText(context, content, R.string.error_details, R.string.copied_error) }) {
                    Symbol(R.drawable.ic_copy, Modifier.size(20.dp), tint = colors.onSurfaceVariant, description = stringResource(R.string.copy_error))
                }
            }
            AnimatedVisibility(expanded, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Surface(
                    Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    color = colors.surfaceContainerHighest,
                    shape = MaterialTheme.shapes.small,
                ) {
                    SelectionContainer(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(14.dp)) {
                        Text(content, style = MonoText.body, color = colors.onSurface)
                    }
                }
            }
        }
    }
}

@Composable
private fun ObbNotice(result: ObbResult, packageName: String) {
    when (result) {
        is ObbResult.Downloads -> StatusBanner(
            tone = Tone.Warning,
            icon = R.drawable.ic_warning,
            title = stringResource(R.string.obb_downloads_title),
            text = stringResource(R.string.obb_downloads_message, "Android/obb/$packageName/") + "\n" +
                stringResource(R.string.obb_saved_to, result.path),
        )
        is ObbResult.Uncopied -> StatusBanner(
            tone = Tone.Warning,
            icon = R.drawable.ic_warning,
            title = stringResource(R.string.obb_uncopied_title),
            text = stringResource(R.string.obb_uncopied_message, result.target),
        )
    }
}
