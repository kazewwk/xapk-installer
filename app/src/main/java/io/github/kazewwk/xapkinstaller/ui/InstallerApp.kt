package io.github.kazewwk.xapkinstaller.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.BuildConfig
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.components.PageColumn
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.home.HomeScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.InstallActions
import io.github.kazewwk.xapkinstaller.ui.pkg.InstallScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.PackageActions
import io.github.kazewwk.xapkinstaller.ui.pkg.PackageDetailScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.ReadingScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.ResultScreen
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerTheme

@Composable
fun InstallerApp(state: UiState, onAction: (Action) -> Unit) {
    InstallerTheme(state.dynamicColors) {
        InstallerScreen(state, onAction)
    }
}

@Composable
fun InstallerScreen(state: UiState, onAction: (Action) -> Unit) {
    val screen = state.screen
    var confirmCancel by rememberSaveable(screen is Screen.Installing) { mutableStateOf(false) }
    val back = {
        if (screen is Screen.Installing) confirmCancel = true
        else onAction(Action.Finish)
    }
    BackHandler(enabled = screen !is Screen.Home, onBack = back)
    Scaffold(
        topBar = { AppBar(screen, onAction, back) },
        bottomBar = {
            val safeBottom = Modifier.windowInsetsPadding(WindowInsets.navigationBars.only(
                WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal,
            ))
            when {
                screen is Screen.PackageDetail -> PackageActions(screen.data, state.canInstall, onAction, safeBottom)
                screen is Screen.Installing && screen.data.step == InstallStep.WRITING ->
                    InstallActions(onCancel = { onAction(Action.Cancel) }, modifier = safeBottom)
            }
        },
    ) { insets ->
        val modifier = Modifier.padding(insets).consumeWindowInsets(insets)
        when (screen) {
            is Screen.Home -> HomeScreen(state.canInstall, screen.recent, onAction, modifier)
            is Screen.Reading -> ReadingScreen(screen, modifier)
            is Screen.PackageDetail -> PackageDetailScreen(screen.data, state.canInstall, onAction, modifier)
            is Screen.Installing -> InstallScreen(screen.data, onAction, modifier)
            is Screen.Result -> ResultScreen(screen.data, onAction, modifier)
            Screen.Settings -> SettingsScreen(state.dynamicColors, onAction, modifier)
            Screen.About -> AboutScreen(modifier)
        }
    }
    if (confirmCancel && screen is Screen.Installing) {
        val copying = screen.data.step == InstallStep.COPYING_OBB
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            title = { Text(stringResource(if (copying) R.string.stop_obb_title else R.string.cancel_install_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    onAction(Action.Cancel)
                }) {
                    Text(stringResource(if (copying) R.string.stop_copying else R.string.cancel))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) {
                    Text(stringResource(R.string.keep_installing))
                }
            },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppBar(screen: Screen, onAction: (Action) -> Unit, onBack: () -> Unit) {
    val title = when (screen) {
        is Screen.Home -> R.string.app_name
        is Screen.Reading, is Screen.PackageDetail -> R.string.detail_title
        is Screen.Installing -> R.string.installing_title
        is Screen.Result -> R.string.result_title
        Screen.About -> R.string.about
        Screen.Settings -> R.string.settings
    }
    TopAppBar(
        title = {
            Text(
                stringResource(title), style = MaterialTheme.typography.titleLarge,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        },
        navigationIcon = {
            if (screen !is Screen.Home) IconButton(onBack) {
                Symbol(R.drawable.ic_back, description = stringResource(R.string.back))
            }
        },
        actions = { if (screen is Screen.Home) HomeMenu(onAction) },
    )
}

@Composable
private fun HomeMenu(onAction: (Action) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = { open = true }) {
        Symbol(R.drawable.ic_more, description = stringResource(R.string.more_options))
    }
    DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
        for ((label, action) in listOf(
            R.string.clear_cache to Action.ClearCache,
            R.string.settings to Action.ShowSettings,
            R.string.about to Action.ShowAbout,
        )) {
            DropdownMenuItem(text = { Text(stringResource(label)) }, onClick = {
                open = false
                onAction(action)
            })
        }
    }
}

@Composable
private fun SettingsScreen(enabled: Boolean, onAction: (Action) -> Unit, modifier: Modifier) {
    PageColumn(modifier) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp)
                    .toggleable(enabled, enabled = Build.VERSION.SDK_INT >= 31, role = Role.Switch) {
                        onAction(Action.SetDynamicColors(it))
                    }.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.dynamic_colors), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.dynamic_colors_summary),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled, onCheckedChange = null, enabled = Build.VERSION.SDK_INT >= 31)
            }
        }
    }
}

@Composable
private fun AboutScreen(modifier: Modifier) {
    val resources = LocalResources.current
    val license = remember(resources) { resources.openRawResource(R.raw.mit_license).bufferedReader().use { it.readText() } }
    PageColumn(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.version_about, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.privacy_statement), style = MaterialTheme.typography.bodyMedium)
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.source_code), style = MaterialTheme.typography.titleSmall)
            SelectionContainer {
                Text(stringResource(R.string.source_repository), fontFamily = FontFamily.Monospace)
            }
        }
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = CardShape) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.mit_license), style = MaterialTheme.typography.titleSmall)
                SelectionContainer {
                    Text(license, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}
