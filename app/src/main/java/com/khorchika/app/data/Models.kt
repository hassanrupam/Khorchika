package com.khorchika.app.data

import androidx.annotation.DrawableRes
import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.khorchika.app.R
import java.time.LocalDate

enum class TxType { EXPENSE, INCOME }

@Entity(tableName = "categories")
data class Category(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val emoji: String,
    val type: TxType,
    /** Monthly limit in minor units (paisa/cents); null means no budget. */
    val monthlyBudget: Long? = null,
    /** Limit used when budgeting by week; kept apart so switching period never loses an amount. */
    val weeklyBudget: Long? = null,
    /** Needs such as rent and medicine; the app never suggests cutting back on these. */
    @ColumnInfo(defaultValue = "0") val essential: Boolean = false,
)

/** Money in savings kinds is still the user's, but is not counted as available to spend. */
enum class AccountKind(val label: String, val emoji: String, val isSavings: Boolean = false) {
    CASH("Cash", "💵"),
    BANK("Bank", "🏦"),
    MOBILE("MFS", "📲"),
    DPS("DPS", "🐖", isSavings = true),
    INVESTMENT("Investment", "📈", isSavings = true),
}

/** Mobile financial services in Bangladesh. [logo] is null where no official one was available. */
enum class Provider(val label: String, @DrawableRes val logo: Int?) {
    BKASH("bKash", R.drawable.mfs_bkash),
    NAGAD("Nagad", R.drawable.mfs_nagad),
    ROCKET("Rocket", R.drawable.mfs_rocket),
    UPAY("Upay", R.drawable.mfs_upay),
    CELLFIN("CellFin", R.drawable.mfs_cellfin),
    MCASH("mCash", R.drawable.mfs_mcash),
    TELECASH("TeleCash", R.drawable.mfs_telecash),
    OK_WALLET("OK Wallet", R.drawable.mfs_okwallet),
    TAP("tap", null),
}

@Entity(tableName = "accounts")
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: AccountKind,
    /** Balance before anything recorded in the app, in minor units. */
    val openingBalance: Long = 0,
    /** Only for [AccountKind.MOBILE]; null when it is none of the known ones. */
    val provider: Provider? = null,
)

data class AccountBalance(@Embedded val account: Account, val balance: Long)

