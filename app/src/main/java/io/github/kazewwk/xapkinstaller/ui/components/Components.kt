package io.github.kazewwk.xapkinstaller.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.theme.InstallerColors
import io.github.kazewwk.xapkinstaller.ui.theme.MonoText
import java.text.NumberFormat

/* ------------------------------------------------------------------ layout */

/** Screen padding and the 600dp reading width, centred on wide screens. */
@Composable
fun ContentColumn(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
    spacing: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(contentPadding),
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = Arrangement.spacedBy(spacing),
            content = content,
        )
    }
}

val PrimaryAction = Modifier.fillMaxWidth().heightIn(min = 56.dp)

@Composable
fun Symbol(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    tint: Color = LocalContentColor.current,
    description: String? = null,
) = Icon(painterResource(icon), description, modifier, tint)

/** Dashed rounded outline drawn over the content (so a Surface background can't hide it). */
fun Modifier.dashedBorder(color: Color, width: Dp, radius: Dp, dash: Dp = 7.dp, gap: Dp = 5.dp): Modifier =
    drawWithContent {
        drawContent()
        val stroke = width.toPx()
        drawRoundRect(
            color = color,
            topLeft = Offset(stroke / 2, stroke / 2),
            size = Size(size.width - stroke, size.height - stroke),
            cornerRadius = CornerRadius(radius.toPx() - stroke / 2),
            style = Stroke(stroke, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash.toPx(), gap.toPx()))),
        )
    }

/* ------------------------------------------------------------------ icons */

/**
 * App icon on a squircle-ish tile. Without a bitmap it shows the first letter
 * on a soft gradient so a missing icon still looks deliberate.
 */
@Composable
fun AppIcon(bitmap: Bitmap?, name: String, size: Dp, modifier: Modifier = Modifier, elevated: Boolean = false) {
    val shape = RoundedCornerShape(size * 0.26f)
    val tile = modifier
        .size(size)
        .then(
            if (elevated) Modifier.shadow(
                elevation = size * 0.14f,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.18f),
                spotColor = Color.Black.copy(alpha = 0.28f),
            ) else Modifier,
        )
        .clip(shape)
    val image = remember(bitmap) { bitmap?.asImageBitmap() }
    if (image != null) {
        Image(image, contentDescription = null, modifier = tile, contentScale = ContentScale.Crop)
    } else {
        val colors = MaterialTheme.colorScheme
        Box(
            tile.background(Brush.linearGradient(listOf(colors.primaryContainer, colors.secondaryContainer))),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.trim().take(1).uppercase().ifEmpty { "?" },
                color = colors.onPrimaryContainer,
                style = when {
                    size >= 72.dp -> MaterialTheme.typography.headlineLarge
                    size >= 48.dp -> MaterialTheme.typography.titleLarge
                    else -> MaterialTheme.typography.titleMedium
                },
                maxLines = 1,
            )
        }
    }
}

/** The app's own mark: the launcher glyph on a brand gradient tile. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.28f))
            .background(Brush.linearGradient(listOf(Color(0xFF3B7BFF), Color(0xFF1A4FBF)))),
        contentAlignment = Alignment.Center,
    ) {
        Image(
            painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.size(size * 1.5f),
        )
    }
}

/* ------------------------------------------------------------------ tones */

enum class Tone { Neutral, Accent, Success, Warning, Error }

data class ToneColors(val container: Color, val content: Color, val solid: Color, val onSolid: Color)

@Composable
fun toneColors(tone: Tone): ToneColors {
    val s = MaterialTheme.colorScheme
    val x = InstallerColors.extended
    return when (tone) {
        Tone.Neutral -> ToneColors(s.surfaceContainerHighest, s.onSurfaceVariant, s.outline, s.surface)
        Tone.Accent -> ToneColors(s.secondaryContainer, s.onSecondaryContainer, s.primary, s.onPrimary)
        Tone.Success -> ToneColors(x.successContainer, x.onSuccessContainer, x.success, x.onSuccess)
        Tone.Warning -> ToneColors(x.warningContainer, x.onWarningContainer, x.warning, x.onWarning)
        Tone.Error -> ToneColors(s.errorContainer, s.onErrorContainer, s.error, s.onError)
    }
}

