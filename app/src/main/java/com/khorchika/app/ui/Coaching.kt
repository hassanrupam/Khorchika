package com.khorchika.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.TrendingDown
import androidx.compose.material.icons.automirrored.outlined.TrendingFlat
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.khorchika.app.Overview
import com.khorchika.app.SavingPlan
import com.khorchika.app.Tip
import com.khorchika.app.TipKind
import com.khorchika.app.Trend
import com.khorchika.app.amountToInput
import com.khorchika.app.format
import com.khorchika.app.goalChoices
import com.khorchika.app.parseAmount
import com.khorchika.app.roughly
import kotlin.math.abs

/** A heading with the way to see more beside it. */
@Composable
fun LinkHeader(title: String, link: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = onClick) { Text(link) }
    }
}

/** How this month is going against the savings goal, and what would close a gap. */
@Composable
fun GoalCard(plan: SavingPlan, onEdit: () -> Unit) {
    val currency = LocalCurrency.current
    val goal = plan.goal
    if (goal == null) {
        Panel {
            ItemRow(
                "Set a savings goal",
                detail = "Choose what to keep each month and see whether you're on track",
                leading = { IconBadge(Icons.Outlined.Savings) },
                onClick = onEdit,
            ) { Text("Set", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
        }
        return
    }
    val projected = plan.projected
    val onTrack = projected != null && projected >= goal
    val (title, detail) = when {
        projected == null -> "Aiming to keep ${currency.format(goal)}" to
            if (plan.expectedIncome == 0L) "Add your income to see whether you're on track." else "It's early in the month. Your outlook appears here in a few days."
        onTrack && plan.daysLeft == 0 -> "Goal reached" to "You kept ${currency.format(projected)} this month. The same every month is ${currency.format(roughly(projected * 12))} a year."
        onTrack -> "On track to keep about ${currency.format(roughly(projected))}" to
            "Your goal is ${currency.format(goal)}. Keep this up for a year and it becomes ${currency.format(roughly(projected * 12))}."
        plan.daysLeft == 0 -> "${currency.format(plan.gap)} short of your goal" to "A new month starts tomorrow. It is a fresh chance to keep more."
        else -> "About ${currency.format(roughly(plan.gap))} short of your goal" to
            (plan.easePerDay?.let { "${currency.format(roughly(it + 999))} less a day from now on closes the gap." }
                ?: "It's a stretch this month, but every bit you keep counts. Start with one small cut.")
    }
    val color = if (projected == null || onTrack) MaterialTheme.colorScheme.primary else LocalChartColors.current.warning
    Panel {
        Row(
            Modifier.clickable(onClickLabel = "Change goal", onClick = onEdit).fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            val share = projected?.let { (it.coerceAtLeast(0) * 100 / goal).coerceAtMost(999) }
            Ring((share ?: 0) / 100f, color, 88.dp) {
                Text(share?.let { "$it%" } ?: "–", style = MaterialTheme.typography.titleLarge)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(detail, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun GoalSheet(plan: SavingPlan, onDismiss: () -> Unit, onSave: (Long?) -> Unit) {
    val currency = LocalCurrency.current
    val choices = goalChoices(plan.expectedIncome)
    var text by remember { mutableStateOf(amountToInput(plan.goal ?: choices.getOrNull(1)?.second ?: 0).takeIf { it != "0" }.orEmpty()) }
    val amount = parseAmount(text)
    FormSheet(
        title = "Monthly savings goal",
        onDismiss = onDismiss,
        action = "Save goal",
        enabled = amount != null,
        onAction = { onSave(amount) },
        secondary = if (plan.goal == null) null else "Remove goal",
        onSecondary = { onSave(null) },
    ) {
        Text("How much of your income do you want to keep?", color = MaterialTheme.colorScheme.onSurfaceVariant)
        AmountInput(text, { text = it })
        if (choices.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                choices.forEach { (percent, value) ->
                    Choice(amount == value, { text = amountToInput(value) }, Modifier.weight(1f)) {
                        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$percent%", style = MaterialTheme.typography.titleMedium)
                            Text(currency.format(value), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
        if (amount != null) {
            Text(
                "In a year that's ${currency.format(amount * 12)}.",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

/** Ways to keep more, the most useful first. */
@Composable
fun CoachPanel(data: Overview, hasUsual: Boolean, onTip: (Tip) -> Unit) {
    var showAll by rememberSaveable { mutableStateOf(false) }
    val tips = data.tips
    SectionHeader(if (data.isHigh) "Spending is running high" else "Ways to keep more")
    Panel {
        if (tips.isEmpty()) {
            Text(
                when {
                    data.isHigh -> "Most of it went on needs, so there's no easy cut to suggest. Holding off on extras until next month helps most."
                    hasUsual -> "Nothing stands out to cut. Your spending is close to its usual."
                    else -> "Keep adding what you pay for. Ideas appear here once there's enough to learn from."
                },
                Modifier.padding(18.dp),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val shown = if (showAll) tips else tips.take(2)
        shown.forEachIndexed { index, tip ->
            if (index > 0) HorizontalDivider(Modifier.padding(horizontal = 18.dp), color = MaterialTheme.colorScheme.outlineVariant)
            TipRow(tip) { onTip(tip) }
        }
        if (tips.size > 2) {
            TextButton(onClick = { showAll = !showAll }, Modifier.align(Alignment.CenterHorizontally).padding(bottom = 6.dp)) {
                Text(if (showAll) "Show fewer" else "Show ${tips.size - 2} more")
            }
        }
    }
}

@Composable
private fun TipRow(tip: Tip, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        val category = tip.category
        if (category != null) EmojiBadge(category.emoji, category.id) else IconBadge(Icons.Outlined.Savings)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(tip.title, style = MaterialTheme.typography.titleMedium)
            Text(tip.detail, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 32.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.background(scheme.primaryContainer, CircleShape).padding(horizontal = 12.dp, vertical = 5.dp)) {
                    Text(
                        "${if (tip.kind == TipKind.MOVE) "Set aside" else "Keep"} ${LocalCurrency.current.format(roughly(tip.keeps))}" +
                            if (tip.monthly) " a month" else if (tip.kind == TipKind.MOVE) "" else " this month",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onPrimaryContainer,
                    )
                }
                Box(Modifier.weight(1f))
                Text(
                    when {
                        tip.kind == TipKind.MOVE -> "Move it"
                        tip.ruleId != null -> "Review"
                        (category?.monthlyBudget ?: category?.weeklyBudget) != null -> "Change limit"
                        else -> "Set a limit"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                )
            }
        }
    }
}

/** A category against its own usual, with its last six months as small bars. */
@Composable
fun TrendRow(trend: Trend, running: Boolean) {
    val currency = LocalCurrency.current
    val change = trend.change
    // A few percent either way is just life.
    val same = abs(change) * 100 <= trend.usual * 5
    val (icon, tint) = when {
        same -> Icons.AutoMirrored.Outlined.TrendingFlat to MaterialTheme.colorScheme.onSurfaceVariant
        change > 0 -> Icons.AutoMirrored.Outlined.TrendingUp to LocalChartColors.current.expense
        else -> Icons.AutoMirrored.Outlined.TrendingDown to MaterialTheme.colorScheme.primary
    }
    val text = when {
        same -> "About the same as usual"
        trend.usual == 0L -> "${currency.format(change)}, usually nothing${if (running) " by now" else ""}"
        change > 0 -> "${currency.format(change)} above usual"
        else -> "${currency.format(-change)} below usual"
    }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        EmojiBadge(trend.category.emoji, trend.category.id)
        Column(Modifier.weight(1f)) {
            Text(trend.category.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, null, Modifier.size(18.dp), tint = tint)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (trend.risingFor >= 2) {
                Text(
                    "Rose ${trend.risingFor} months in a row before this",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        MiniBars(trend.months, tint)
    }
}
