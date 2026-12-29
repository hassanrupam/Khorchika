package com.khorchika.app.ui

import androidx.compose.material3.Icon
import androidx.compose.material.icons.outlined.Lightbulb
import androidx.compose.material.icons.Icons
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.khorchika.app.AppViewModel
import com.khorchika.app.amountToInput
import com.khorchika.app.data.Account
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.AccountKind
import com.khorchika.app.data.Category
import com.khorchika.app.data.Provider
import com.khorchika.app.format
import com.khorchika.app.parseAmount
import com.khorchika.app.parseBalance
import java.time.LocalDate
import kotlinx.coroutines.launch

private const val MILLIS_PER_DAY = 86_400_000L
private const val CATEGORY_COLUMNS = 4
private const val PROVIDER_COLUMNS = 5

/** A switch between a few options, with a pill that slides to the chosen one. */
@Composable
fun <T> Segments(options: List<T>, selected: T, label: (T) -> String, modifier: Modifier = Modifier, onSelect: (T) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalHapticFeedback.current
    BoxWithConstraints(modifier.fillMaxWidth().background(scheme.surfaceContainerHigh, CircleShape).padding(4.dp)) {
        val slot = maxWidth / options.size
        val x by animateDpAsState(
            slot * options.indexOf(selected).coerceAtLeast(0),
            spring(dampingRatio = 0.72f, stiffness = 420f),
            label = "segment",
        )
        Box(Modifier.offset { IntOffset(x.roundToPx(), 0) }.size(slot, 44.dp).background(scheme.primary, CircleShape))
        Row(Modifier.selectableGroup()) {
            options.forEach { option ->
                val chosen = option == selected
                val color by animateColorAsState(if (chosen) scheme.onPrimary else scheme.onSurfaceVariant, label = "label")
                Box(
                    Modifier.weight(1f).height(44.dp).clip(CircleShape).selectable(chosen, role = Role.RadioButton) {
                        if (!chosen) {
                            haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                            onSelect(option)
                        }
                    },
                    contentAlignment = Alignment.Center,
                ) { Text(label(option), style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1) }
            }
        }
    }
}

/** The amount in large centred digits; tapping anywhere around it starts typing. */
@Composable
fun AmountInput(text: String, onText: (String) -> Unit, focus: FocusRequester = remember { FocusRequester() }) {
    val invalid = text.isNotEmpty() && parseAmount(text) == null
    val color = if (invalid) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    val faded = MaterialTheme.colorScheme.onSurfaceVariant
    val style = MaterialTheme.typography.displayMedium
    // Tracks the cursor, so an amount that is filled in for editing starts with it at the end.
    var field by remember { mutableStateOf(TextFieldValue()) }
    if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    Column(
        Modifier.fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, indication = null) { focus.requestFocus() }
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(LocalCurrency.current.symbol, style = style, color = faded)
            BasicTextField(
                value = field,
                onValueChange = { if (it.text.length <= 15) { field = it; onText(it.text) } },
                textStyle = style.copy(color = color),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.width(IntrinsicSize.Min).widthIn(min = 32.dp).focusRequester(focus)
                    .semantics { contentDescription = "Amount" },
                decorationBox = { innerField ->
                    Box {
                        if (text.isEmpty()) Text("0", style = style, color = MaterialTheme.colorScheme.outlineVariant)
                        innerField()
                    }
                },
            )
        }
        if (invalid) {
            Text(
                "Enter an amount above zero, with at most 2 decimals",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }
    }
}

