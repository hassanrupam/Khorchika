package com.khorchika.app.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.Upsert
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface KhorchikaDao {
    @Transaction
    @Query("SELECT * FROM entries WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay DESC, id DESC")
    fun entriesBetween(from: Long, to: Long): Flow<List<EntryWithCategory>>

    /** instr() rather than LIKE, so % and _ typed by the user are matched literally. */
    @Transaction
    @Query(
        """SELECT entries.* FROM entries JOIN categories ON categories.id = entries.categoryId
           WHERE instr(lower(entries.note), lower(:text)) > 0
              OR instr(lower(categories.name), lower(:text)) > 0
           ORDER BY epochDay DESC, entries.id DESC LIMIT 200""",
    )
    fun search(text: String): Flow<List<EntryWithCategory>>

    @Transaction
    @Query("SELECT * FROM entries ORDER BY epochDay, id")
    suspend fun allEntries(): List<EntryWithCategory>

    @Transaction
    @Query("SELECT * FROM entries ORDER BY epochDay DESC, id DESC LIMIT :count")
    fun latest(count: Int): Flow<List<EntryWithCategory>>

    @Query("SELECT * FROM entries WHERE id = :id")
    suspend fun entry(id: Long): Entry?

    @Upsert
    suspend fun save(entry: Entry)

    @Query("DELETE FROM entries WHERE id = :id")
    suspend fun deleteEntry(id: Long)

    @Query("SELECT * FROM categories ORDER BY id")
    fun categories(): Flow<List<Category>>

    @Upsert
    suspend fun save(category: Category)

    @Query(
        """SELECT (SELECT COUNT(*) FROM entries WHERE categoryId = :id)
                + (SELECT COUNT(*) FROM rules WHERE categoryId = :id)""",
    )
    suspend fun categoryUses(id: Long): Int

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: Long)

    /** Deletes the category only if no entry or recurring rule uses it; returns whether it did. */
    @Transaction
    suspend fun deleteCategoryIfUnused(id: Long): Boolean =
        (categoryUses(id) == 0).also { if (it) deleteCategory(id) }

    /** Accounts with their balance at the end of [today]; later-dated records are left out. */
    @Query(
        """SELECT a.*, a.openingBalance
             + COALESCE((SELECT SUM(CASE c.type WHEN 'INCOME' THEN e.amount ELSE -e.amount END)
                         FROM entries e JOIN categories c ON c.id = e.categoryId
                         WHERE e.accountId = a.id AND e.epochDay <= :today), 0)
             + COALESCE((SELECT SUM(amount) FROM transfers WHERE toAccountId = a.id AND epochDay <= :today), 0)
             - COALESCE((SELECT SUM(amount) FROM transfers WHERE fromAccountId = a.id AND epochDay <= :today), 0)
             AS balance
           FROM accounts a ORDER BY a.id""",
    )
    fun accounts(today: Long): Flow<List<AccountBalance>>

    /** Returns the new id, or -1 when an existing account was updated. */
    @Upsert
    suspend fun save(account: Account): Long

    @Query(
        """SELECT (SELECT COUNT(*) FROM entries WHERE accountId = :id)
                + (SELECT COUNT(*) FROM transfers WHERE fromAccountId = :id OR toAccountId = :id)
                + (SELECT COUNT(*) FROM rules WHERE accountId = :id OR toAccountId = :id)""",
    )
    suspend fun accountUses(id: Long): Int

    @Query("DELETE FROM accounts WHERE id = :id")
    suspend fun deleteAccount(id: Long)

    @Transaction
    suspend fun deleteAccountIfUnused(id: Long): Boolean =
        (accountUses(id) == 0).also { if (it) deleteAccount(id) }

    @Query("SELECT accountId FROM entries ORDER BY id DESC LIMIT 1")
    suspend fun lastUsedAccount(): Long?

    @Transaction
    @Query("SELECT * FROM transfers WHERE epochDay BETWEEN :from AND :to ORDER BY epochDay DESC, id DESC")
    fun transfersBetween(from: Long, to: Long): Flow<List<TransferWithAccounts>>

    @Transaction
    @Query("SELECT * FROM transfers ORDER BY epochDay, id")
    suspend fun allTransfers(): List<TransferWithAccounts>

    @Query("SELECT * FROM transfers WHERE id = :id")
    suspend fun transfer(id: Long): Transfer?

    @Upsert
    suspend fun save(transfer: Transfer)

    @Query("DELETE FROM transfers WHERE id = :id")
    suspend fun deleteTransfer(id: Long)

    @Transaction
    @Query("SELECT * FROM rules ORDER BY active DESC, nextDay, id")
    fun rules(): Flow<List<RuleWithDetails>>

    @Query("SELECT * FROM rules WHERE id = :id")
    suspend fun rule(id: Long): RecurringRule?

    @Query("SELECT * FROM rules WHERE active = 1 AND confirm = 0 AND nextDay <= :today")
    suspend fun dueRules(today: Long): List<RecurringRule>

    @Upsert
    suspend fun save(rule: RecurringRule)

    @Query("DELETE FROM rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query(
        """SELECT e.epochDay, e.amount, e.categoryId, c.type = 'INCOME' AS income, e.ruleId IS NOT NULL AS recurring
           FROM entries e JOIN categories c ON c.id = e.categoryId ORDER BY e.epochDay""",
    )
    fun facts(): Flow<List<Fact>>

    @Transaction
    suspend fun record(rule: RecurringRule, day: Long) {
        if (rule.kind == RuleKind.TRANSFER) {
            save(Transfer(0, rule.amount, rule.accountId, rule.toAccountId!!, rule.name, day, rule.id))
        } else {
            save(Entry(0, rule.amount, rule.categoryId!!, rule.name, day, rule.accountId, rule.id))
        }
    }

    /**
     * Records everything due up to [today], including dates missed while the app was closed.
     * Each rule moves forward in the same transaction, so nothing is ever added twice.
     */
    @Transaction
    suspend fun postDue(today: Long): Int {
        var count = 0
        dueRules(today).forEach { rule ->
            val days = rule.occurrencesUntil(today)
            days.forEach { record(rule, it) }
            count += days.size
            save(rule.movedPast(days.lastOrNull()))
        }
        return count
    }

    /**
     * Records the payment the user confirmed for the date [openDay], with what was really paid.
     * Returns false when that date was already settled, so a double tap can't pay twice.
     */
    @Transaction
    suspend fun pay(ruleId: Long, openDay: Long, amount: Long, accountId: Long, paidOn: Long): Boolean {
        val rule = rule(ruleId)?.takeIf { it.nextDay == openDay && !it.isFinished } ?: return false
        record(rule.copy(amount = amount, accountId = accountId), paidOn)
        save(rule.movedPast(openDay))
        return true
    }
}