/** Whether an entry is income or expense comes from its category, so the two can never disagree. */
@Entity(
    tableName = "entries",
    foreignKeys = [
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RecurringRule::class,
            parentColumns = ["id"],
            childColumns = ["ruleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("categoryId"), Index("epochDay"), Index("accountId"), Index("ruleId")],
)
data class Entry(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** Always positive, in minor units (paisa/cents). */
    val amount: Long,
    val categoryId: Long,
    val note: String,
    val epochDay: Long,
    val accountId: Long,
    /** The recurring rule that added this, if any. */
    val ruleId: Long? = null,
)

data class EntryWithCategory(
    @Embedded val entry: Entry,
    @Relation(parentColumn = "categoryId", entityColumn = "id") val category: Category,
    @Relation(parentColumn = "accountId", entityColumn = "id") val account: Account,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(entry.epochDay)
    val isExpense: Boolean get() = category.type == TxType.EXPENSE
}

/** Money moved between the user's own accounts, such as a DPS deposit; neither income nor spending. */
@Entity(
    tableName = "transfers",
    foreignKeys = [
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["fromAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = RecurringRule::class,
            parentColumns = ["id"],
            childColumns = ["ruleId"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index("fromAccountId"), Index("toAccountId"), Index("epochDay"), Index("ruleId")],
)
data class Transfer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val amount: Long,
    val fromAccountId: Long,
    val toAccountId: Long,
    val note: String,
    val epochDay: Long,
    val ruleId: Long? = null,
)

data class TransferWithAccounts(
    @Embedded val transfer: Transfer,
    @Relation(parentColumn = "fromAccountId", entityColumn = "id") val from: Account,
    @Relation(parentColumn = "toAccountId", entityColumn = "id") val to: Account,
) {
    val date: LocalDate get() = LocalDate.ofEpochDay(transfer.epochDay)
}

enum class RuleKind(val label: String) { INCOME("Income"), EXPENSE("Expense"), TRANSFER("Saving") }

/** Something that repeats: income and expenses have a category, transfers have a destination account. */
@Entity(
    tableName = "rules",
    foreignKeys = [
        ForeignKey(
            entity = Category::class,
            parentColumns = ["id"],
            childColumns = ["categoryId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["accountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
        ForeignKey(
            entity = Account::class,
            parentColumns = ["id"],
            childColumns = ["toAccountId"],
            onDelete = ForeignKey.RESTRICT,
        ),
    ],
    indices = [Index("categoryId"), Index("accountId"), Index("toAccountId")],
)
data class RecurringRule(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val kind: RuleKind,
    val amount: Long,
    val categoryId: Long?,
    /** Receives income; pays expenses and transfers. */
    val accountId: Long,
    val toAccountId: Long?,
    val frequency: Frequency,
    /** The date the schedule is counted from. */
    val anchorDay: Long,
    /** The next date not yet added to the books. */
    val nextDay: Long,
    /** Last possible date, for example when a DPS matures. */
    val endDay: Long? = null,
    val active: Boolean = true,
    /** Nothing is recorded until the user confirms it; until then it is due, however late. */
    val confirm: Boolean = false,
    /** For [confirm]: how many days after [nextDay] it can still be paid on time. */
    val windowDays: Int = 0,
) {
    val isFinished: Boolean get() = endDay != null && nextDay > endDay
}

data class RuleWithDetails(
    @Embedded val rule: RecurringRule,
    @Relation(parentColumn = "categoryId", entityColumn = "id") val category: Category?,
    @Relation(parentColumn = "accountId", entityColumn = "id") val account: Account,
    @Relation(parentColumn = "toAccountId", entityColumn = "id") val toAccount: Account?,
) {
    val title: String get() = rule.name.ifEmpty { category?.name ?: toAccount?.name.orEmpty() }
    val emoji: String get() = category?.emoji ?: toAccount?.kind?.emoji.orEmpty()
}

/** The first one also receives entries recorded before accounts existed. */
val defaultAccounts = listOf(
    Account(name = "Cash", kind = AccountKind.CASH),
    Account(name = "Bank", kind = AccountKind.BANK),
    Account(name = "bKash", kind = AccountKind.MOBILE, provider = Provider.BKASH),
    Account(name = "Nagad", kind = AccountKind.MOBILE, provider = Provider.NAGAD),
)

val defaultCategories = listOf(
    Category(name = "Food", emoji = "🍛", type = TxType.EXPENSE),
    Category(name = "Groceries", emoji = "🛒", type = TxType.EXPENSE),
    Category(name = "Transport", emoji = "🛺", type = TxType.EXPENSE),
    Category(name = "Rent", emoji = "🏠", type = TxType.EXPENSE),
    Category(name = "Bills", emoji = "💡", type = TxType.EXPENSE),
    Category(name = "Electricity", emoji = "⚡", type = TxType.EXPENSE),
    Category(name = "House help", emoji = "🧹", type = TxType.EXPENSE),
    Category(name = "Mobile & internet", emoji = "📱", type = TxType.EXPENSE),
    Category(name = "Health", emoji = "💊", type = TxType.EXPENSE),
    Category(name = "Education", emoji = "📚", type = TxType.EXPENSE),
    Category(name = "Shopping", emoji = "🛍️", type = TxType.EXPENSE),
    Category(name = "Entertainment", emoji = "🎬", type = TxType.EXPENSE),
    Category(name = "Family", emoji = "👪", type = TxType.EXPENSE),
    Category(name = "Other", emoji = "📦", type = TxType.EXPENSE),
    Category(name = "Salary", emoji = "💼", type = TxType.INCOME),
    Category(name = "Business", emoji = "🏪", type = TxType.INCOME),
    Category(name = "Gift", emoji = "🎁", type = TxType.INCOME),
    Category(name = "Other income", emoji = "💰", type = TxType.INCOME),
)

private val essentialNames =
    setOf("Rent", "Bills", "Electricity", "House help", "Mobile & internet", "Health", "Education", "Family")

/** Marks the needs among the default categories; the user can change any of them. */
val markEssentials = "UPDATE categories SET essential = 1 WHERE type = 'EXPENSE' AND name IN (" +
    essentialNames.joinToString { "'$it'" } + ")"

/** The parts of an entry that charts and trends need, light enough to load for every year at once. */
data class Fact(val epochDay: Long, val amount: Long, val categoryId: Long, val income: Boolean, val recurring: Boolean)
