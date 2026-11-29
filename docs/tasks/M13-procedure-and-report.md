# M13 — Monthly Interest as a Stored Procedure, and a Scrollable Report

**Phase 3 · Week 3 · ~1 day · Unit 11 (part 4)** · the last database milestone

## Goal
Two features a bank's back office runs every month, and the last two JDBC topics in your syllabus:
1. **Monthly interest** (4% a year ÷ 12) for every Savings account, written as a **stored procedure** that runs **inside MySQL**. Java calls it with a **`CallableStatement`**, passing the rate as an **IN** parameter and receiving the number of credited accounts as an **OUT** parameter. The procedure refuses to run twice in the same month by raising its own SQL error (`SIGNAL`), which reaches Java as an exception.
2. **A transaction report** built with a **scrollable `ResultSet`**: jump to the last row to count the rows, go back to the start for the first n transactions, then walk **backwards** for the last n.

Both appear in a small **Admin** menu in the console app (MySQL only).

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| `CallableStatement`, `{call …}`, IN / OUT parameters, `registerOutParameter` | U11 JDBC | 35–37 |
| `Statement` vs `PreparedStatement` vs `CallableStatement` | U11 | 41 |
| `ResultSet` types: `TYPE_FORWARD_ONLY`, `TYPE_SCROLL_INSENSITIVE`, `TYPE_SCROLL_SENSITIVE`; concurrency; holdability | U11 | 45–47 |
| Navigation: `next`, `previous`, `first`, `last`, `absolute`, `relative`, `beforeFirst`, `afterLast`, `getRow` | U11 | 48–50 |
| Stored procedure syntax (`CREATE PROCEDURE`, `BEGIN … END`, `DECLARE … HANDLER`, `SIGNAL`, `DELIMITER`) | Not in the slides in detail. `DELIMITER $$` tells the **Workbench client** that statements now end with `$$`, because the procedure body itself contains `;`. JDBC doesn't understand `DELIMITER`, so Java sends the whole `CREATE PROCEDURE` as one statement. | — |
| `ROW_COUNT()` | Not in the slides. Inside MySQL: how many rows the previous `INSERT` / `UPDATE` / `DELETE` changed. | — |

## Files

| File | Where | Change |
|---|---|---|
| `procedures.sql` | `sql/` | **new**: the stored procedure |
| `SavingsAccount.java` | `model` | `ANNUAL_RATE` becomes `public` |
| `JdbcAdminDAO.java` | `dao` | **new**: `CallableStatement` + scrollable report |
| `WalletService.java` | `service` | **new** `reload()`, which re-reads all accounts from the DAO |
| `ConsoleApp.java` | `ui` | an **Admin** menu: interest + report |
| `DemoChecks.java` | — | `resetTestDatabase()` also creates the procedure; add `runM13Checks()` |

## Requirements

### 1. `sql/procedures.sql`
```sql
-- PayVault stored procedures (MySQL 8.4)
-- Run as root in Workbench AFTER schema.sql:  File -> Open SQL Script -> this file -> Execute.
-- DELIMITER changes the statement end to $$, because the procedure body itself contains ';'.

USE payvault;

DELIMITER $$

DROP PROCEDURE IF EXISTS apply_monthly_interest $$

CREATE PROCEDURE apply_monthly_interest(IN annual_rate DECIMAL(6,4), OUT credited INT)
BEGIN
    -- If anything below fails, undo it all and pass the error on to the caller (Java)
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
    BEGIN
        ROLLBACK;
        RESIGNAL;
    END;

    -- Interest may be applied only once per calendar month
    IF EXISTS (SELECT 1 FROM transactions
               WHERE type = 'INTEREST' AND created_at >= DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Interest has already been applied this month';
    END IF;

    START TRANSACTION;

    -- 1. one INTEREST row per eligible Savings account (interest > 0, not frozen)
    INSERT INTO transactions (account_no, type, amount, note)
    SELECT account_no, 'INTEREST', ROUND(balance * annual_rate / 12, 2), 'Monthly interest'
    FROM accounts
    WHERE account_type = 'SAVINGS' AND frozen = FALSE AND ROUND(balance * annual_rate / 12, 2) > 0;

    SET credited = ROW_COUNT();             -- how many rows the INSERT just added

    -- 2. add the same amount to the same accounts
    UPDATE accounts
    SET balance = balance + ROUND(balance * annual_rate / 12, 2)
    WHERE account_type = 'SAVINGS' AND frozen = FALSE AND ROUND(balance * annual_rate / 12, 2) > 0;

    COMMIT;
END $$

DELIMITER ;
```
**Install it once on the real database:** Workbench (root) → File → Open SQL Script → `sql/procedures.sql` → ⚡. In the Navigator, `payvault` → **Stored Procedures** now lists `apply_monthly_interest`. (The `payvault` user may run it, thanks to the `EXECUTE` right you granted in M10.)

