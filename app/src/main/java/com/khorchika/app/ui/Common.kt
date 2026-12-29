package com.khorchika.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.khorchika.app.data.Account
import com.khorchika.app.data.Category
import java.time.YearMonth
import java.time.format.DateTimeFormatter

val monthFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMMM yyyy")
val dayFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEE, d MMM yyyy")

/** Space between the screen edge and its cards. */
val Gutter = 16.dp

/** Tapping the month jumps back to the current one. */
@Composable
fun MonthTopBar(month: YearMonth, onMonth: (YearMonth) -> Unit, actions: @Composable () -> Unit = {}) =
    PeriodTopBar(
        month.format(monthFormat),
        "month",
        onPrevious = { onMonth(month.minusMonths(1)) },
        onNow = { onMonth(YearMonth.now()) },
        onNext = { onMonth(month.plusMonths(1)) },
        actions = actions,
    )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PeriodTopBar(
    title: String,
    unit: String,
    onPrevious: () -> Unit,
    onNow: () -> Unit,
    onNext: () -> Unit,
    actions: @Composable () -> Unit = {},
) {
    TopAppBar(
        title = {
            Text(
                title,
                Modifier.clip(CircleShape).clickable(onClickLabel = "Go to this $unit", onClick = onNow)
                    .padding(vertical = 6.dp).padding(end = 12.dp),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        actions = {
            IconButton(onClick = onPrevious) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous $unit") }
            IconButton(onClick = onNext) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next $unit") }
            actions()
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BackTopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    TopAppBar(
        title = { Text(title, style = MaterialTheme.typography.titleLarge) },
        navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
        actions = { actions() },
    )
}

/** The white (or raised dark) card that groups related content. */
@Composable
fun Panel(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) { Column(content = content) }
}

/** Deep green with two soft lights that drift into place when the card first appears. */
@Composable
fun HeroCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val source = remember { MutableInteractionSource() }
    val drift = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        awaitDrawn()
        drift.animateTo(1f, tween(2200, easing = Glide))
    }
    Surface(
        modifier.fillMaxWidth().pressScale(source),
        shape = MaterialTheme.shapes.extraLarge,
        color = Hero.bottom,
        contentColor = Hero.content,
    ) {
        Column(
            Modifier.drawBehind {
                drawRect(Brush.linearGradient(listOf(Hero.top, Hero.bottom), Offset.Zero, Offset(size.width, size.height)))
                val move = drift.value
                glow(Offset(size.width * (0.45f + 0.5f * move), size.height * 0.05f), size.width * 0.55f, 0.30f * move)
                glow(Offset(size.width * (0.5f - 0.42f * move), size.height * 1.05f), size.width * 0.5f, 0.16f * move)
            }
                .then(if (onClick == null) Modifier else Modifier.clickable(source, LocalIndication.current, onClick = onClick))
                .fillMaxWidth().padding(22.dp),
            content = content,
        )
    }
}

private fun DrawScope.glow(centre: Offset, radius: Float, strength: Float) =
    drawCircle(Brush.radialGradient(listOf(Hero.accent.copy(alpha = strength), Color.Transparent), centre, radius), radius, centre)

/** A heading above a panel, with an optional "Add" button or trailing text. */
@Composable
fun SectionHeader(title: String, trailing: String? = null, addLabel: String? = null, onAdd: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(start = 6.dp, end = if (addLabel == null) 6.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        if (trailing != null) {
            Text(trailing, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (addLabel != null) {
            TextButton(onClick = onAdd) {
                Icon(Icons.Default.Add, null, Modifier.padding(end = 4.dp).size(18.dp))
                Text(addLabel)
            }
        }
    }
}

/** One line of a list: badge, title with details below, and something at the end. */
@Composable
fun ItemRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    warning: String? = null,
    leading: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick == null) Modifier else Modifier.clickable(onClick = onClick))
            .heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrEmpty()) {
                Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (warning != null) {
                Text(warning, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }
        trailing()
    }
}

/** Emoji on a soft tint; [seed] picks the hue, so each category keeps its own colour everywhere. */
@Composable
fun EmojiBadge(emoji: String, seed: Long, size: Dp = 44.dp) {
    val hue = (150f + seed * 137.5f) % 360f
    val tint = if (LocalDark.current) Color.hsl(hue, 0.28f, 0.22f) else Color.hsl(hue, 0.60f, 0.92f)
    Box(
        Modifier.size(size).background(tint, RoundedCornerShape(size * 0.34f)).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) { Text(emoji, style = if (size > 44.dp) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium) }
}

/** The provider's logo for MFS accounts, otherwise the emoji for the kind of account. */
@Composable
fun AccountBadge(account: Account, size: Dp = 44.dp) {
    val logo = account.provider?.logo
    if (logo == null) EmojiBadge(account.kind.emoji, account.kind.ordinal * 2L, size) else ProviderLogo(logo, size)
}

@Composable
fun ProviderLogo(@DrawableRes logo: Int, size: Dp) {
    val shape = RoundedCornerShape(size * 0.34f)
    Image(
        painterResource(logo),
        null,
        // Most of these logos are on white, so an outline keeps their shape on a white card.
        Modifier.size(size).clip(shape).border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape),
    )
}

@Composable
fun IconBadge(icon: ImageVector) {
    Box(
        Modifier.size(44.dp).background(MaterialTheme.colorScheme.secondaryContainer, RoundedCornerShape(15.dp)),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(22.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
}

/** A progress bar that fills from empty when it appears and glides to every later value. */
@Composable
fun Meter(fraction: Float, color: Color, modifier: Modifier = Modifier, track: Color = color.copy(alpha = 0.18f)) {
    val target = fraction.coerceIn(0f, 1f)
    val shown = remember { Animatable(0f) }
    LaunchedEffect(target) {
        awaitDrawn()
        shown.animateTo(target, tween(1000, delayMillis = 120, easing = Glide))
    }
    Canvas(modifier.fillMaxWidth().height(8.dp)) {
        val radius = CornerRadius(size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        if (shown.value > 0f) {
            val width = (size.width * shown.value).coerceAtLeast(size.height)
            drawRoundRect(color, size = Size(width, size.height), cornerRadius = radius)
        }
    }
}

/** A category with a full-width bar, so bars in a list share one scale. */
@Composable
fun MeterRow(
    category: Category,
    amount: String,
    fraction: Float,
    color: Color,
    detail: String,
    amountColor: Color = MaterialTheme.colorScheme.onSurface,
    track: Color = color.copy(alpha = 0.18f),
    onClick: (() -> Unit)? = null,
) {
    Row(
        (if (onClick == null) Modifier else Modifier.clickable(onClick = onClick)).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        EmojiBadge(category.emoji, category.id)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    category.name,
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.bodyLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(amount, style = MaterialTheme.typography.titleMedium, color = amountColor)
            }
            Meter(fraction, color, track = track)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(Modifier.padding(bottom = 10.dp)) { IconBadge(icon) }
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Text(
            body,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}
