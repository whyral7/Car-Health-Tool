package com.carhealth.obd.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.text.format.DateUtils
import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.TextButton
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.carhealth.obd.R

/** A scrolling page with a title. [onBack] adds a back arrow. */
@Composable
fun Page(title: String, onBack: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().statusBarsPadding(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 640.dp).fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (onBack != null) {
                IconButton(onBack, Modifier.offset(x = (-12).dp)) { Glyph(R.drawable.ic_back, "Back") }
            } else {
                Spacer(Modifier.height(16.dp))
            }
            Text(title, Modifier.semantics { heading() },
                style = if (title.length > 24) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.headlineLarge)
            content()
        }
    }
}

/** A page that opens on the dark stage, edge to edge, with [content] on the ordinary background below it. */
@Composable
fun StagePage(glow: Color, stage: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val light by animateColorAsState(glow, tween(900), label = "glow")
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        CompositionLocalProvider(LocalContentColor provides Stage.text) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Stage.top, Stage.floor)))
                    .drawBehind {
                        // The verdict's light pools on the floor under the car.
                        val at = Offset(size.width / 2, size.height * 0.62f)
                        drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.34f), light.copy(alpha = 0.10f), Color.Transparent), at, size.width * 0.78f))
                    }
                    .statusBarsPadding().padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) { Column(Modifier.widthIn(max = 600.dp), content = stage) }
        }
        Column(
            Modifier.widthIn(max = 640.dp).padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp), content = content,
        )
    }
}

@Composable
fun Glyph(@DrawableRes id: Int, description: String? = null, size: Dp = 24.dp, tint: Color = Color.Unspecified) {
    Icon(painterResource(id), description, Modifier.size(size), tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
}

@Composable
fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp), content = content,
        )
    }
}

/** Related rows on one surface, separated by hairlines. */
@Composable
fun <T> Rows(items: List<T>, row: @Composable (T) -> Unit) {
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column {
            items.forEachIndexed { index, item ->
                if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                row(item)
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) =
    Text(text, Modifier.padding(top = 12.dp).semantics { heading() }, style = MaterialTheme.typography.headlineSmall)

@Composable
fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 58.dp), enabled, shape = MaterialTheme.shapes.medium,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) { Text(text) }

/** The one main action on the stage, in the colour of the headlights. */
@Composable
fun LampButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 58.dp), enabled, shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.buttonColors(Stage.lamp, Stage.onLamp, Stage.line, Stage.muted)) { Text(text) }

@Composable
fun StageLink(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), enabled,
        colors = ButtonDefaults.textButtonColors(contentColor = Stage.text, disabledContentColor = Stage.muted)) { Text(text) }

@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) =
    FilledTonalButton(onClick, modifier.fillMaxWidth().heightIn(min = 52.dp), enabled, shape = MaterialTheme.shapes.medium,
        colors = ButtonDefaults.filledTonalButtonColors(MaterialTheme.colorScheme.surfaceContainerHigh, MaterialTheme.colorScheme.onSurface)) { Text(text) }

/** An icon, a title and one or two lines under it, for use alone in a [Panel] or inside [Rows]. */
@Composable
fun LineItem(@DrawableRes icon: Int, tone: Tone, title: String, detail: String, label: String? = null, onClick: (() -> Unit)? = null) {
    Row(
        (if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).fillMaxWidth().heightIn(min = 72.dp)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        Arrangement.spacedBy(16.dp),
    ) {
        Glyph(icon, size = 26.dp, tint = tone.strong)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            if (label != null) Text(label, style = MaterialTheme.typography.labelMedium, color = tone.strong)
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotEmpty()) Muted(detail)
        }
        if (onClick != null) Glyph(R.drawable.ic_next, size = 20.dp, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
fun InfoRow(@DrawableRes icon: Int, tone: Tone, title: String, detail: String, label: String? = null, onClick: (() -> Unit)? = null) =
    Rows(listOf(Unit)) { LineItem(icon, tone, title, detail, label, onClick) }

@Composable
fun Bullets(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items.forEach { item ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Box(Modifier.padding(top = 10.dp).size(6.dp).background(MaterialTheme.colorScheme.outline, CircleShape))
                Text(item, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** Numbered steps, for things that must happen in order. */
@Composable
fun Steps(items: List<String>) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        items.forEachIndexed { index, item ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${index + 1}", Modifier.widthIn(min = 18.dp), style = Figure.copy(fontSize = 22.sp, lineHeight = 26.sp), color = MaterialTheme.colorScheme.outline)
                Text(item, style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

/** "just now", "5 minutes ago", "yesterday". */
fun ago(at: Long, now: Long): String =
    if (now - at < DateUtils.MINUTE_IN_MILLIS) "just now"
    else DateUtils.getRelativeTimeSpanString(at, now, DateUtils.MINUTE_IN_MILLIS).toString().replaceFirstChar(Char::lowercase)

/** Opens the Claude app with [text] ready to send, or the share menu if Claude is not installed. */
fun shareToClaude(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    try {
        context.startActivity(Intent(send).setPackage("com.anthropic.claude"))
    } catch (_: ActivityNotFoundException) {
        share(context, text)
    }
}

fun share(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, "Share report"))
}
