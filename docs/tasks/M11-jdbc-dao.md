# M11 — `JdbcAccountDAO`: PayVault Runs on MySQL

**Phase 3 · Week 3 · ~2 days · Unit 11 (part 2)**

## Goal
In M6, D8 made a promise: *"switching to MySQL is a new `JdbcAccountDAO` and one line in `Main`."* M11 keeps it.

You write **`JdbcAccountDAO implements AccountDAO`**, the same two methods as `FileAccountDAO` (`loadAll`, `saveAll`), but with SQL instead of serialization. Then `Main` picks MySQL when `db.properties` exists, and the file otherwise. **Nothing in `WalletService`, `AuthService` or `ConsoleApp`'s business logic changes.** Login, deposits, transfers, the PIN lock and the logs all simply run on the database.

Along the way you'll learn the JDBC topics most likely to come up in the EST:
- `PreparedStatement` for every query, and **why**: you'll perform a real **SQL injection** on a `Statement` and watch a `PreparedStatement` stop it
- turning `ResultSet` rows into objects, and objects back into rows
- using `executeUpdate`'s **return value** (update, or insert if nothing was updated)
- a **batch** of inserts
- a first **transaction**: `setAutoCommit(false)` → `commit()`, or `rollback()` if anything fails
- wrapping `SQLException` in `DataAccessException` (exception chaining)

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| `Statement`, `executeQuery` / `executeUpdate` / `execute` | U11 JDBC | 29–31 |
| `PreparedStatement`, `?` placeholders, `setString` / `setBigDecimal` | U11 | 32–34, 38–40 |
| `Statement` vs `PreparedStatement` vs `CallableStatement` (comparison table) | U11 | 41 |
| `ResultSet` basics | U11 | 42–44 |
| A complete CRUD example | U11 | 51–53 |
| Transactions, auto-commit, `commit` / `rollback` (preview of M12) | U11 | 54–57 |
| The DAO pattern | U11 | 64–77 |
| SQL injection | Not in the slides by name. When user input is **glued into** SQL text, the input can change the SQL itself. A `PreparedStatement` sends the SQL and the values **separately**, so a value can never become SQL. | — |
| `addBatch` / `executeBatch` | Not in the slides. Collects many executions of the same `PreparedStatement` and sends them to the database together: fewer round trips. | — |
| `setObject(i, LocalDateTime)` / `getObject("col", LocalDateTime.class)` | Not in the slides. JDBC 4.2 maps `DATETIME` columns directly to `LocalDateTime`. | — |
| `record` | Not in the slides (seen in M8). `AccountData` below is a record. | — |
| `@FunctionalInterface` + method reference `DBConnection::getConnection` | Not in the slides by name. An interface with one method can be implemented by a lambda or a method reference, like `Comparator` in M4. | — |

## Step 0: a test database (one time, as root, in Workbench)
`DemoChecks` must **never** touch your real `payvault` data: `saveAll` replaces whatever is in the tables. So the checks get their own database, `payvault_test`, which they **rebuild from `sql/schema.sql` + `sql/seed.sql` on every run**. For that, `payvault` needs full rights there (only there):
```sql
CREATE DATABASE IF NOT EXISTS payvault_test CHARACTER SET utf8mb4;
GRANT ALL PRIVILEGES ON payvault_test.* TO 'payvault'@'localhost';
```
Then add one line to **both** `db.properties` and `db.properties.example`:
```
db.test.url=jdbc:mysql://localhost:3306/payvault_test
```

## Files

| File | Package | Change |
|---|---|---|
| `AccountData.java` | `model` | **new** `record`: everything needed to rebuild an account from storage |
| `Account.java`, `SavingsAccount.java`, `CurrentAccount.java` | `model` | a constructor that **restores** an account from `AccountData`; `getFailedPinAttempts()` |
| `Transaction.java` | `model` | `static Transaction restore(...)`, to rebuild one with its saved id and time |
| `ConnectionFactory.java` | `dao` | **new** functional interface: `Connection open() throws SQLException` |
| `JdbcAccountDAO.java` | `dao` | **new**: `AccountDAO` on MySQL |
| `DBConnection.java` | `util` | `getTestConnection()` and `hasTestDatabase()` |
| `Main.java` | — | chooses MySQL or the file: **the one line** |
| `ConsoleApp.java` | `ui` | Backup/Restore only for file storage |
| `DemoChecks.java` | — | add `runM11Checks()` |