@Database(
    entities = [Category::class, Entry::class, Account::class, Transfer::class, RecurringRule::class],
    version = 4,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): KhorchikaDao

    companion object {
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "khorchika.db")
                .addCallback(Seed)
                .addMigrations(AddAccounts, AddBills, AddEssentials)
                .build()
    }

    /** Version 3: MFS providers, and expenses that wait to be confirmed instead of being recorded unseen. */
    private object AddBills : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `accounts` ADD COLUMN `provider` TEXT")
            db.execSQL("ALTER TABLE `rules` ADD COLUMN `confirm` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE `rules` ADD COLUMN `windowDays` INTEGER NOT NULL DEFAULT 0")
            db.execSQL("UPDATE rules SET confirm = 1 WHERE kind = 'EXPENSE'")
            Provider.entries.forEach {
                db.execSQL(
                    "UPDATE accounts SET provider = ? WHERE kind = 'MOBILE' AND lower(trim(name)) = lower(?)",
                    arrayOf(it.name, it.label),
                )
            }
            defaultCategories.filter { it.name == "Electricity" || it.name == "House help" }.forEach {
                db.execSQL(
                    "INSERT INTO categories (name, emoji, type) SELECT ?, ?, ? " +
                        "WHERE NOT EXISTS (SELECT 1 FROM categories WHERE lower(name) = lower(?))",
                    arrayOf(it.name, it.emoji, it.type.name, it.name),
                )
            }
        }
    }

    /** Version 4: which categories are needs, so saving ideas leave them alone. */
    private object AddEssentials : Migration(3, 4) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE `categories` ADD COLUMN `essential` INTEGER NOT NULL DEFAULT 0")
            db.execSQL(markEssentials)
        }
    }

    private object Seed : Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            defaultCategories.forEach {
                db.execSQL(
                    "INSERT INTO categories (name, emoji, type) VALUES (?, ?, ?)",
                    arrayOf(it.name, it.emoji, it.type.name),
                )
            }
            db.execSQL(markEssentials)
            seedAccounts(db)
            defaultAccounts.forEach {
                db.execSQL("UPDATE accounts SET provider = ? WHERE name = ?", arrayOf(it.provider?.name, it.name))
            }
        }
    }

    /** Version 2: accounts, transfers, recurring rules and weekly budgets. Old entries move to Cash. */
    private object AddAccounts : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            listOf(
                "ALTER TABLE `categories` ADD COLUMN `weeklyBudget` INTEGER",
                "CREATE TABLE `accounts` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, `openingBalance` INTEGER NOT NULL)",
                "CREATE TABLE `rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, " +
                    "`kind` TEXT NOT NULL, `amount` INTEGER NOT NULL, `categoryId` INTEGER, `accountId` INTEGER NOT NULL, " +
                    "`toAccountId` INTEGER, `frequency` TEXT NOT NULL, `anchorDay` INTEGER NOT NULL, " +
                    "`nextDay` INTEGER NOT NULL, `endDay` INTEGER, `active` INTEGER NOT NULL, " +
                    foreignKey("categoryId", "categories", "RESTRICT") + ", " +
                    foreignKey("accountId", "accounts", "RESTRICT") + ", " +
                    foreignKey("toAccountId", "accounts", "RESTRICT") + ")",
                "CREATE TABLE `transfers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amount` INTEGER NOT NULL, " +
                    "`fromAccountId` INTEGER NOT NULL, `toAccountId` INTEGER NOT NULL, `note` TEXT NOT NULL, " +
                    "`epochDay` INTEGER NOT NULL, `ruleId` INTEGER, " +
                    foreignKey("fromAccountId", "accounts", "RESTRICT") + ", " +
                    foreignKey("toAccountId", "accounts", "RESTRICT") + ", " +
                    foreignKey("ruleId", "rules", "SET NULL") + ")",
                // SQLite can't add a required foreign key to a table in place, so entries is rebuilt.
                "CREATE TABLE `entries_new` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `amount` INTEGER NOT NULL, " +
                    "`categoryId` INTEGER NOT NULL, `note` TEXT NOT NULL, `epochDay` INTEGER NOT NULL, " +
                    "`accountId` INTEGER NOT NULL, `ruleId` INTEGER, " +
                    foreignKey("categoryId", "categories", "RESTRICT") + ", " +
                    foreignKey("accountId", "accounts", "RESTRICT") + ", " +
                    foreignKey("ruleId", "rules", "SET NULL") + ")",
            ).forEach(db::execSQL)
            seedAccounts(db)
            db.execSQL(
                "INSERT INTO entries_new (id, amount, categoryId, note, epochDay, accountId) " +
                    "SELECT id, amount, categoryId, note, epochDay, (SELECT MIN(id) FROM accounts) FROM entries",
            )
            db.execSQL("DROP TABLE entries")
            db.execSQL("ALTER TABLE entries_new RENAME TO entries")
            mapOf(
                "entries" to listOf("categoryId", "epochDay", "accountId", "ruleId"),
                "transfers" to listOf("fromAccountId", "toAccountId", "epochDay", "ruleId"),
                "rules" to listOf("categoryId", "accountId", "toAccountId"),
            ).forEach { (table, columns) ->
                columns.forEach { db.execSQL("CREATE INDEX `index_${table}_$it` ON `$table` (`$it`)") }
            }
        }

        private fun foreignKey(column: String, table: String, onDelete: String) =
            "FOREIGN KEY(`$column`) REFERENCES `$table`(`id`) ON UPDATE NO ACTION ON DELETE $onDelete"
    }
}

private fun seedAccounts(db: SupportSQLiteDatabase) = defaultAccounts.forEach {
    db.execSQL("INSERT INTO accounts (name, kind, openingBalance) VALUES (?, ?, 0)", arrayOf(it.name, it.kind.name))
}