### 2. `SavingsAccount`
`public static final BigDecimal ANNUAL_RATE = new BigDecimal("0.04");` (Java passes the **same** rate to the procedure, so there's one source of truth).

### 3. `JdbcAdminDAO` (`dao`)
Two constructors as usual (`()` → `DBConnection::getConnection`, and `(ConnectionFactory)`), a logger, and:

**`public int applyMonthlyInterest(BigDecimal annualRate) throws WalletException`**:
- `con.prepareCall("{call apply_monthly_interest(?, ?)}")` in try-with-resources
- `setBigDecimal(1, annualRate)` (IN) · **`registerOutParameter(2, Types.INTEGER)`** (OUT, **before** `execute`) · `execute()` · `getInt(2)` (read the OUT value **after** `execute`)
- log INFO, return the count
- `SQLException` with SQLState **`"45000"`** (our `SIGNAL`) → log WARNING → **`throw new WalletException(e.getMessage(), e)`**. It's a business rule, so checked (D3), and it finally uses the `(String, Throwable)` constructor from M2. Any other `SQLException` → `DataAccessException`.

**`public List<String> transactionReport(int n)`**:
- `con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY)`
- query: `SELECT id, account_no, type, amount, created_at FROM transactions ORDER BY id`
- **`rs.last()`**, then **`rs.getRow()`** = the number of rows (0 if `last()` returns `false`). Add `"Total transactions: 6"`.
- **`rs.beforeFirst()`**, then `while (rs.next() && rs.getRow() <= n)`: the first n
- **`rs.afterLast()`**, then `while (rs.previous() && rs.getRow() > total - n)`: the last n, **newest first**
- each line: `row 4: #4 S004 DEPOSIT 1200.00` (the row number **in the result** and the transaction id)

### 4. `WalletService.reload()`
Move the body of the `WalletService(AccountDAO dao)` constructor (clear the map, load every account, continue the ids, log FINE) into **`public void reload()`**. The constructor just calls `reload()` (plus `accounts.clear()` at the start of `reload`). After the stored procedure has changed balances **inside MySQL**, the console calls `reload()` so its in-memory accounts aren't stale (D14's problem, solved simply).

### 5. `ConsoleApp`: an Admin menu
- Main menu: `1. Register   2. Login   3. Import accounts (CSV)   4. Backup   5. Restore   6. Admin   7. Exit`
- `6. Admin`: if the app isn't on MySQL (`backups != null`), print `The admin tools need MySQL storage.` Otherwise show `1. Apply monthly interest   2. Transaction report   3. Back`:
  - **1:** call `applyMonthlyInterest(SavingsAccount.ANNUAL_RATE)` → `✅ Interest credited to 2 account(s)` → **`wallet.reload()`**. Catch `WalletException` → `❌ Interest has already been applied this month`.
  - **2:** print the lines of `transactionReport(5)`.
- `ConsoleApp` creates its `JdbcAdminDAO` with `new JdbcAdminDAO()` (the real database).

### 6. `DemoChecks`
- `resetTestDatabase()` must also run **`sql/procedures.sql`**. JDBC can't handle `DELIMITER`, so for that file: remove the `--` comment lines, the `DELIMITER …` lines and the `USE …` / `CREATE DATABASE …` lines, then split on **`$$`** instead of `;`.
- **Careful:** remove those lines **before** splitting. Otherwise the `USE payvault;` at the top ends up glued to `DROP PROCEDURE …` in the same piece, and the piece gets skipped.

