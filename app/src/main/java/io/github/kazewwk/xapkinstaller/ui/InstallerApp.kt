package io.github.kazewwk.xapkinstaller.ui

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.BuildConfig
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.core.install.InstallStatus
import io.github.kazewwk.xapkinstaller.ui.components.AmbientGlow
import io.github.kazewwk.xapkinstaller.ui.components.BrandMark
import io.github.kazewwk.xapkinstaller.ui.components.ContentColumn
import io.github.kazewwk.xapkinstaller.ui.components.Pill
import io.github.kazewwk.xapkinstaller.ui.components.SectionCard
import io.github.kazewwk.xapkinstaller.ui.components.Symbol
import io.github.kazewwk.xapkinstaller.ui.components.Tone
import io.github.kazewwk.xapkinstaller.ui.components.rememberAccent
import io.github.kazewwk.xapkinstaller.ui.home.HomeScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.InstallScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.PackageDetailScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.ReadingScreen
import io.github.kazewwk.xapkinstaller.ui.pkg.ResultScreen
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerColors
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerTheme
import io.github.kazewwk.xapkinstaller.ui.theme.MonoText

@Composable
fun InstallerApp(state: UiState, onAction: (Action) -> Unit) {
    InstallerTheme(state.dynamicColors) {
        InstallerScreen(state, onAction)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun InstallerScreen(state: UiState, onAction: (Action) -> Unit) {
    val screen = state.screen
    var confirmCancel by rememberSaveable(screen is Screen.Installing) { mutableStateOf(false) }
    // After commit the system owns the flow: back leaves the app and the install carries on.
    val confirming = screen is Screen.Installing && screen.data.step == InstallStep.CONFIRMING
    val back = {
        if (screen is Screen.Installing) confirmCancel = true else onAction(Action.Finish)
    }
    BackHandler(enabled = screen !is Screen.Home && !confirming, onBack = back)

    val scrollBehavior = TopAppBarDefaults.pinnedScrollBehavior()
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxSize()
            .background(colors.surface)
            .semantics { testTagsAsResourceId = true },
    ) {
        AmbientGlow(primary = glowColor(screen), secondary = if (screen is Screen.Home) colors.tertiary else null)
        Scaffold(
            modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
            containerColor = Color.Transparent,
            contentColor = colors.onSurface,
            contentWindowInsets = WindowInsets.systemBars.only(WindowInsetsSides.Horizontal),
            topBar = { AppBar(screen, onAction, back, scrollBehavior) },
        ) { insets ->
            val modifier = Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets)
            AnimatedContent(
                targetState = screen,
                contentKey = { it::class },
                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(160)) },
                label = "screen",
            ) { current ->
                when (current) {
                    is Screen.Home -> HomeScreen(state.canInstall, current.recent, onAction, modifier)
                    is Screen.Reading -> ReadingScreen(current, modifier)
                    is Screen.PackageDetail -> PackageDetailScreen(current.data, state.canInstall, onAction, modifier)
                    is Screen.Installing -> InstallScreen(current.data, onAction, modifier)
                    is Screen.Result -> ResultScreen(current.data, onAction, modifier)
                    Screen.Settings -> SettingsScreen(state.dynamicColors, onAction, modifier)
                    Screen.About -> AboutScreen(modifier)
                }
            }
        }
    }

    if (confirmCancel && screen is Screen.Installing) {
        val copying = screen.data.step == InstallStep.COPYING_OBB
        AlertDialog(
            onDismissRequest = { confirmCancel = false },
            icon = { Symbol(R.drawable.ic_warning) },
            title = { Text(stringResource(if (copying) R.string.stop_obb_title else R.string.cancel_install_title)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmCancel = false
                    onAction(Action.Cancel)
                }) { Text(stringResource(if (copying) R.string.stop_copying else R.string.cancel)) }
            },
            dismissButton = {
                TextButton(onClick = { confirmCancel = false }) { Text(stringResource(R.string.keep_installing)) }
            },
        )
    }
}

/** The glow follows what the page is about: the app being installed, or the outcome. */
@Composable
private fun glowColor(screen: Screen): Color {
    val colors = MaterialTheme.colorScheme
    val extended = InstallerColors.extended
    return when (screen) {
        is Screen.PackageDetail -> rememberAccent(screen.data.header.icon, colors.primary)
        is Screen.Installing -> rememberAccent(screen.data.header.icon, colors.primary)
        is Screen.Result -> when {
            screen.data.readError -> colors.error
            screen.data.status == InstallStatus.SUCCESS -> extended.success
            screen.data.status == InstallStatus.ABORTED -> colors.outline
            else -> colors.error
        }
        else -> colors.primary
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppBar(
    screen: Screen,
    onAction: (Action) -> Unit,
    onBack: () -> Unit,
    scrollBehavior: androidx.compose.material3.TopAppBarScrollBehavior,
) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (screen is Screen.Home) {
                    BrandMark(32.dp)
                    Spacer(Modifier.width(12.dp))
                }
                Text(
                    stringResource(title),
                    style = if (screen is Screen.Home) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
        navigationIcon = {
            val systemOwned = screen is Screen.Installing &&
                screen.data.step in setOf(InstallStep.PREPARING, InstallStep.CONFIRMING, InstallStep.COMPLETE)
            if (screen !is Screen.Home && !systemOwned) IconButton(onClick = onBack) {
                Symbol(R.drawable.ic_back, description = stringResource(R.string.back))
            }
        },
        actions = { if (screen is Screen.Home) HomeMenu(onAction) },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        scrollBehavior = scrollBehavior,
    )
}

@Composable
private fun HomeMenu(onAction: (Action) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    Box {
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
}

@Composable
private fun SettingsScreen(enabled: Boolean, onAction: (Action) -> Unit, modifier: Modifier) {
    val supported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    ContentColumn(modifier.verticalScroll(rememberScrollState()).navigationBarsPadding()) {
        SectionCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .toggleable(enabled, enabled = supported, role = Role.Switch) { onAction(Action.SetDynamicColors(it)) }
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(stringResource(R.string.dynamic_colors), style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.dynamic_colors_summary),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = enabled && supported, onCheckedChange = null, enabled = supported)
            }
        }
    }
}

@Composable
private fun AboutScreen(modifier: Modifier) {
    val context = LocalContext.current
    val license = remember(context) {
        context.resources.openRawResource(R.raw.mit_license).bufferedReader().use { it.readText() }
    }
    var showLicense by rememberSaveable { mutableStateOf(false) }
    ContentColumn(
        modifier.verticalScroll(rememberScrollState()).navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 24.dp),
    ) {
        BrandMark(88.dp)
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.version_about, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Text(
            stringResource(R.string.about_tagline),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Pill(stringResource(R.string.privacy_statement), tone = Tone.Success, icon = R.drawable.ic_shield)
        SectionCard(contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(R.string.source_code), style = MaterialTheme.typography.titleSmall)
                SelectionContainer {
                    Text(stringResource(R.string.source_repository), style = MonoText.label, color = MaterialTheme.colorScheme.primary)
                }
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .toggleable(showLicense, role = Role.Button) { showLicense = it }
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.mit_license), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Symbol(
                    if (showLicense) R.drawable.ic_expand_less else R.drawable.ic_expand_more,
                    Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (showLicense) {
                SelectionContainer(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
                    Text(license, style = MonoText.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
