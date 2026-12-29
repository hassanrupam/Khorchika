package com.khorchika.app

import android.app.Application
import android.app.UiModeManager
import android.net.Uri
import android.os.Build
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.khorchika.app.data.Account
import com.khorchika.app.data.AccountBalance
import com.khorchika.app.data.Category
import com.khorchika.app.data.Entry
import com.khorchika.app.data.EntryWithCategory
import com.khorchika.app.data.RecurringRule
import com.khorchika.app.data.RuleKind
import com.khorchika.app.data.RuleWithDetails
import com.khorchika.app.data.Transfer
import com.khorchika.app.data.TransferWithAccounts
import com.khorchika.app.ui.ThemeMode
import java.io.IOException
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the month-based screens show; [entries] is null until the first load finishes. */
data class MonthState(
    val month: YearMonth,
    val entries: List<EntryWithCategory>? = null,
    val transfers: List<TransferWithAccounts> = emptyList(),
)

/** [spent] is by category id; [status] is null when nothing has a budget. */
data class BudgetState(
    val period: BudgetPeriod,
    val span: DateSpan,
    val spent: Map<Long, Long>,
    val status: BudgetStatus?,
)

/** What Home shows: the running month, and everything drawn from it and from all time. */
data class Dashboard(val month: Insights, val overview: Overview)

