package com.khorchika.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.DueBill
import com.khorchika.app.Reminders
import com.khorchika.app.amountToInput
import com.khorchika.app.data.RuleKind
import com.khorchika.app.format
import com.khorchika.app.parseAmount
import com.khorchika.app.status
import java.time.LocalDate

/** Everything waiting to be paid. It stays until each one is confirmed. */
@Composable
fun BillsPanel(bills: List<DueBill>, today: LocalDate, onPay: (DueBill) -> Unit) {
    val currency = LocalCurrency.current
    SectionHeader("To pay", trailing = currency.format(bills.sumOf { it.item.rule.amount * it.count }))
    Panel {
        bills.forEach { bill ->
            val late = bill.daysLate(today) > 0
            Row(
                Modifier.fillMaxWidth()
                    .background(if (late) MaterialTheme.colorScheme.error.copy(alpha = 0.08f) else Color.Transparent)
                    .clickable { onPay(bill) }.padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                RuleBadge(bill.item)
                Column(Modifier.weight(1f)) {
                    Text(bill.item.title, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        bill.status(today),
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (late) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    val more = listOfNotNull(
                        "${bill.count} payments waiting".takeIf { bill.count > 1 },
                        "${bill.item.account.name} is ${currency.format(bill.shortBy)} short".takeIf { bill.shortBy > 0 },
                    ).joinToString(" · ")
                    if (more.isNotEmpty()) {
                        Text(more, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
                    }
                }
                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(currency.format(bill.item.rule.amount), style = MaterialTheme.typography.titleMedium)
                    Button(onClick = { onPay(bill) }) { Text(if (bill.item.rule.kind == RuleKind.TRANSFER) "I saved" else "I paid") }
                }
            }
        }
    }
}

/** Confirms one payment. The amount, account and date start as planned and can all be corrected. */
@Composable
fun PaySheet(vm: AppViewModel, bill: DueBill, onDismiss: () -> Unit) {
    val accounts by vm.accounts.collectAsStateWithLifecycle()
    val currency = LocalCurrency.current
    val rule = bill.item.rule
    val saving = rule.kind == RuleKind.TRANSFER
    var text by remember { mutableStateOf(amountToInput(rule.amount)) }
    var accountId by remember { mutableLongStateOf(rule.accountId) }
    var paidOn by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var pickingDate by remember { mutableStateOf(false) }
    val amount = parseAmount(text)
    FormSheet(
        title = "${bill.item.title} ${if (saving) "saved" else "paid"}?",
        onDismiss = onDismiss,
        action = if (amount == null) "Enter an amount" else "Yes, ${currency.format(amount)} ${if (saving) "saved" else "paid"}",
        enabled = amount != null,
        onAction = { vm.pay(bill, amount!!, accountId, paidOn) },
    ) {
        Text(
            "For ${formatDay(bill.lastDay.toEpochDay())}. " + if (saving) "It moves out of the account below." else "It comes out of the account below.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(15) },
            label = { Text("Amount") },
            prefix = { Text("${currency.symbol} ") },
            isError = amount == null,
            textStyle = MaterialTheme.typography.titleLarge,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        AccountPicker(vm, if (saving) "Taken from" else "Paid from", accounts.filter { !saving || !it.account.kind.isSavings }, accountId) {
            accountId = it
        }
        Panel {
            ItemRow(
                "Date",
                detail = formatDay(paidOn),
                leading = { IconBadge(Icons.Outlined.CalendarMonth) },
                onClick = { pickingDate = true },
            )
        }
    }
    if (pickingDate) DateDialog(paidOn, { pickingDate = false }) { paidOn = it }
}

/** Asks for permission to notify, or opens Android's settings once it can no longer be asked for. */
@Composable
fun rememberReminderPermission(): Pair<Boolean, () -> Unit> {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(Reminders.allowed(context)) }
    LifecycleResumeEffect(Unit) {
        allowed = Reminders.allowed(context)
        onPauseOrDispose {}
    }
    val openSettings = {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName),
        )
    }
    var askedAt by remember { mutableLongStateOf(0) }
    val request = rememberLauncherForActivityResult(RequestPermission()) { granted ->
        allowed = granted
        // An instant refusal means Android didn't show the question at all.
        if (!granted && System.currentTimeMillis() - askedAt < 400) openSettings()
    }
    return allowed to {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            askedAt = System.currentTimeMillis()
            request.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            openSettings()
        }
    }
}

@Composable
fun ReminderPrompt(onAllow: () -> Unit) {
    Panel {
        ItemRow(
            "Turn on reminders",
            detail = "Get a notification from the day before a bill until you've paid it",
            leading = { IconBadge(Icons.Outlined.NotificationsActive) },
            onClick = onAllow,
        ) { Text("Allow", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
    }
}
