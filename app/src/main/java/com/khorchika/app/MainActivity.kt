package com.khorchika.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material.icons.filled.Savings
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.khorchika.app.ui.AccountsScreen
import com.khorchika.app.ui.ActivityScreen
import com.khorchika.app.ui.BudgetsScreen
import com.khorchika.app.ui.CategoriesScreen
import com.khorchika.app.ui.EditEntryScreen
import com.khorchika.app.ui.EditRuleScreen
import com.khorchika.app.ui.HomeScreen
import com.khorchika.app.ui.InsightsScreen
import com.khorchika.app.ui.KhorchikaTheme
import com.khorchika.app.ui.NavBar
import com.khorchika.app.ui.NavItem
import com.khorchika.app.ui.PaySheet
import com.khorchika.app.ui.SettingsScreen
import com.khorchika.app.ui.Settle
import com.khorchika.app.ui.ThemeMode
import com.khorchika.app.ui.ThemeReveal
import java.time.YearMonth

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openBill(intent)
    }

    private fun openBill(intent: Intent) {
        intent.getLongExtra(Reminders.EXTRA_RULE, 0).takeIf { it > 0 }?.let(vm::openBill)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) openBill(intent)
        setContent {
            val currency by vm.currency.collectAsStateWithLifecycle()
            val theme by vm.theme.collectAsStateWithLifecycle()
            val dark = when (theme ?: return@setContent) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            LaunchedEffect(dark) {
                val bars = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { dark }
                enableEdgeToEdge(bars, bars)
            }
            ThemeReveal(dark) { shown -> KhorchikaTheme(currency, shown) { AppNavigation(vm) } }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    HOME("home", "Home", Icons.Outlined.Home, Icons.Filled.Home),
    ACTIVITY("activity", "Activity", Icons.AutoMirrored.Outlined.ReceiptLong, Icons.AutoMirrored.Filled.ReceiptLong),
    INSIGHTS("insights", "Insights", Icons.Outlined.PieChart, Icons.Filled.PieChart),
    PLAN("plan", "Plan", Icons.Outlined.Savings, Icons.Filled.Savings),
    ACCOUNTS("accounts", "Accounts", Icons.Outlined.AccountBalanceWallet, Icons.Filled.AccountBalanceWallet),
}

private val navItems = Tab.entries.map { NavItem(it.label, it.icon, it.selectedIcon) }

private const val IN_MILLIS = 420
private const val OUT_MILLIS = 180

private fun NavBackStackEntry.tabIndex() = Tab.entries.indexOfFirst { it.route == destination.route }

/** New entries grow out of the "Add entry" button; the origin is where that button sits. */
private val addButton = TransformOrigin(0.82f, 0.96f)

/** Tabs slide towards the one tapped; forms open over the tabs, which sink back a little. */
private fun AnimatedContentTransitionScope<NavBackStackEntry>.enter(): EnterTransition {
    val from = initialState.tabIndex()
    val to = targetState.tabIndex()
    val fade = fadeIn(tween(IN_MILLIS, easing = Settle))
    return when {
        to >= 0 && from >= 0 -> fade + slideInHorizontally(tween(IN_MILLIS, easing = Settle)) { if (to > from) it / 5 else -it / 5 }
        to >= 0 -> fade + scaleIn(tween(IN_MILLIS, easing = Settle), 0.95f)
        targetState.isNewEntry() -> fade + scaleIn(tween(IN_MILLIS, easing = Settle), 0.55f, addButton)
        else -> fade + slideInHorizontally(tween(IN_MILLIS, easing = Settle)) { it / 3 }
    }
}

private fun AnimatedContentTransitionScope<NavBackStackEntry>.exit(): ExitTransition {
    val from = initialState.tabIndex()
    val to = targetState.tabIndex()
    val fade = fadeOut(tween(OUT_MILLIS))
    return when {
        to >= 0 && from >= 0 -> fade + slideOutHorizontally(tween(OUT_MILLIS)) { if (to > from) -it / 10 else it / 10 }
        from >= 0 -> fade + scaleOut(tween(OUT_MILLIS), 0.95f)
        initialState.isNewEntry() -> fade + scaleOut(tween(OUT_MILLIS), 0.7f, addButton)
        else -> fade + slideOutHorizontally(tween(OUT_MILLIS)) { it / 4 }
    }
}

