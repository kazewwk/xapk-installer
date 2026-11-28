package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.InstallData
import io.github.kazewwk.xapkinstaller.ui.InstallStep
import io.github.kazewwk.xapkinstaller.ui.ObbAccess
import io.github.kazewwk.xapkinstaller.ui.components.ActionBar
import io.github.kazewwk.xapkinstaller.ui.components.PageColumn
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.TransferBar
import io.github.kazewwk.xapkinstaller.ui.components.sizeLabel
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import io.github.kazewwk.xapkinstaller.ui.theme.LocalWarningColors

@Composable
fun InstallScreen(data: InstallData, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    PageColumn(modifier) {
        PackageHeading(data.header)
        AnimatedContent(
            data.step,
            modifier = Modifier.fillMaxWidth(),
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
            label = "Install steps",
        ) { current ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                for (step in InstallStep.entries) {
                    if (step == InstallStep.COPYING_OBB && !data.header.hasObb) continue
                    InstallStepRow(step, current, data)
                }
            }
        }
        data.obbAccess?.let { ObbAccessCard(it, onAction) }
    }
}

@Composable
fun InstallActions(onCancel: () -> Unit, modifier: Modifier = Modifier) {
    ActionBar(modifier = modifier, content = {
        OutlinedButton(onClick = onCancel, modifier = PrimaryAction) {
            Text(stringResource(R.string.cancel))
        }
    })
}

@Composable
private fun InstallStepRow(step: InstallStep, current: InstallStep, data: InstallData) {
    val colors = MaterialTheme.colorScheme
    val done = step < current || current == InstallStep.COMPLETE
    val active = step == current && !done
    val title = when (step) {
        InstallStep.PREPARING -> R.string.step_prepare
        InstallStep.WRITING -> R.string.step_write
        InstallStep.CONFIRMING -> R.string.step_confirm
        InstallStep.COPYING_OBB -> R.string.step_copy_obb
        InstallStep.COMPLETE -> R.string.step_complete
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        when {
            done -> Symbol(R.drawable.ic_check, Modifier.size(20.dp), tint = colors.tertiary)
            active -> CircularProgressIndicator(Modifier.size(20.dp), color = colors.primary, strokeWidth = 2.dp)
            else -> Symbol(R.drawable.ic_circle, Modifier.size(20.dp), tint = colors.outlineVariant)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                color = when {
                    active -> colors.primary
                    done -> colors.onSurface
                    else -> colors.onSurfaceVariant
                },
            )
            if (active && step == data.step) when (step) {
                InstallStep.WRITING, InstallStep.COPYING_OBB -> {
                    TransferBar(data.progress)
                    Text(
                        stringResource(R.string.transfer_progress, sizeLabel(data.progress.copied), sizeLabel(data.progress.total)),
                        style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                    )
                }
                InstallStep.CONFIRMING -> Text(
                    stringResource(R.string.wait_confirm_hint),
                    style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                )
                else -> Unit
            }
        }
    }
}

@Composable
private fun ObbAccessCard(access: ObbAccess, onAction: (Action) -> Unit) {
    val warning = LocalWarningColors.current
    Surface(
        Modifier.fillMaxWidth(), shape = CardShape, color = warning.container, contentColor = warning.onContainer,
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(if (access == ObbAccess.ALL_FILES) R.string.obb_access_all else R.string.obb_access_legacy),
                style = MaterialTheme.typography.bodyMedium,
            )
            FlowRow(
                Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TextButton(
                    onClick = { onAction(Action.SkipObbAccess) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.skip))
                }
                FilledTonalButton(
                    onClick = { onAction(Action.GrantObbAccess) },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.go_to_settings))
                }
            }
        }
    }
}