## Requirements

### 1. Rebuilding objects from storage (`model`)
Until now, accounts were only ever **created new** (validate the opening balance, record "Opening Balance") or **deserialized** (no constructor runs at all). The database needs a third way: rebuild an account **exactly as stored**, with no validation and no new transactions. A Current account at −4000.00 must load as −4000.00.
- **`record AccountData(String accountNo, String holderName, BigDecimal balance, String pinHash, boolean frozen, boolean locked, int failedPinAttempts, List<Transaction> history)`**
- **`Account`**: `protected Account(AccountData data)`, which copies every field (balance with `setScale(2)`), and `history.addAll(data.history())`. It records **nothing** and validates **nothing**. `protected`: only subclasses may use it.
- **`SavingsAccount(AccountData data)`** and **`CurrentAccount(AccountData data)`**: `super(data)`.
- **`Account.getFailedPinAttempts()`**: the DAO has to save it (D7: the counter must survive).
- **`Transaction`**: a second **private** constructor taking all six values, and `public static Transaction restore(long id, TransactionType type, BigDecimal amount, String counterparty, String note, LocalDateTime timeStamp)`. It does **not** touch `nextId`: `WalletService` still calls `continueIdsAfter(highest)` after loading (M7), which now continues after the database's highest id.

### 2. `ConnectionFactory` (`dao`)
```java
@FunctionalInterface
public interface ConnectionFactory
{
    Connection open() throws SQLException;
}
```
It lets the DAO be given **where** to connect: `DBConnection::getConnection` for the app, `DBConnection::getTestConnection` for the checks.

### 3. `JdbcAccountDAO implements AccountDAO` (`dao`)
- A `static final Logger`, a `private final ConnectionFactory connections`, and two constructors:
  - `JdbcAccountDAO()` → `this(DBConnection::getConnection)`
  - `JdbcAccountDAO(ConnectionFactory connections)`
- **All SQL in `private static final String` constants** at the top. **Every value goes through a `?` and a `PreparedStatement`.** The only plain `Statement`s are queries with no input at all.
- **`loadAll()`**:
  1. Open a connection (try-with-resources).
  2. Read **all transactions** (`ORDER BY id`) into a `Map<String, List<Transaction>>` keyed by account number, using `Transaction.restore(...)`, `TransactionType.valueOf(rs.getString("type"))` and `rs.getObject("created_at", LocalDateTime.class)`.
  3. Read **all accounts**. Build an `AccountData` per row with its history from the map (an empty list if none), then `new SavingsAccount(data)` or `new CurrentAccount(data)` depending on `account_type`.
  4. Catch `SQLException` → log SEVERE with the exception → `throw new DataAccessException("Could not load accounts from the database", e)`.
- **`saveAll(accounts)`**: write the whole wallet **in one database transaction**:
  1. `con.setAutoCommit(false)`
  2. `SELECT COALESCE(MAX(id), 0) FROM transactions`: the highest id the database already has
  3. for every account:
     - **upsert**: run the `UPDATE … WHERE account_no = ?`. If `executeUpdate()` returns **0**, the account isn't in the table yet, so run the `INSERT` (`account_type` = `"SAVINGS"` or `"CURRENT"`).
     - **insert its new transactions**: those with `id >` the highest saved id, with their **own** ids, using `addBatch()` and one `executeBatch()`
  4. **delete** rows whose account number is no longer in the collection (accounts removed by `removeEmptyAccounts`)
  5. `con.commit()`
  - If anything throws: `con.rollback()` (**nothing** from this save is kept), then rethrow. The outer `catch` logs SEVERE and throws `DataAccessException("Could not save accounts to the database", e)`.

