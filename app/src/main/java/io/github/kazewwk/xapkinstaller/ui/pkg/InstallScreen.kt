package io.github.kazewwk.xapkinstaller.ui.pkg

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.Action
import io.github.kazewwk.xapkinstaller.ui.InstallData
import io.github.kazewwk.xapkinstaller.ui.InstallStep
import io.github.kazewwk.xapkinstaller.ui.ObbAccess
import io.github.kazewwk.xapkinstaller.ui.components.AppIcon
import io.github.kazewwk.xapkinstaller.ui.components.BottomActionBar
import io.github.kazewwk.xapkinstaller.ui.components.ContentColumn
import io.github.kazewwk.xapkinstaller.ui.components.PrimaryAction
import io.github.kazewwk.xapkinstaller.ui.components.ProgressRing
import io.github.kazewwk.xapkinstaller.ui.components.SectionCard
import io.github.kazewwk.xapkinstaller.ui.components.StatusBanner
import io.github.kazewwk.xapkinstaller.ui.components.StepItem
import io.github.kazewwk.xapkinstaller.ui.components.StepList
import io.github.kazewwk.xapkinstaller.ui.components.StepState
import io.github.kazewwk.xapkinstaller.ui.components.Tone
import io.github.kazewwk.xapkinstaller.ui.components.sizeLabel
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerColors
import io.github.kazewwk.xapkinstaller.ui.theme.tabular

@Composable
fun InstallScreen(data: InstallData, onAction: (Action) -> Unit, modifier: Modifier = Modifier) {
    val cancellable = data.step == InstallStep.WRITING
    val resumable = data.step == InstallStep.CONFIRMING && data.awaitingUser
    val hasBar = cancellable || resumable
    Box(modifier.fillMaxSize()) {
        ContentColumn(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).let { if (hasBar) it else it.navigationBarsPadding() },
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = if (hasBar) 128.dp else 24.dp),
            spacing = 20.dp,
        ) {
            ProgressStage(data)
            if (resumable) {
                StatusBanner(tone = Tone.Warning, icon = R.drawable.ic_info, text = stringResource(R.string.continue_install_hint))
            } else if (data.step == InstallStep.CONFIRMING) {
                StatusBanner(tone = Tone.Accent, icon = R.drawable.ic_info, text = stringResource(R.string.wait_confirm_hint))
            }
            data.obbAccess?.let { ObbAccessBanner(it, onAction) }
            SectionCard(contentPadding = PaddingValues(20.dp)) {
                StepList(steps(data))
            }
        }
        if (cancellable) {
            BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
                OutlinedButton(onClick = { onAction(Action.Cancel) }, modifier = PrimaryAction, shape = MaterialTheme.shapes.large) {
                    Text(stringResource(R.string.cancel), style = MaterialTheme.typography.titleMedium)
                }
            }
        } else if (resumable) {
            BottomActionBar(Modifier.align(Alignment.BottomCenter)) {
                Button(
                    onClick = { onAction(Action.ContinueInstall) },
                    modifier = PrimaryAction.testTag("continue_install"),
                    shape = MaterialTheme.shapes.large,
                ) { Text(stringResource(R.string.continue_install), style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

/** The app icon inside a large ring, with the current step and numbers below. */
@Composable
private fun ProgressStage(data: InstallData) {
    val colors = MaterialTheme.colorScheme
    val fraction = when (data.step) {
        InstallStep.WRITING, InstallStep.COPYING_OBB -> data.progress.fraction
        InstallStep.COMPLETE -> 1f
        else -> null
    }
    val ringColor = if (data.step == InstallStep.COMPLETE) InstallerColors.extended.success else colors.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        ProgressRing(fraction, size = 176.dp, stroke = 6.dp, color = ringColor) {
            AppIcon(data.header.icon, data.header.name, 100.dp, elevated = true)
        }
        Text(
            data.header.name,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
            maxLines = 2,
            modifier = Modifier.padding(top = 20.dp),
        )
        AnimatedContent(
            targetState = data.step,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(220)) },
            label = "stage",
        ) { step ->
            Column(
                Modifier.fillMaxWidth().padding(top = 6.dp).semantics { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    stringResource(stepLabel(step)),
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.primary,
                    textAlign = TextAlign.Center,
                )
                if (step == InstallStep.WRITING || step == InstallStep.COPYING_OBB) {
                    val percent = data.progress.fraction?.let { (it * 100).toInt() }
                    val amounts = stringResource(
                        R.string.transfer_progress, sizeLabel(data.progress.copied), sizeLabel(data.progress.total),
                    )
                    Text(
                        if (percent != null) stringResource(R.string.transfer_with_percent, amounts, percent) else amounts,
                        style = MaterialTheme.typography.bodyMedium.tabular,
                        color = colors.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
private fun steps(data: InstallData): List<StepItem> = InstallStep.entries
    .filter { it != InstallStep.COPYING_OBB || data.header.hasObb }
    .map { step ->
        val state = when {
            data.step == InstallStep.COMPLETE || step < data.step -> StepState.Done
            step == data.step -> StepState.Active
            else -> StepState.Pending
        }
        StepItem(stringResource(stepLabel(step)), state)
    }

private fun stepLabel(step: InstallStep): Int = when (step) {
    InstallStep.PREPARING -> R.string.step_prepare
    InstallStep.WRITING -> R.string.step_write
    InstallStep.CONFIRMING -> R.string.step_confirm
    InstallStep.COPYING_OBB -> R.string.step_copy_obb
    InstallStep.COMPLETE -> R.string.step_complete
}

@Composable
private fun ObbAccessBanner(access: ObbAccess, onAction: (Action) -> Unit) {
    val warning = InstallerColors.extended
    StatusBanner(
        tone = Tone.Warning,
        icon = R.drawable.ic_warning,
        title = stringResource(R.string.obb_access_title),
        text = stringResource(if (access == ObbAccess.ALL_FILES) R.string.obb_access_all else R.string.obb_access_legacy),
        actions = {
            TextButton(onClick = { onAction(Action.SkipObbAccess) }, modifier = Modifier.heightIn(min = 40.dp)) {
                Text(stringResource(R.string.skip), color = warning.onWarningContainer)
            }
            Button(
                onClick = { onAction(Action.GrantObbAccess) },
                modifier = Modifier.heightIn(min = 40.dp).testTag("grant_obb"),
                colors = ButtonDefaults.buttonColors(containerColor = warning.warning, contentColor = warning.onWarning),
            ) { Text(stringResource(R.string.go_to_settings)) }
        },
    )
}