@Composable
fun NoteField(text: String, onText: (String) -> Unit, label: String, maxLength: Int = 200) {
    OutlinedTextField(
        value = text,
        onValueChange = { onText(it.take(maxLength)) },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
fun FieldLabel(text: String) {
    Text(
        text,
        Modifier.padding(start = 2.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** A rounded option that fills with the brand colour's container when chosen. */
@Composable
fun Choice(selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val fill by animateColorAsState(if (selected) scheme.primaryContainer else scheme.surfaceContainerLowest, label = "fill")
    val line by animateColorAsState(if (selected) scheme.primary else scheme.outlineVariant, label = "line")
    Surface(
        modifier.pressScale(source, 0.93f).clip(MaterialTheme.shapes.medium)
            .selectable(selected, source, LocalIndication.current, role = Role.RadioButton) {
                haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
                onClick()
            },
        shape = MaterialTheme.shapes.medium,
        color = fill,
        contentColor = if (selected) scheme.onPrimaryContainer else scheme.onSurface,
        border = BorderStroke(if (selected) 2.dp else 1.dp, line),
        content = content,
    )
}

@Composable
fun CategoryPicker(categories: List<Category>, selected: Long, onSelect: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.chunked(CATEGORY_COLUMNS).forEach { row ->
            Row(Modifier.height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { category ->
                    Choice(category.id == selected, { onSelect(category.id) }, Modifier.weight(1f).fillMaxHeight()) {
                        Column(
                            Modifier.fillMaxWidth().heightIn(min = 88.dp).padding(horizontal = 2.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            EmojiBadge(category.emoji, category.id, 40.dp)
                            Text(
                                category.name,
                                style = MaterialTheme.typography.labelSmall,
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                repeat(CATEGORY_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

/** Accounts with their balances, ending with an option that creates one of [newKind] and selects it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountPicker(
    vm: AppViewModel,
    label: String,
    accounts: List<AccountBalance>,
    selected: Long,
    newKind: AccountKind = AccountKind.BANK,
    onSelect: (Long) -> Unit,
) {
    var creating by remember { mutableStateOf(false) }
    Column {
        FieldLabel(label)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            accounts.forEach { (account, balance) ->
                Choice(account.id == selected, { onSelect(account.id) }) {
                    Row(
                        Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        AccountBadge(account, 32.dp)
                        Column {
                            Text(account.name, style = MaterialTheme.typography.labelLarge)
                            Text(LocalCurrency.current.format(balance), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            TextButton(onClick = { creating = true }, Modifier.heightIn(min = 52.dp)) { Text("+ New") }
        }
    }
    if (creating) {
        AccountSheet(
            AccountBalance(Account(name = "", kind = newKind), 0),
            onDismiss = { creating = false },
            onSave = { vm.save(it, onSelect) },
        )
    }
}

/**
 * A form that slides up from the bottom. Its buttons close it with the same motion, then act;
 * [onDismiss] always runs last and should remove the sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FormSheet(
    title: String,
    onDismiss: () -> Unit,
    action: String,
    enabled: Boolean = true,
    onAction: () -> Unit,
    secondary: String? = null,
    onSecondary: () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun close(then: () -> Unit) {
        then()
        scope.launch { state.hide() }.invokeOnCompletion { onDismiss() }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state) {
        Column(
            Modifier.imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall)
            content()
            Column {
                Button(onClick = { close(onAction) }, Modifier.fillMaxWidth().heightIn(min = 54.dp), enabled) { Text(action) }
                if (secondary != null) {
                    TextButton(onClick = { close(onSecondary) }, Modifier.fillMaxWidth().padding(top = 4.dp)) {
                        Text(secondary, color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}

/** Asks for the balance as it is now; the opening balance is adjusted to make that true. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountSheet(item: AccountBalance, onDismiss: () -> Unit, onSave: (Account) -> Unit, onDelete: (() -> Unit)? = null) {
    val initial = if (item.balance > 0) amountToInput(item.balance) else ""
    var name by remember { mutableStateOf(item.account.name) }
    var kind by remember { mutableStateOf(item.account.kind) }
    var provider by remember { mutableStateOf(item.account.provider) }
    var text by remember { mutableStateOf(initial) }
    val balance = if (text == initial || text.isBlank()) item.balance else parseBalance(text)
    FormSheet(
        title = if (item.account.id == 0L) "New account" else item.account.name,
        onDismiss = onDismiss,
        action = "Save",
        enabled = name.isNotBlank() && balance != null,
        onAction = {
            val opening = item.account.openingBalance + balance!! - item.balance
            onSave(
                item.account.copy(
                    name = name.trim(),
                    kind = kind,
                    openingBalance = opening,
                    provider = provider.takeIf { kind == AccountKind.MOBILE },
                ),
            )
        },
        secondary = if (onDelete == null) null else "Delete account",
        onSecondary = { onDelete?.invoke() },
    ) {
        Column {
            FieldLabel("Type")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccountKind.entries.forEach {
                    Choice(it == kind, { kind = it }) {
                        Text(
                            "${it.emoji} ${it.label}",
                            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }
        if (kind == AccountKind.MOBILE) {
            ProviderPicker(provider) { chosen ->
                // Fills in the name, unless the user has typed one of their own.
                if (name.isBlank() || name == provider?.label) name = chosen?.label.orEmpty()
                provider = chosen
            }
        }
        OutlinedTextField(
            value = text,
            onValueChange = { text = it },
            label = { Text(if (kind.isSavings) "Saved so far" else "Balance right now") },
            placeholder = { Text(LocalCurrency.current.format(item.balance)) },
            prefix = { Text("${LocalCurrency.current.symbol} ") },
            isError = balance == null,
            textStyle = MaterialTheme.typography.titleLarge,
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth(),
        )
        NoteField(name, { name = it }, "Name", maxLength = 30)
    }
}

@Composable
private fun ProviderPicker(selected: Provider?, onSelect: (Provider?) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        FieldLabel("Which service?")
        (Provider.entries + null).chunked(PROVIDER_COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { provider ->
                    Choice(provider == selected, { onSelect(provider) }, Modifier.weight(1f)) {
                        Column(
                            Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            AccountBadge(Account(name = "", kind = AccountKind.MOBILE, provider = provider), 36.dp)
                            Text(provider?.label ?: "Other", style = MaterialTheme.typography.labelSmall, maxLines = 1)
                        }
                    }
                }
                repeat(PROVIDER_COLUMNS - row.size) { Box(Modifier.weight(1f)) }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(epochDay: Long, onDismiss: () -> Unit, onPick: (Long) -> Unit) {
    // The picker works in UTC midnights, which map directly onto epoch days.
    val picker = rememberDatePickerState(initialSelectedDateMillis = epochDay * MILLIS_PER_DAY)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                picker.selectedDateMillis?.let { onPick(Math.floorDiv(it, MILLIS_PER_DAY)) }
                onDismiss()
            }) { Text("OK") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    ) { DatePicker(picker) }
}

/** The form's main button, kept above the keyboard. [missing] says what still has to be filled in, [caution] what is worth a thought first. */
@Composable
fun SaveBar(label: String, missing: String?, caution: String? = null, onSave: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val haptics = LocalHapticFeedback.current
    val ready = missing == null
    val scheme = MaterialTheme.colorScheme
    val fill by animateColorAsState(if (ready) scheme.primary else scheme.surfaceContainerHighest, label = "save")
    Surface(color = scheme.background) {
        Column(Modifier.imePadding().navigationBarsPadding().padding(horizontal = Gutter, vertical = 10.dp)) {
            if (caution != null) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp)
                        .background(LocalChartColors.current.warning.copy(alpha = 0.16f), MaterialTheme.shapes.small)
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Outlined.Lightbulb, null, Modifier.size(20.dp), tint = LocalChartColors.current.warning)
                    Text(caution, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Button(
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    onSave()
                },
                enabled = ready,
                interactionSource = source,
                colors = ButtonDefaults.buttonColors(containerColor = fill, disabledContainerColor = fill),
                modifier = Modifier
                    .pressScale(source).fillMaxWidth().heightIn(min = 56.dp),
            ) {
                AnimatedContent(
                    missing ?: label,
                    transitionSpec = {
                        (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 })
                    },
                    label = "save",
                ) { Text(it, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
fun DeleteDialog(title: String, body: String, onDismiss: () -> Unit, onDelete: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(body) },
        confirmButton = {
            TextButton(onClick = onDelete) { Text("Delete", color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

fun formatDay(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(dayFormat)