### 4. `DBConnection`
- `getTestConnection()`: connect to `db.test.url` with the same user and password
- `hasTestDatabase()`: `isConfigured()` **and** `db.test.url` is set

### 5. `Main`: the one line
```java
AccountDAO dao = DBConnection.isConfigured() ? new JdbcAccountDAO() : new FileAccountDAO(dataFile);
```
- Print which storage is used: `Storage: MySQL (jdbc:mysql://localhost:3306/payvault)` or `Storage: file (data\wallet.dat)`.
- Pass `new BackupService(...)` to the console **only** for file storage, and `null` for MySQL.
- Everything else in `Main` stays the same: the error handling for a failed load, and the demo accounts on an empty store.

### 6. `ConsoleApp`
- **Backup / Restore:** if `backups == null`, print `Backups are only for file storage. For MySQL, use mysqldump or MySQL Workbench (Server → Data Export).` and return.
- **Import:** only make the safety backup when `backups != null`.

## Rules
- ❌ **No SQL built by `+` concatenation with any value**, ever. Every value goes through `?` (checks 9–10 show why).
- ❌ No `getDouble` / `setDouble` for money: `getBigDecimal` / `setBigDecimal`
- ❌ `WalletService`, `AuthService` and the console's business logic don't change. If you find yourself editing them for M11, stop: the DAO is the only thing that should know about SQL.
- ❌ `DemoChecks` never uses the real `payvault` database, only `payvault_test`. If `hasTestDatabase()` is false, `runM11Checks` prints `M11 skipped: no db.test.url` and returns.
- ✅ Every `Connection`, `Statement`, `PreparedStatement` and `ResultSet` in try-with-resources
- ✅ Every `SQLException` is wrapped in a `DataAccessException` **with the cause**, and logged

## 🤔 Design decision (D13)
**How should the JDBC DAO save?** You implement "write the whole wallet in one transaction (update-or-insert every account, insert only new transactions, delete removed accounts)". Discuss:
- why the whole save is **one transaction** (what would a crash halfway leave behind without it?)
- why new transactions are recognised by **id > the highest saved id**, and why that only works because of D9
- the cost: every deposit rewrites every account row. What would a DAO with methods like `updateBalance(accountNo, newBalance)` and `insertTransaction(...)` do better, and what would it cost (hint: `FileAccountDAO` would have to implement them too)?
- why `Main` chooses MySQL **or** the file instead of always requiring MySQL
- why the restore constructor is `protected`

## ✅ Done when

### Part A: `runM11Checks()` in `DemoChecks`
**Start every run by rebuilding `payvault_test`:** read `sql/schema.sql` and `sql/seed.sql`, strip the `--` comment lines, split on `;`, skip the `CREATE DATABASE` and `USE` statements, and `execute` the rest on a test connection. Then:

| # | Action | Expected |
|---|---|---|
| 1 | `new JdbcAccountDAO(DBConnection::getTestConnection).loadAll()`, print each account, its class and its history | `CurrentAccount C001 … ₹2000.00` with `#2 DEPOSIT 2000.00 (Opening Balance)`; `SavingsAccount S001 … ₹5000.00` with `#1 DEPOSIT 5000.00 (Opening Balance)`. The ids come from `AUTO_INCREMENT`. |
| 2 | `wallet1 = new WalletService(<that DAO>)`: deposit 500 into S001 (`salary`), transfer 1000 S001 → C001, open Priya (Current, 300, `5678`), two wrong PINs for S001 (through an `AuthService`), freeze C001. Count the rows. | `accounts`: **3** rows · `transactions`: **6** rows |
| 3 | "Restart": `wallet2 = new WalletService(new JdbcAccountDAO(DBConnection::getTestConnection))`; print every account | `C001 3000.00 frozen=true attempts=0 history=2` · `C002 300.00 frozen=false attempts=0 history=1` · `S001 4500.00 frozen=false attempts=2 history=3` |
| 4 | Print S001's history from `wallet2` | Opening Balance, `DEPOSIT 500.00 (salary)`, `TRANSFER_OUT 1000.00 [C001]`, with the same ids as in `wallet1` |
| 5 | One more wrong PIN for S001 on `wallet2` | **`AccountLockedException`**: the 2 earlier attempts came back from the database |
| 6 | Log in as C002 / `5678` on `wallet2` | ✅ the new account's PIN hash was saved |
| 7 | Open `Empty` (Savings, 0, `1111`) → 4 rows; then `removeEmptyAccounts()` | removed **1**, and the `accounts` table is back to **3** rows (the row was **deleted**) |
| 8 | Open an account whose name is 150 × `"X"` (the column allows 100) | `DataAccessException: Could not save accounts to the database`, cause `MysqlDataTruncation` (*Data too long for column 'holder_name'*), and the table still has **3** rows: the whole save was **rolled back** |
| 9 | **SQL injection**: `Statement` + `executeQuery("SELECT account_no FROM accounts WHERE account_no = '" + input + "'")` with `input = "' OR '1'='1"` | returns **3** rows: **every** account, although no account has that number |
| 10 | The same query as a `PreparedStatement` with `setString(1, input)` | returns **0** rows: the input stayed a value |
| 11 | Earlier checks | unchanged, 0 `ERROR` lines. M11 doesn't touch the real `payvault` database: check it in Workbench (still S001 and C001 as you left them). |