@OptIn(ExperimentalCoroutinesApi::class)
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = (app as KhorchikaApp).database.dao()
    private val settings = app.settings
    private val periodKey = stringPreferencesKey("budgetPeriod")

    private val themeKey = stringPreferencesKey("theme")
    private val goalKey = longPreferencesKey("savingGoal")
    private val setupHiddenKey = booleanPreferencesKey("setupHidden")

    private val _today = MutableStateFlow(LocalDate.now())
    val today: StateFlow<LocalDate> = _today
    private val month = MutableStateFlow(YearMonth.now())
    private val messageChannel = Channel<String>(Channel.BUFFERED)
    val messages = messageChannel.receiveAsFlow()

    val monthState: StateFlow<MonthState> = month.flatMapLatest { m ->
        val first = m.atDay(1).toEpochDay()
        val last = m.atEndOfMonth().toEpochDay()
        combine(dao.entriesBetween(first, last), dao.transfersBetween(first, last)) { entries, transfers ->
            MonthState(m, entries, transfers)
        }
    }.state(MonthState(month.value))

    /** Kept loaded, so forms open with their categories already in place. */
    val categories: StateFlow<List<Category>> =
        dao.categories().stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val currency: StateFlow<Currency> = settings.data.map { it.currency }.state(Currency.BDT)

    val accounts: StateFlow<List<AccountBalance>> =
        today.flatMapLatest { dao.accounts(it.toEpochDay()) }.state(emptyList())

    /** Null until loaded, so screens don't briefly claim that nothing is set up. */
    val rules: StateFlow<List<RuleWithDetails>?> = dao.rules().state(null)

    /** Payments waiting for the user to confirm them. */
    val bills: StateFlow<List<DueBill>> = today.flatMapLatest { day ->
        combine(dao.rules(), dao.accounts(day.toEpochDay())) { rules, accounts ->
            dueBills(rules, accounts.associate { it.account.id to it.balance }, day)
        }
    }.state(emptyList())

    /** The rule whose payment is being confirmed; set by tapping a bill or its reminder. */
    private val _paying = MutableStateFlow<Long?>(null)
    val paying: StateFlow<Long?> = _paying
    fun openBill(ruleId: Long?) { _paying.value = ruleId }

    private val _range = MutableStateFlow(Range.MONTH)
    val range: StateFlow<Range> = _range
    private val _year = MutableStateFlow(LocalDate.now().year)
    val year: StateFlow<Int> = _year
    fun setRange(value: Range) { _range.value = value }
    fun showYear(value: Int) { _year.value = value }

    /** What the insights screen shows, for whichever month or year is chosen. */
    val insights: StateFlow<Insights?> = combine(_range, month, _year) { range, month, year ->
        range to if (range == Range.MONTH) month.atDay(1) else LocalDate.of(year, 1, 1)
    }.flatMapLatest { (range, date) -> insightsFor(range, date) }.state(null)

    /** What the user wants to keep each month; null when not set. */
    private val goal: Flow<Long?> = settings.data.map { it[goalKey] }.distinctUntilChanged()
    fun setGoal(value: Long?) = launch { settings.edit { if (value == null) it.remove(goalKey) else it[goalKey] = value } }

    val dashboard: StateFlow<Dashboard?> = today.flatMapLatest { day ->
        val span = Range.MONTH.spanOf(day)
        val saving = combine(goal, currency, dao.transfersBetween(span.start.toEpochDay(), day.toEpochDay())) { goal, currency, transfers ->
            // Money taken back out of savings doesn't count as saved.
            val moved = transfers.sumOf {
                when {
                    it.to.kind.isSavings == it.from.kind.isSavings -> 0L
                    it.to.kind.isSavings -> it.transfer.amount
                    else -> -it.transfer.amount
                }
            }
            Triple(goal, currency, moved)
        }
        combine(dao.facts(), dao.categories(), dao.rules(), dao.accounts(day.toEpochDay()), saving) { facts, categories, details, accounts, (goal, currency, moved) ->
            val rules = details.map { it.rule }
            val month = insights(Range.MONTH, day, facts, categories, rules, accounts.sumOf { it.balance }, day)
            val names = details.associate { it.rule.id to it.title }
            Dashboard(month, overview(month, facts, rules, names, categories, accounts, goal, moved, currency, day))
        }
    }.flowOn(Dispatchers.Default).state(null)

    val latest: StateFlow<List<EntryWithCategory>> = dao.latest(4).state(emptyList())

    private fun insightsFor(range: Range, date: LocalDate): Flow<Insights> = today.flatMapLatest { day ->
        combine(dao.facts(), dao.categories(), dao.rules(), dao.accounts(day.toEpochDay())) { facts, categories, rules, accounts ->
            insights(range, date, facts, categories, rules.map { it.rule }, accounts.sumOf { it.balance }, day)
        }
    }.flowOn(Dispatchers.Default)

    /** Null until loaded. */
    val setupHidden: StateFlow<Boolean?> = settings.data.map { it[setupHiddenKey] ?: false }.state(null)

    private val period: Flow<BudgetPeriod> = settings.data.map { prefs ->
        BudgetPeriod.entries.find { it.name == prefs[periodKey] } ?: BudgetPeriod.MONTH
    }.distinctUntilChanged()

    /** The running week or month, for the dashboard. */
    val currentBudget: StateFlow<BudgetState?> = combine(today, period, ::Pair)
        .flatMapLatest { (day, period) -> budgetState(period, day, day) }.state(null)

    /** The week or month being looked at on the budgets screen. */
    private val week = MutableStateFlow(LocalDate.now())
    val shownBudget: StateFlow<BudgetState?> = combine(today, period, month, week) { day, period, month, week ->
        Triple(period, if (period == BudgetPeriod.WEEK) week else month.atDay(1), day)
    }.flatMapLatest { (period, date, day) -> budgetState(period, date, day) }.state(null)

    private fun budgetState(period: BudgetPeriod, date: LocalDate, today: LocalDate): Flow<BudgetState> {
        val span = period.spanOf(date)
        return combine(
            dao.entriesBetween(span.start.toEpochDay(), span.end.toEpochDay()),
            dao.categories(),
            dao.rules(),
        ) { entries, categories, rules ->
            BudgetState(
                period,
                span,
                entries.expenseByCategory().associate { it.category.id to it.amount },
                budgetStatus(categories, period, span, entries, rules.map { it.rule }, today),
            )
        }
    }

    /** Null until loaded, so the app never starts in the wrong theme. */
    val theme: StateFlow<ThemeMode?> = settings.data.map { prefs ->
        ThemeMode.entries.find { it.name == prefs[themeKey] } ?: ThemeMode.SYSTEM
    }.state(null)

    init {
        launch { theme.filterNotNull().collect(::syncNightMode) }
        Reminders.schedule(app)
        // Dropping the initial empty list, which would take down reminders that are still valid.
        launch { bills.drop(1).collect { Reminders.keepOnly(app, it) } }
    }

    private val query = MutableStateFlow("")
    val searchResults: StateFlow<List<EntryWithCategory>> = query.flatMapLatest { text ->
        if (text.isBlank()) flowOf(emptyList()) else dao.search(text.trim())
    }.state(emptyList())

    fun search(text: String) { query.value = text }
    fun showMonth(value: YearMonth) { month.value = value }

    fun showWeek(date: LocalDate) { week.value = date }

    /** Called whenever the app comes to the front: notices a new day and records what fell due. */
    fun refresh() {
        _today.value = LocalDate.now()
        launch { postDue() }
    }

    private suspend fun postDue() {
        val count = dao.postDue(LocalDate.now().toEpochDay())
        if (count > 0) messageChannel.send("$count recurring ${if (count == 1) "item" else "items"} added")
    }

    fun hideSetup() = launch { settings.edit { it[setupHiddenKey] = true } }
    fun setPeriod(value: BudgetPeriod) = launch { settings.edit { it[periodKey] = value.name } }

    suspend fun budgetSuggestions(period: BudgetPeriod): List<Pair<Category, Long>> {
        val now = YearMonth.now()
        val history = dao.entriesBetween(
            now.minusMonths(HISTORY_MONTHS.toLong()).atDay(1).toEpochDay(),
            now.atDay(1).toEpochDay() - 1,
        ).first()
        return suggestBudgets(dao.categories().first(), period, history, dao.rules().first().map { it.rule }, now)
    }

    fun saveBudgets(period: BudgetPeriod, budgets: List<Pair<Category, Long>>) = launch {
        budgets.forEach { (category, amount) -> dao.save(category.withBudget(period, amount)) }
    }

    suspend fun defaultAccount(): Long? = dao.lastUsedAccount()
    fun save(account: Account, onSaved: (Long) -> Unit = {}) = launch {
        val newId = dao.save(account)
        onSaved(if (account.id == 0L) newId else account.id)
    }
    fun deleteAccount(account: Account) = launch {
        messageChannel.send(
            if (dao.deleteAccountIfUnused(account.id)) "${account.name} deleted"
            else "${account.name} has entries or recurring items, so it can't be deleted",
        )
    }

    suspend fun transfer(id: Long): Transfer? = dao.transfer(id)
    fun save(transfer: Transfer) = launch { dao.save(transfer) }
    fun deleteTransfer(id: Long) = launch { dao.deleteTransfer(id) }

    suspend fun rule(id: Long): RecurringRule? = dao.rule(id)
    fun save(rule: RecurringRule) = launch { dao.save(rule); postDue() }
    fun pay(bill: DueBill, amount: Long, accountId: Long, paidOn: Long) = launch {
        val rule = bill.item.rule
        if (dao.pay(rule.id, rule.nextDay, amount, accountId, paidOn)) {
            messageChannel.send("${bill.item.title} marked as ${if (rule.kind == RuleKind.TRANSFER) "saved" else "paid"}")
        }
    }
    fun deleteRule(id: Long) = launch { dao.deleteRule(id) }

    /**
     * Dates that passed while a rule was paused are skipped, not caught up. Bills to confirm keep
     * theirs, as only confirming may clear them.
     */
    fun setActive(rule: RecurringRule, active: Boolean) = launch {
        val yesterday = LocalDate.now().toEpochDay() - 1
        val next = if (active && !rule.confirm && rule.nextDay <= yesterday) rule.frequency.nextAfter(rule.anchorDay, yesterday) else rule.nextDay
        val changed = rule.copy(nextDay = next)
        dao.save(changed.copy(active = active && !changed.isFinished))
        postDue()
    }

    fun setTheme(value: ThemeMode) = launch { settings.edit { it[themeKey] = value.name } }

    /**
     * Tells Android too, so the launch screen matches. Android keeps its copy even when the app's
     * data is cleared, so it is brought in line at every start and not only on a change.
     */
    private fun syncNightMode(value: ThemeMode) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        getApplication<Application>().getSystemService(UiModeManager::class.java).setApplicationNightMode(
            when (value) {
                ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
            },
        )
    }

    fun setCurrency(value: Currency) = launch { settings.edit { it[currencyKey] = value.name } }

    suspend fun entry(id: Long): Entry? = dao.entry(id)
    fun save(entry: Entry) = launch { dao.save(entry) }
    fun deleteEntry(id: Long) = launch { dao.deleteEntry(id) }

    fun save(category: Category) = launch { dao.save(category) }
    fun deleteCategory(category: Category) = launch {
        messageChannel.send(
            if (dao.deleteCategoryIfUnused(category.id)) "${category.name} deleted"
            else "${category.name} is used by entries or recurring items, so it can't be deleted",
        )
    }

    fun exportCsv(uri: Uri) = launch {
        val message = try {
            val entries = dao.allEntries()
            val transfers = dao.allTransfers()
            val count = entries.size + transfers.size
            withContext(Dispatchers.IO) {
                val stream = getApplication<Application>().contentResolver.openOutputStream(uri, "wt")
                    ?: throw IOException("Could not open file")
                // The byte-order mark makes Excel read Bangla text as UTF-8.
                stream.bufferedWriter().use { it.write("\uFEFF" + toCsv(entries, transfers)) }
            }
            "Exported $count ${if (count == 1) "entry" else "entries"}"
        } catch (e: IOException) {
            "Export failed: ${e.message}"
        } catch (e: SecurityException) {
            "Export failed: no permission to write there"
        }
        messageChannel.send(message)
    }

    private fun launch(block: suspend () -> Unit) { viewModelScope.launch { block() } }

    private fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)
}
