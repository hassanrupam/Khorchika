package com.khorchika.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.amountToInput
import com.khorchika.app.data.Entry
import com.khorchika.app.data.Transfer
import com.khorchika.app.data.TxType
import com.khorchika.app.nudge
import com.khorchika.app.parseAmount
import java.time.LocalDate
import java.time.YearMonth

private enum class Form(val label: String) { EXPENSE("Expense"), INCOME("Income"), TRANSFER("Transfer") }

/** Adds an entry or transfer when [id] is 0; otherwise edits the transfer or entry with that id. */
@Composable
fun EditEntryScreen(vm: AppViewModel, id: Long, isTransfer: Boolean, onDone: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    var form by rememberSaveable { mutableStateOf(if (isTransfer) Form.TRANSFER else Form.EXPENSE) }
    var amountText by rememberSaveable { mutableStateOf("") }
    var categoryId by rememberSaveable { mutableLongStateOf(0) }
    var accountId by rememberSaveable { mutableLongStateOf(0) }
    var toAccountId by rememberSaveable { mutableLongStateOf(0) }
    var ruleId by rememberSaveable { mutableStateOf<Long?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    var epochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var loaded by rememberSaveable { mutableStateOf(false) }
    var confirmingDelete by remember { mutableStateOf(false) }
    val amountFocus = remember { FocusRequester() }

    LaunchedEffect(categories.isNotEmpty() && accounts.isNotEmpty()) {
        if (loaded || categories.isEmpty() || accounts.isEmpty()) return@LaunchedEffect
        if (id == 0L) {
            if (accountId == 0L) accountId = vm.defaultAccount() ?: accounts.first().account.id
        } else if (isTransfer) {
            val transfer = vm.transfer(id) ?: return@LaunchedEffect onDone()
            amountText = amountToInput(transfer.amount)
            accountId = transfer.fromAccountId
            toAccountId = transfer.toAccountId
            note = transfer.note
            epochDay = transfer.epochDay
            ruleId = transfer.ruleId
        } else {
            val entry = vm.entry(id) ?: return@LaunchedEffect onDone()
            amountText = amountToInput(entry.amount)
            categoryId = entry.categoryId
            accountId = entry.accountId
            note = entry.note
            epochDay = entry.epochDay
            ruleId = entry.ruleId
            form = if (categories.first { it.id == entry.categoryId }.type == TxType.EXPENSE) Form.EXPENSE else Form.INCOME
        }
        loaded = true
    }
    LaunchedEffect(Unit) { if (id == 0L && amountText.isEmpty()) amountFocus.requestFocus() }

    val amount = parseAmount(amountText)
    val dashboard by vm.dashboard.collectAsStateWithLifecycle()
    val currency = LocalCurrency.current
    // Only for something new this month; a saved entry is already part of the figures.
    val caution = dashboard?.month?.takeIf { id == 0L && form == Form.EXPENSE && LocalDate.ofEpochDay(epochDay) in it.span.start..it.span.end }
        ?.let { month -> categories.find { it.id == categoryId }?.let { nudge(it, amount, month, currency) } }
    val noun = if (id != 0L && isTransfer) "transfer" else "entry"

    val missing = when {
        amount == null -> "Enter an amount"
        form == Form.TRANSFER && toAccountId == 0L -> "Choose where it goes"
        form != Form.TRANSFER && categoryId == 0L -> "Choose a category"
        !loaded || accountId == 0L || (form == Form.TRANSFER && toAccountId == accountId) -> "Choose an account"
        else -> null
    }
    val save = {
        if (form == Form.TRANSFER) {
            vm.save(Transfer(id, amount!!, accountId, toAccountId, note.trim(), epochDay, ruleId))
        } else {
            vm.save(Entry(id, amount!!, categoryId, note.trim(), epochDay, accountId, ruleId))
        }
        // Show the month it landed in, so the saved entry is visible.
        vm.showMonth(YearMonth.from(LocalDate.ofEpochDay(epochDay)))
        onDone()
    }

    Scaffold(
        topBar = {
            BackTopBar(if (id == 0L) "New entry" else "Edit $noun", onDone) {
                if (id != 0L) {
                    IconButton(onClick = { confirmingDelete = true }) { Icon(Icons.Outlined.Delete, "Delete $noun") }
                }
            }
        },
        bottomBar = { SaveBar(if (id == 0L) "Save ${form.label.lowercase()}" else "Save changes", missing, caution, save) },
    ) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).verticalScroll(rememberScrollState())
                .padding(horizontal = Gutter),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            // Entries and transfers are stored apart, so a saved one can't turn into the other.
            val forms = if (id == 0L) Form.entries else Form.entries - Form.TRANSFER
            if (form in forms) Segments(forms, form, Form::label) { form = it; categoryId = 0 }
            AmountInput(amountText, { amountText = it }, amountFocus)
            if (form == Form.TRANSFER) {
                AccountPicker(vm, "From", accounts, accountId) { accountId = it }
                AccountPicker(vm, "To", accounts.filter { it.account.id != accountId }, toAccountId) { toAccountId = it }
            } else {
                val type = if (form == Form.EXPENSE) TxType.EXPENSE else TxType.INCOME
                CategoryPicker(categories.filter { it.type == type }, categoryId) { categoryId = it }
                AccountPicker(vm, if (form == Form.EXPENSE) "Paid from" else "Added to", accounts, accountId) { accountId = it }
            }
            DayPicker(epochDay) { epochDay = it }
            NoteField(note, { note = it }, "Note (optional)")
            Box(Modifier.height(4.dp))
        }
    }

    if (confirmingDelete) {
        DeleteDialog("Delete this $noun?", "This can't be undone.", onDismiss = { confirmingDelete = false }) {
            if (isTransfer) vm.deleteTransfer(id) else vm.deleteEntry(id)
            confirmingDelete = false
            onDone()
        }
    }
}

/** Today and yesterday in one tap; any other day through the calendar. */
@Composable
private fun DayPicker(epochDay: Long, onPick: (Long) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val today = LocalDate.now().toEpochDay()
    val quick = mapOf("Today" to today, "Yesterday" to today - 1)
    Column {
        FieldLabel("Date")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quick.forEach { (label, day) -> DayChoice(label, epochDay == day) { onPick(day) } }
            val other = epochDay !in quick.values
            DayChoice(if (other) formatDay(epochDay) else "Other day", other) { picking = true }
        }
    }
    if (picking) DateDialog(epochDay, { picking = false }, onPick)
}

@Composable
private fun DayChoice(label: String, selected: Boolean, onClick: () -> Unit) {
    Choice(selected, onClick) {
        Text(label, Modifier.padding(horizontal = 14.dp, vertical = 12.dp), style = MaterialTheme.typography.labelLarge)
    }
}