### Part B: the real app on MySQL
1. In Workbench (as root), re-run `sql/schema.sql` and `sql/seed.sql`, so the real `payvault` starts with S001 and C001.
2. Run `Main`: `Storage: MySQL (jdbc:mysql://localhost:3306/payvault)` and `Loaded 2 account(s)`.
3. Log in as S001 / `1234`, deposit 500, transfer 1000 to C001, log out.
4. **Watch it in Workbench**, without closing the app: `SELECT * FROM payvault.accounts;` → S001 4500.00, C001 3000.00. `SELECT * FROM payvault.transactions;` → 5 rows, including `TRANSFER_OUT` and `TRANSFER_IN`.
5. Exit, run `Main` again, and log in as S001: still 4500.00, with all the transactions in "Last 5".
6. Option 4 (Backup) → `Backups are only for file storage…`
7. Temporarily rename `db.properties` → `Storage: file (data\wallet.dat)`, and the app works exactly as in M9. Rename it back.

## 🎤 Be ready to answer (review + viva)
1. What exactly did you change to move from the file to MySQL? Why didn't `WalletService` need to change?
2. Explain the SQL injection in check 9: what SQL did MySQL actually receive? Why can't the same input do that through a `PreparedStatement`?
3. Give two more advantages of `PreparedStatement` besides injection safety.
4. `executeUpdate` returned 0. What does that mean, and how does `upsertAccount` use it?
5. What do `setAutoCommit(false)`, `commit()` and `rollback()` do? What would check 8 have left in the table without them?
6. Why does rebuilding an account need a different constructor from opening one? What would go wrong if the DAO called `new SavingsAccount(no, name, balance)`?
7. What's `addBatch` / `executeBatch` for?
8. Why does the DAO receive a `ConnectionFactory` instead of calling `DBConnection.getConnection()` itself?
9. Why must the checks use `payvault_test` and never `payvault`?
10. `DataAccessException` wraps the `SQLException`. What does the console show, what does the log show, and why both?

## 📝 EST link
`Statement` vs `PreparedStatement` vs `CallableStatement` · SQL injection · `executeQuery` / `executeUpdate` / `execute` return types · `ResultSet` → objects · `setXxx` / `getXxx` methods · batch updates · auto-commit, `commit`, `rollback` · the DAO pattern's components, advantages and disadvantages · exception chaining with `SQLException`

## Suggested commits
1. `Add restore constructors for loading accounts from storage`
2. `Add JdbcAccountDAO with transactional save`
3. `Switch Main to MySQL when db.properties exists`
4. `Add M11 checks with a separate test database`, plus D13 (and `db.properties.example` with `db.test.url`)

Then push and say **"review M11"**. In between, you can ask **"check M11.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U11 32–34 for `PreparedStatement`, 51–53 for a complete CRUD example. Then ask for **"M11 hint 1"**.