private fun NavBackStackEntry.isNewEntry() = destination.route == "entry/{id}" && arguments?.getLong("id") == 0L

@Composable
private fun AppNavigation(vm: AppViewModel) {
    val nav = rememberNavController()
    val route = nav.currentBackStackEntryAsState().value?.destination?.route
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }
    LifecycleResumeEffect(Unit) {
        vm.refresh()
        onPauseOrDispose {}
    }
    val openTab = { tab: Tab ->
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val bills by vm.bills.collectAsStateWithLifecycle()
    val paying by vm.paying.collectAsStateWithLifecycle()
    val openRule = { id: Long -> nav.navigate("rule/$id") { launchSingleTop = true } }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        snackbarHost = { SnackbarHost(snackbar) },
        bottomBar = {
            val current = Tab.entries.indexOfFirst { it.route == route }
            // Stays on the tab a form was opened from while the bar slides away.
            var selected by remember { mutableIntStateOf(0) }
            if (current >= 0) selected = current
            AnimatedVisibility(
                visible = route == null || current >= 0,
                enter = expandVertically(tween(IN_MILLIS, easing = Settle)),
                exit = shrinkVertically(tween(OUT_MILLIS)),
            ) { NavBar(navItems, selected) { openTab(Tab.entries[it]) } }
        },
    ) { padding ->
        NavHost(
            nav,
            Tab.HOME.route,
            Modifier.padding(padding).consumeWindowInsets(padding),
            enterTransition = { enter() },
            exitTransition = { exit() },
            popEnterTransition = { enter() },
            popExitTransition = { exit() },
        ) {
            composable(Tab.HOME.route) {
                HomeScreen(
                    vm,
                    onAdd = { nav.navigate("entry/0") { launchSingleTop = true } },
                    onOpen = { nav.navigate("entry/$it") { launchSingleTop = true } },
                    onTransfer = { nav.navigate("transfer/$it") { launchSingleTop = true } },
                    onRule = openRule,
                    onPlan = { openTab(Tab.PLAN) },
                    onAccounts = { openTab(Tab.ACCOUNTS) },
                    onActivity = {
                        vm.showMonth(YearMonth.now())
                        openTab(Tab.ACTIVITY)
                    },
                    onInsights = { range ->
                        vm.setRange(range)
                        if (range == Range.MONTH) vm.showMonth(YearMonth.now())
                        openTab(Tab.INSIGHTS)
                    },
                    onSettings = { nav.navigate("settings") { launchSingleTop = true } },
                )
            }
            composable(Tab.ACTIVITY.route) {
                ActivityScreen(
                    vm,
                    onAdd = { nav.navigate("entry/0") { launchSingleTop = true } },
                    onOpen = { nav.navigate("entry/$it") { launchSingleTop = true } },
                    onTransfer = { nav.navigate("transfer/$it") { launchSingleTop = true } },
                )
            }
            composable(Tab.INSIGHTS.route) { InsightsScreen(vm) }
            composable(Tab.PLAN.route) { BudgetsScreen(vm) }
            composable(Tab.ACCOUNTS.route) { AccountsScreen(vm, onRule = openRule) }
            composable("settings") {
                SettingsScreen(vm, onBack = { nav.popBackStack("settings", inclusive = true) }, onCategories = { nav.navigate("categories") })
            }
            composable("categories") { CategoriesScreen(vm, onBack = { nav.popBackStack("categories", inclusive = true) }) }
            // Popping by route makes a double tap harmless.
            listOf("entry/{id}", "transfer/{id}", "rule/{id}").forEach { path ->
                composable(path, listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val id = entry.arguments!!.getLong("id")
                    val onDone: () -> Unit = { nav.popBackStack(path, inclusive = true) }
                    if (path.startsWith("rule")) EditRuleScreen(vm, id, onDone)
                    else EditEntryScreen(vm, id, isTransfer = path.startsWith("transfer"), onDone)
                }
            }
        }
    }

    // Opens over whichever screen is showing, as a reminder can be tapped at any time.
    // It is held on to while the sheet closes, because confirming takes it off the list.
    var bill by remember { mutableStateOf<DueBill?>(null) }
    if (bill?.item?.rule?.id != paying) bill = bills.find { it.item.rule.id == paying }
    bill?.let { PaySheet(vm, it) { vm.openBill(null) } }
}
