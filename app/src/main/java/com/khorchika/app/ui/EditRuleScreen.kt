package com.khorchika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.amountToInput
import com.khorchika.app.data.AccountKind
import com.khorchika.app.data.Frequency
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.TxType
import com.khorchika.app.data.occurrencesUntil
import com.khorchika.app.parseAmount
import java.time.LocalDate

/** Such as rent that opens on the 1st and has to be paid by the 5th. */
private const val DEFAULT_WINDOW = 4

/** Adds a recurring item when [id] is 0, otherwise edits that one. */
@Composable
fun EditRuleScreen(vm: AppViewModel, id: Long, onDone: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var saved by remember { mutableStateOf<RecurringRule?>(null) }
    var kind by rememberSaveable { mutableStateOf(RuleKind.INCOME) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableLongStateOf(0) }
    var accountId by rememberSaveable { mutableLongStateOf(0) }
    var toAccountId by rememberSaveable { mutableLongStateOf(0) }
    var frequency by rememberSaveable { mutableStateOf(Frequency.MONTHLY) }
    var nextDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var endDay by rememberSaveable { mutableStateOf<Long?>(null) }
    var name by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf(false) }
    var windowDays by rememberSaveable { mutableIntStateOf(DEFAULT_WINDOW) }
    var filled by rememberSaveable { mutableStateOf(id == 0L) }
    var confirmingDelete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (id == 0L) return@LaunchedEffect
        val rule = vm.rule(id) ?: return@LaunchedEffect onDone()
        saved = rule
        if (filled) return@LaunchedEffect
        kind = rule.kind
        amountText = amountToInput(rule.amount)
        categoryId = rule.categoryId ?: 0
        accountId = rule.accountId
        toAccountId = rule.toAccountId ?: 0
        frequency = rule.frequency
        nextDay = rule.nextDay
        endDay = rule.endDay
        name = rule.name
        confirm = rule.confirm
        windowDays = rule.windowDays
        filled = true
    }

    val amount = parseAmount(amountText)
    val isTransfer = kind == RuleKind.TRANSFER
    val endsTooSoon = endDay?.let { it < nextDay } ?: false
    // Payments may not overlap the next one, or two would always be open at once.
    val badWindow = confirm && windowDays !in 0..(if (frequency == Frequency.WEEKLY) 6 else 27)
    val missing = when {
        amount == null -> "Enter an amount"
        !isTransfer && categoryId == 0L -> "Choose a category"
        accountId == 0L || (isTransfer && toAccountId == accountId) -> "Choose an account"
        isTransfer && toAccountId == 0L -> "Choose where it's saved"
        endsTooSoon -> "Fix the end date"
        badWindow -> "Fix the last day to pay"
        id != 0L && saved == null -> "Loading"
        else -> null
    }
    // Keeping the original anchor matters for rules on the 29th to 31st.
    val sameSchedule = saved?.let { it.nextDay == nextDay && it.frequency == frequency } ?: false
    val rule = if (missing != null) null else RecurringRule(
        id = id,
        name = name.trim(),
        kind = kind,
        amount = amount!!,
        categoryId = categoryId.takeIf { !isTransfer },
        accountId = accountId,
        toAccountId = toAccountId.takeIf { isTransfer },
        frequency = frequency,
        anchorDay = if (sameSchedule) saved!!.anchorDay else nextDay,
        nextDay = nextDay,
        endDay = endDay,
        active = saved?.let { it.active || it.isFinished } ?: true,
        confirm = confirm,
        windowDays = if (confirm) windowDays else 0,
    )

    val (remindersOn, askForReminders) = rememberReminderPermission()

    Scaffold(
        topBar = {
            BackTopBar(if (id == 0L) "New recurring item" else "Edit recurring item", onDone) {
                if (id != 0L) {
                    IconButton(onClick = { confirmingDelete = true }) { Icon(Icons.Outlined.Delete, "Delete recurring item") }
                }
            }
        },
        bottomBar = {
            SaveBar(if (id == 0L) "Save" else "Save changes", missing) {
                vm.save(rule!!)
                if (rule.confirm && !remindersOn) askForReminders()
                onDone()
            }
        },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Column {
                Segments(RuleKind.entries, kind, RuleKind::label) {
                    kind = it
                    categoryId = 0
                    confirm = it == RuleKind.EXPENSE
                }
                Hint(
                    when (kind) {
                        RuleKind.INCOME -> "Salary or anything else you receive regularly."
                        RuleKind.EXPENSE -> "Rent, bills, subscriptions and other regular payments."
                        RuleKind.TRANSFER -> "DPS or investment. It leaves your main balance but isn't counted as spending."
                    },
                )
                AmountInput(amountText, { amountText = it })
            }
            if (isTransfer) {
                AccountPicker(vm, "Taken from", accounts.filter { !it.account.kind.isSavings }, accountId) { accountId = it }
                AccountPicker(
                    vm,
                    "Saved in",
                    accounts.filter { it.account.kind.isSavings },
                    toAccountId,
                    newKind = AccountKind.DPS,
                ) { toAccountId = it }
            } else {
                val type = if (kind == RuleKind.EXPENSE) TxType.EXPENSE else TxType.INCOME
                CategoryPicker(categories.filter { it.type == type }, categoryId) { categoryId = it }
                AccountPicker(vm, if (kind == RuleKind.EXPENSE) "Paid from" else "Added to", accounts, accountId) { accountId = it }
            }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FieldLabel("Repeats")
                Segments(Frequency.entries, frequency, Frequency::label) { frequency = it }
                Panel {
                    if (kind != RuleKind.INCOME) {
                        ItemRow(
                            "Ask me before recording it",
                            detail = if (confirm) "Reminds you, and nothing is taken out until you confirm" else "Recorded by itself on its date",
                            leading = { IconBadge(Icons.Outlined.NotificationsActive) },
                            onClick = { confirm = !confirm },
                        ) { Switch(checked = confirm, onCheckedChange = { confirm = it }) }
                    }
                    DateRow(
                        if (confirm) "Pay from" else if (id == 0L) "First date" else "Next date", formatDay(nextDay), nextDay,
                    ) { nextDay = it }
                    if (confirm) {
                        DateRow("Last day to pay", formatDay(nextDay + windowDays), nextDay + windowDays) {
                            windowDays = (it - nextDay).toInt()
                        }
                    }
                    DateRow("Ends", endDay?.let(::formatDay) ?: "Never", endDay ?: nextDay, { endDay = null }.takeIf { endDay != null }) {
                        endDay = it
                    }
                }
                if (endsTooSoon) {
                    Text(
                        "The end date is before the ${if (id == 0L) "first" else "next"} date.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                if (badWindow) {
                    Text(
                        if (windowDays < 0) "The last day to pay is before the first one."
                        else "The last day to pay has to come before the next payment starts.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (confirm) {
                    Hint(
                        "You'll be reminded every day${if (nextDay > LocalDate.now().toEpochDay()) " from ${formatDay(nextDay - 1)}" else ""}. After ${formatDay(nextDay + windowDays)} " +
                            "it shows as overdue until you confirm you've paid.",
                    )
                }
                val due = if (rule?.active == true && !rule.confirm) rule.occurrencesUntil(LocalDate.now().toEpochDay()).size else 0
                if (due > 0) Hint("Saving will add $due ${if (due == 1) "entry" else "entries"} for dates up to today.")
            }
            NoteField(name, { name = it }, "Name (optional)")
            Box(Modifier.height(4.dp))
        }
    }

    if (confirmingDelete) {
        DeleteDialog(
            "Delete this recurring item?",
            "Entries it already added are kept.",
            onDismiss = { confirmingDelete = false },
        ) { vm.deleteRule(id); confirmingDelete = false; onDone() }
    }
}

@Composable
private fun DateRow(label: String, value: String, epochDay: Long, onClear: (() -> Unit)? = null, onPick: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    ItemRow(label, detail = value, leading = { IconBadge(Icons.Outlined.CalendarMonth) }, onClick = { picking = true }) {
        if (onClear != null) IconButton(onClick = onClear) { Icon(Icons.Outlined.Close, "Remove end date") }
    }
    if (picking) DateDialog(epochDay, { picking = false }, onPick)
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        Modifier.padding(start = 2.dp, top = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