/** Fixed-height tag, so Latin and CJK labels line up. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier, tone: Tone = Tone.Neutral, @DrawableRes icon: Int? = null) {
    val colors = toneColors(tone)
    Row(
        modifier
            .height(28.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(colors.container)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (icon != null) Symbol(icon, Modifier.size(14.dp), tint = colors.content)
        Text(text, style = MaterialTheme.typography.labelMedium, color = colors.content, maxLines = 1)
    }
}

/* ------------------------------------------------------------------ banner */

/**
 * Status message with an icon. Actions sit on their own end-aligned row so
 * long Chinese copy is never squeezed beside a button.
 */
@Composable
fun StatusBanner(
    tone: Tone,
    @DrawableRes icon: Int,
    text: CharSequence,
    modifier: Modifier = Modifier,
    title: String? = null,
    actions: (@Composable RowScope.() -> Unit)? = null,
) {
    val colors = toneColors(tone)
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = colors.container, contentColor = colors.content) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = if (actions != null) 10.dp else 14.dp)) {
            Row(verticalAlignment = if (title != null) Alignment.Top else Alignment.CenterVertically) {
                Symbol(icon, Modifier.size(22.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    if (title != null) Text(title, style = MaterialTheme.typography.titleSmall)
                    when (text) {
                        is androidx.compose.ui.text.AnnotatedString -> Text(text, style = MaterialTheme.typography.bodyMedium)
                        else -> Text(text.toString(), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            if (actions != null) {
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ cards */

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    contentPadding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column {
            if (title != null) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
                )
            }
            Column(Modifier.padding(contentPadding), content = content)
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, modifier: Modifier = Modifier, mono: Boolean = false) {
    Row(modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 16.dp),
        )
        Text(
            value,
            style = if (mono) MonoText.label else MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** Small label under a prominent value; three of these sit in a row. */
@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .padding(horizontal = 8.dp, vertical = 14.dp)
            .semantics(mergeDescendants = true) {},
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/* ------------------------------------------------------------------ progress */

/** Ring around a centre slot. [progress] null means indeterminate. */
@Composable
fun ProgressRing(
    progress: Float?,
    modifier: Modifier = Modifier,
    size: Dp = 168.dp,
    stroke: Dp = 6.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    content: @Composable BoxScope.() -> Unit,
) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Box(modifier.size(size), contentAlignment = Alignment.Center) {
        if (progress == null) {
            CircularProgressIndicator(
                modifier = Modifier.size(size),
                color = color,
                strokeWidth = stroke,
                trackColor = track,
                strokeCap = StrokeCap.Round,
            )
        } else {
            val animated by animateFloatAsState(progress.coerceIn(0f, 1f), tween(300), label = "ring")
            CircularProgressIndicator(
                progress = { animated },
                modifier = Modifier.size(size),
                color = color,
                strokeWidth = stroke,
                trackColor = track,
                strokeCap = StrokeCap.Round,
                gapSize = 0.dp,
            )
        }
        content()
    }
}

/* ------------------------------------------------------------------ steps */

enum class StepState { Done, Active, Pending }

data class StepItem(val label: String, val state: StepState, val detail: String? = null)

@Composable
fun StepList(steps: List<StepItem>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val success = InstallerColors.extended
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        steps.forEach { step ->
            Row(verticalAlignment = Alignment.Top) {
                Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
                    when (step.state) {
                        StepState.Done -> Box(
                            Modifier.size(22.dp).clip(CircleShape).background(success.success),
                            contentAlignment = Alignment.Center,
                        ) { Symbol(R.drawable.ic_check, Modifier.size(15.dp), tint = success.onSuccess) }
                        StepState.Active -> CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.5.dp,
                            color = scheme.primary,
                        )
                        StepState.Pending -> Box(Modifier.size(16.dp).border(2.dp, scheme.outlineVariant, CircleShape))
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        step.label,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontWeight = if (step.state == StepState.Active) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = when (step.state) {
                            StepState.Done -> scheme.onSurface
                            StepState.Active -> scheme.primary
                            StepState.Pending -> scheme.onSurfaceVariant
                        },
                    )
                    if (step.detail != null && step.state == StepState.Active) {
                        Text(step.detail, style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ result */

/** App icon with a round status badge on its bottom-end corner. */
@Composable
fun BadgedIcon(
    bitmap: Bitmap?,
    name: String,
    @DrawableRes badge: Int,
    tone: Tone,
    modifier: Modifier = Modifier,
    size: Dp = 96.dp,
) {
    val colors = toneColors(tone)
    val scale by animateFloatAsState(1f, tween(360, easing = FastOutSlowInEasing), label = "badge")
    Box(modifier.size(size + 14.dp).clearAndSetSemantics {}) {
        AppIcon(bitmap, name, size, Modifier.align(Alignment.Center), elevated = true)
        Box(
            Modifier
                .align(Alignment.BottomEnd)
                .size(size * 0.38f * scale)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface)
                .padding(3.dp)
                .clip(CircleShape)
                .background(colors.solid),
            contentAlignment = Alignment.Center,
        ) { Symbol(badge, Modifier.size(size * 0.2f), tint = colors.onSolid) }
    }
}

/** Large round status glyph, for results that have no app icon to show. */
@Composable
fun StatusGlyph(@DrawableRes icon: Int, tone: Tone, modifier: Modifier = Modifier, size: Dp = 88.dp) {
    val colors = toneColors(tone)
    Box(modifier.size(size).clip(CircleShape).background(colors.container), contentAlignment = Alignment.Center) {
        Symbol(icon, Modifier.size(size * 0.46f), tint = colors.content)
    }
}

/* ------------------------------------------------------------------ bottom bar */

/**
 * Sticky bottom actions. A short fade lets the page visibly slide under it;
 * the navigation-bar inset is handled here.
 */
@Composable
fun BottomActionBar(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(28.dp).background(Brush.verticalGradient(listOf(surface.copy(alpha = 0f), surface))))
        Box(Modifier.fillMaxWidth().background(surface), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
                content = content,
            )
        }
    }
}

/* ------------------------------------------------------------------ formatting */

@Composable
fun sizeLabel(bytes: Long?): String {
    if (bytes == null || bytes < 0) return stringResource(R.string.no_value)
    val units = listOf("B", "KB", "MB", "GB", "TB")
    var amount = bytes.toDouble()
    var unit = 0
    while (amount >= 1024 && unit < units.lastIndex) {
        amount /= 1024
        unit++
    }
    val number = NumberFormat.getNumberInstance(LocalConfiguration.current.locales[0]).apply {
        maximumFractionDigits = if (unit > 0 && amount < 10) 1 else 0
    }.format(amount)
    return stringResource(R.string.byte_size, number, units[unit])
}

private val androidNames = listOf(
    "", "1.0", "1.1", "1.5", "1.6", "2.0", "2.0.1", "2.1", "2.2", "2.3", "2.3.3",
    "3.0", "3.1", "3.2", "4.0", "4.0.3", "4.1", "4.2", "4.3", "4.4", "4.4W", "5.0", "5.1",
    "6.0", "7.0", "7.1", "8.0", "8.1", "9", "10", "11", "12", "12L", "13", "14", "15", "16", "17",
)

@Composable
fun androidVersion(sdk: Int): String = androidNames.getOrNull(sdk)?.takeIf(String::isNotEmpty)?.let {
    stringResource(R.string.android_version, it)
} ?: stringResource(R.string.api_only, sdk)

@Composable
fun androidVersionWithApi(sdk: Int): String =
    if (sdk in 1..androidNames.lastIndex) stringResource(R.string.android_api, androidVersion(sdk), sdk)
    else androidVersion(sdk)

/** "刚刚 / 12 分钟前 / 3 小时前 / 2 天前", then a short date. */
@Composable
fun relativeTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((now - timestamp) / 60_000).coerceAtLeast(0)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> stringResource(R.string.moments_ago)
        minutes < 60 -> pluralStringResource(R.plurals.minutes_ago, minutes.toInt(), minutes.toInt())
        hours < 24 -> pluralStringResource(R.plurals.hours_ago, hours.toInt(), hours.toInt())
        days < 7 -> pluralStringResource(R.plurals.days_ago, days.toInt(), days.toInt())
        else -> android.text.format.DateUtils.formatDateTime(
            androidx.compose.ui.platform.LocalContext.current, timestamp,
            android.text.format.DateUtils.FORMAT_SHOW_DATE or android.text.format.DateUtils.FORMAT_ABBREV_MONTH,
        )
    }
}

fun copyText(context: Context, text: String, @StringRes label: Int, @StringRes toast: Int) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText(context.getString(label), text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}

/** Content description helper for icon-only buttons. */
fun Modifier.describe(text: String): Modifier = semantics { contentDescription = text }