## Rules
- ❌ No interest calculation in Java for the bank-wide run: the database does it in one transaction. (Java's `calculateInterest()` is only used to **cross-check** the result in `DemoChecks`.)
- ❌ `registerOutParameter` before `execute()`, `getInt` after: never the other way round
- ❌ A `TYPE_FORWARD_ONLY` `ResultSet` (the default) can't do `last()` or `previous()`. Viva Q5 asks what happens if you try.
- ✅ After any change made directly in the database, `reload()` before using the in-memory wallet

## 🤔 Design decision (D15)
**Why compute interest in a stored procedure instead of in Java?** Compare one `CALL` that updates every account in one transaction inside MySQL with Java loading every account, computing, and saving. Discuss the network round trips, atomicity, the "once per month" rule enforced by the database itself (`SIGNAL`), and the downsides (business logic in two languages, harder to test and debug, MySQL-specific). Also explain why the console must `reload()` afterwards, and why the report uses a **scroll-insensitive** `ResultSet`.

## ✅ Done when

### Part A: `runM13Checks()` in `DemoChecks`
Rebuild `payvault_test` (now with the procedure), then create a wallet on it with `new JdbcAccountDAO(DBConnection::getTestConnection)` and open three more Savings accounts: **Priya 3000** (`5678`) → S002, **Zero 0** (`1111`) → S003, **Frozen 1200** (`2222`) → S004, then `freeze("S004")`.

| # | Action | Expected |
|---|---|---|
| 1 | Print each account's balance, and `calculateInterest()` for the Savings ones (`instanceof InterestBearing ib`) | C001 2000.00 · S001 5000.00 → **16.67** · S002 3000.00 → **10.00** · S003 0.00 → 0.00 · S004 1200.00 → 4.00 |
| 2 | `new JdbcAdminDAO(DBConnection::getTestConnection).applyMonthlyInterest(SavingsAccount.ANNUAL_RATE)` | returns **2** |
| 3 | `wallet.reload()`, then print each account's balance and last transaction | S001 **5016.67** (last: `INTEREST 16.67 (Monthly interest)`) · S002 **3010.00** (`INTEREST 10.00`) · S003 0.00 (no interest: 0) · S004 1200.00 (**frozen, skipped**) · C001 2000.00 (Current: no interest). The database's amounts equal Java's `calculateInterest()` from check 1. |
| 4 | Call `applyMonthlyInterest` again | `WalletException: Interest has already been applied this month`, and the cause's `getSQLState()` is **45000**. Balances unchanged. |
| 5 | `transactionReport(3)` | `Total transactions: 6`, then first 3: `row 1: #1 S001 DEPOSIT 5000.00`, `row 2: #2 C001 DEPOSIT 2000.00`, `row 3: … S002 DEPOSIT 3000.00`, then last 3, newest first: `row 6: … S002 INTEREST 10.00`, `row 5: … S001 INTEREST 16.67`, `row 4: … S004 DEPOSIT 1200.00` |
| 6 | After the reload, deposit 100 into S001 through the wallet | works: S001 **5116.67**, and the new transaction's id is higher than every id in the table (no clash with the procedure's `AUTO_INCREMENT` rows) |
| 7 | Earlier checks | unchanged, 0 `ERROR` lines |

### Part B: the real app
1. Workbench (root): run `sql/procedures.sql` on the real `payvault` database.
2. Run `Main` → `6` (Admin) → `1` → `✅ Interest credited to N account(s)`. Log in as S001: the balance has grown, and "Last 5" shows the `INTEREST` transaction.
3. Admin → `1` again → `❌ Interest has already been applied this month`.
4. Admin → `2` → the report with the total, the first 5 and the last 5 transactions.
5. In Workbench: `CALL payvault.apply_monthly_interest(0.04, @n); SELECT @n;`. You get the same error (once per month). That's how to call a procedure by hand, with `@n` receiving the OUT value.
6. `wallet.log` / `security.log` show the INFO / WARNING lines from `JdbcAdminDAO`.

## 🎤 Be ready to answer (review + viva)
1. What is a stored procedure? Give two advantages and two disadvantages over doing the same in Java.
2. Explain `{call apply_monthly_interest(?, ?)}`: what are IN and OUT parameters, why must `registerOutParameter` come before `execute()`, and how do you read the OUT value?
3. `Statement` vs `PreparedStatement` vs `CallableStatement`: when do you use each?
4. Why does the procedure have its own `START TRANSACTION` / `COMMIT`, and what does the `EXIT HANDLER` with `ROLLBACK; RESIGNAL;` do?
5. What happens if you call `last()` on a `TYPE_FORWARD_ONLY` `ResultSet`?
6. `TYPE_SCROLL_INSENSITIVE` vs `TYPE_SCROLL_SENSITIVE`: what's the difference? Which one would show a deposit made by someone else while you scroll?
7. How do you count the rows of a `ResultSet` without `COUNT(*)`? Why can that be expensive on a huge table?
8. `absolute(3)`, `relative(-1)`, `beforeFirst()`, `afterLast()`: what does each do? What does `getRow()` return before the first row?
9. What is `SIGNAL SQLSTATE '45000'`, and how does it reach Java?
10. Why must the console `reload()` after calling the procedure? What would go wrong without it (think of M11's `saveAll`)?

## 📝 EST link
`CallableStatement` and IN / OUT parameters (write the code) · the three statement types compared · `ResultSet` types, concurrency and holdability · navigation methods and their return values (output-tracing questions with `absolute` / `relative` / `previous`) · `executeQuery` vs `execute`

## Suggested commits
1. `Add apply_monthly_interest stored procedure`
2. `Add JdbcAdminDAO with CallableStatement and scrollable report`
3. `Add WalletService.reload and the console Admin menu`
4. `Add M13 checks`, plus D15

Then push and say **"review M13"**. In between, you can ask **"check M13.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U11 35–37 for `CallableStatement`, 45–50 for scrolling. Then ask for **"M13 hint 1"**.
