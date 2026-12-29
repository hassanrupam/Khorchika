package com.khorchika.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.Payments
import androidx.compose.material.icons.outlined.SettingsBrightness
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khorchika.app.AppViewModel
import com.khorchika.app.Currency
import com.khorchika.app.data.Category
import com.khorchika.app.data.TxType
import java.time.LocalDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit, onCategories: () -> Unit) {
    val current = LocalCurrency.current
    val export = rememberLauncherForActivityResult(CreateDocument("text/csv")) { uri -> uri?.let(vm::exportCsv) }

    var choosingCurrency by remember { mutableStateOf(false) }

    Scaffold(topBar = { BackTopBar("Settings", onBack) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(horizontal = Gutter)) {
            val entrance = rememberEntrance()
            val theme by vm.theme.collectAsStateWithLifecycle()
            Column(Modifier.rise(entrance, 0)) {
                SectionHeader("Appearance")
                Row(
                    Modifier.selectableGroup().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    ThemeMode.entries.forEach { mode ->
                        ThemeTile(mode, mode == theme, Modifier.weight(1f)) { vm.setTheme(mode) }
                    }
                }
            }
            SectionHeader("General")
            Panel(Modifier.rise(entrance, 1)) {
                SettingRow(Icons.Outlined.Category, "Categories", "Rename them, or mark what you can't cut back on", onCategories)
                SettingRow(Icons.Outlined.Payments, "Currency", "${current.symbol}  ${current.label}") { choosingCurrency = true }
                SettingRow(Icons.Outlined.FileDownload, "Export to CSV", "Save every entry as a spreadsheet file") {
                    export.launch("khorchika-${LocalDate.now()}.csv")
                }
            }
        }
    }

    if (choosingCurrency) {
        var choice by remember { mutableStateOf(current) }
        FormSheet("Currency", { choosingCurrency = false }, "Save", onAction = { vm.setCurrency(choice) }) {
            Text(
                "This only changes the symbol. Amounts are not converted.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Currency.entries.forEach { option ->
                    Choice(option == choice, { choice = option }, Modifier.fillMaxWidth()) {
                        Text("${option.symbol}  ${option.label}", Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
        }
    }
}

/** A miniature of the home screen in the theme it stands for; System shows half of each. */
@Composable
private fun ThemeTile(mode: ThemeMode, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Choice(selected, onClick, modifier) {
        Column(
            Modifier.fillMaxWidth().padding(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth().height(92.dp).clip(MaterialTheme.shapes.small)) {
                if (mode != ThemeMode.DARK) MiniScreen(dark = false, Modifier.weight(1f))
                if (mode != ThemeMode.LIGHT) MiniScreen(dark = true, Modifier.weight(1f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val icon = when (mode) {
                    ThemeMode.SYSTEM -> Icons.Outlined.SettingsBrightness
                    ThemeMode.LIGHT -> Icons.Outlined.LightMode
                    ThemeMode.DARK -> Icons.Outlined.DarkMode
                }
                Icon(icon, null, Modifier.size(18.dp))
                Text(mode.label, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun MiniScreen(dark: Boolean, modifier: Modifier) {
    val colors = colorsFor(dark)
    Column(
        modifier.fillMaxHeight().background(colors.background).padding(7.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(Modifier.fillMaxWidth().height(30.dp).background(Hero.top, RoundedCornerShape(7.dp)))
        repeat(2) {
            Box(Modifier.fillMaxWidth().height(17.dp).background(colors.surfaceContainerLowest, RoundedCornerShape(5.dp)).padding(5.dp)) {
                Box(Modifier.fillMaxWidth(0.6f).fillMaxHeight().background(colors.surfaceContainerHighest, CircleShape))
            }
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, detail: String, onClick: () -> Unit) {
    ItemRow(title, detail = detail, leading = { IconBadge(icon) }, onClick = onClick) {
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun CategoriesScreen(vm: AppViewModel, onBack: () -> Unit) {
    val categories by vm.categories.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<Category?>(null) }

    Scaffold(topBar = { BackTopBar("Categories", onBack) }) { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState())
                .padding(start = Gutter, end = Gutter, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TxType.entries.forEach { type ->
                SectionHeader(if (type == TxType.EXPENSE) "Expense" else "Income", addLabel = "Add category") {
                    editing = Category(name = "", emoji = "", type = type)
                }
                Panel {
                    categories.filter { it.type == type }.forEach { category ->
                        ItemRow(
                            category.name,
                            leading = { EmojiBadge(category.emoji, category.id) },
                            onClick = { editing = category },
                        ) {
                            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }

    editing?.let { category ->
        CategorySheet(
            category,
            onDismiss = { editing = null },
            onSave = { vm.save(it) },
            onDelete = { vm.deleteCategory(category) },
        )
    }
}

@Composable
private fun CategorySheet(category: Category, onDismiss: () -> Unit, onSave: (Category) -> Unit, onDelete: () -> Unit) {
    var name by remember { mutableStateOf(category.name) }
    var emoji by remember { mutableStateOf(category.emoji) }
    var essential by remember { mutableStateOf(category.essential) }
    val isNew = category.id == 0L
    FormSheet(
        title = if (isNew) "New category" else "Edit category",
        onDismiss = onDismiss,
        action = "Save",
        enabled = name.isNotBlank(),
        onAction = {
            val icon = emoji.trim().ifEmpty { name.trim().take(1).uppercase() }
            onSave(category.copy(name = name.trim(), emoji = icon, essential = essential))
        },
        secondary = if (isNew) null else "Delete category",
        onSecondary = onDelete,
    ) {
        NoteField(name, { name = it }, "Name", maxLength = 30)
        // Some emoji are built from several code points, so allow a few characters.
        NoteField(emoji, { emoji = it }, "Emoji (optional)", maxLength = 12)
        if (category.type == TxType.EXPENSE) {
            Row(
                Modifier.fillMaxWidth().toggleable(essential, role = Role.Switch) { essential = it }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(Modifier.weight(1f)) {
                    Text("This is a need", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "The app won't suggest cutting back on it.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(essential, onCheckedChange = null)
            }
        }
    }
}
