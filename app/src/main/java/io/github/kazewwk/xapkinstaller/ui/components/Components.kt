package io.github.kazewwk.xapkinstaller.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.kazewwk.xapkinstaller.R
import io.github.kazewwk.xapkinstaller.ui.TransferProgress
import io.github.kazewwk.xapkinstaller.ui.theme.CardShape
import java.text.NumberFormat

@Composable
fun PageColumn(
    modifier: Modifier = Modifier,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start,
    padding: PaddingValues = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 600.dp).fillMaxWidth()
                .verticalScroll(rememberScrollState()).padding(padding),
            horizontalAlignment = horizontalAlignment,
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
fun ActionBar(content: @Composable ColumnScope.() -> Unit, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth(), color = MaterialTheme.colorScheme.surface) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.widthIn(max = 600.dp).fillMaxWidth().padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                content = content,
            )
        }
    }
}

val PrimaryAction = Modifier.fillMaxWidth().heightIn(min = 56.dp)

@Composable
fun Symbol(
    @DrawableRes icon: Int,
    modifier: Modifier = Modifier,
    tint: Color = androidx.compose.material3.LocalContentColor.current,
    description: String? = null,
) = Icon(painterResource(icon), description, modifier, tint)

@Composable
fun AppIcon(bitmap: Bitmap?, name: String, size: Dp) {
    val modifier = Modifier.size(size).clip(CardShape)
    if (bitmap != null) {
        Image(bitmap.asImageBitmap(), contentDescription = null, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(
            modifier.background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                name.take(1).uppercase(),
                style = if (size >= 64.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun Tag(
    text: String,
    color: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
    foreground: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Surface(color = color, contentColor = foreground, shape = RoundedCornerShape(8.dp)) {
        Text(text, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
fun TransferBar(progress: TransferProgress, modifier: Modifier = Modifier) {
    val fraction = progress.fraction
    if (fraction == null) LinearProgressIndicator(modifier.fillMaxWidth())
    else LinearProgressIndicator(progress = { fraction }, modifier = modifier.fillMaxWidth())
}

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

fun copyText(context: Context, text: String, @StringRes label: Int, @StringRes toast: Int) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard?.setPrimaryClip(ClipData.newPlainText(context.getString(label), text))
    Toast.makeText(context, toast, Toast.LENGTH_SHORT).show()
}
