# M12 — Transfers as Database Transactions, and the Race Condition

**Phase 3 · Week 3 · ~2 days · Unit 11 (part 3: transactions)**

## Goal
D5 made a transfer safe against **exceptions** in Java: check everything first, then debit and credit. It also admitted two dangers it **couldn't** handle:
1. **A crash between the debit and the credit.** The money has left one account and never arrives in the other.
2. **Two transfers at the same moment** on the same account. Each reads the old balance, and one update overwrites the other (the race condition we discussed after M3).

In M12 you write **`JdbcTransferDAO`**, a transfer done **directly in SQL**, inside **one database transaction**, with the two account rows **locked**. Then you **prove** both problems are solved, on your real MySQL:
- a `failMidTransfer` switch throws right after the debit, and `rollback()` puts the money back (**atomicity**)
- two threads each make 50 transfers at the same time: the unsafe version **loses money**, the safe one is exact to the paisa (**isolation**)

That's ACID, demonstrated live, and the heart of U11 slides 54–63.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| What a transaction is | U11 JDBC | 54 |
| **ACID** (atomicity, consistency, isolation, durability) | U11 | 55 |
| Auto-commit, `setAutoCommit(false)` | U11 | 56 |
| `commit()` / `rollback()` | U11 | 57 |
| A complete transaction program (very close to this one) | U11 | 58–63 |
| `PreparedStatement` | U11 | 32–34 |
| Threads (`new Thread(runnable)`, `start()`, `join()`) | Not in your syllabus slides. `start()` runs the `Runnable` in parallel with the current thread; `join()` waits until that thread has finished. Two threads + two database connections = two "customers" acting at the same time. | — |
| `SELECT … FOR UPDATE` | Not in the slides. Reads rows **and locks them** until the transaction commits or rolls back. Any other transaction that wants to lock the same rows **waits**. | — |
| `UPDATE … SET balance = balance + ?` | Not in the slides by name. The database adds to the **current** value itself, instead of Java computing a new value from a balance it read earlier. | — |
| Lock ordering and deadlocks | Not in the slides. If transaction A locks S001 then waits for C001, while B locks C001 then waits for S001, both wait forever (a **deadlock**). Locking rows in a **fixed order** (`ORDER BY account_no`) prevents it. | — |

## Files

| File | Package | Change |
|---|---|---|
| `Account.java` | `model` | `DAILY_TRANSFER_LIMIT` becomes `public` (the DAO checks it too) |
| `JdbcAccountDAO.java` | `dao` | `toAccount(ResultSet, List<Transaction>)` becomes a package-private **static** helper, so the transfer DAO can reuse it |
| `JdbcTransferDAO.java` | `dao` | **new**: the transactional transfer, plus an **unsafe** one for the race demo |
| `DemoChecks.java` | — | add `runM12Checks()` (on `payvault_test`, like M11) |

The console app **doesn't change** in M12. It keeps its in-memory transfer, saved by M11's transactional `saveAll`. D14 explains why, and when you'd switch it to `JdbcTransferDAO`.

## Requirements

### 1. Small changes
- `Account`: `public static final BigDecimal DAILY_TRANSFER_LIMIT = new BigDecimal("50000.00");`
- `JdbcAccountDAO`: change `private Account toAccount(ResultSet rs, Map<…> histories)` to **`static Account toAccount(ResultSet rs, List<Transaction> history)`** (no `private`, so other classes in `dao` can use it). In `loadAll`, call it with `histories.getOrDefault(rs.getString("account_no"), new ArrayList<>())`.

### 2. `JdbcTransferDAO` (`dao`)
Two constructors like `JdbcAccountDAO` (`()` → `DBConnection::getConnection`, and `(ConnectionFactory)`), a logger, a `boolean failMidTransfer` field (default `false`) with a setter, and SQL constants:
```sql
-- lock both accounts, always in the same order
SELECT account_no, holder_name, account_type, balance, pin_hash, frozen, locked, failed_pin_attempts
FROM accounts WHERE account_no IN (?, ?) ORDER BY account_no FOR UPDATE

-- today's outgoing transfers
SELECT COALESCE(SUM(amount), 0) FROM transactions
WHERE account_no = ? AND type = 'TRANSFER_OUT' AND created_at >= CURRENT_DATE

-- change a balance relative to its CURRENT value
UPDATE accounts SET balance = balance + ? WHERE account_no = ?

INSERT INTO transactions (account_no, type, amount, counterparty) VALUES (?, ?, ?, ?)
```

**`public void transfer(String fromNo, String toNo, BigDecimal amount) throws WalletException`**:
1. `amount = Validator.validateAmount(amount)`; same account → `InvalidTransferException`
2. open a connection (try-with-resources) and **`con.setAutoCommit(false)`**
3. inside a `try`:
   1. **lock** both rows with the `FOR UPDATE` query, and turn each row into an `Account` with `JdbcAccountDAO.toAccount(rs, new ArrayList<>())`
   2. missing → `AccountNotFoundException`; either frozen → `AccountFrozenException`
   3. today's total + amount > `Account.DAILY_TRANSFER_LIMIT` → `DailyLimitExceededException`
   4. amount > `from.withdrawableAmount()` → `InsufficientBalanceException`. That's **the model's own rule**, so Savings (−1000 minimum) and Current (+5000 overdraft) need no extra code.
   5. **debit**: `UPDATE … balance + ?` with `amount.negate()`
   6. **`if (failMidTransfer) throw new IllegalStateException("Simulated crash after the debit of " + fromNo);`**
   7. **credit**: the same `UPDATE` with `amount`
   8. **insert** the `TRANSFER_OUT` and `TRANSFER_IN` rows (ids from `AUTO_INCREMENT`)
   9. **`con.commit()`**, then log INFO
4. **`catch (WalletException | SQLException | RuntimeException e)` → `con.rollback()` → `throw e;`**
5. an outer `catch (SQLException e)` → `DataAccessException("Transfer … failed in the database", e)`

**`public void unsafeTransfer(String fromNo, String toNo, BigDecimal amount)`**: **for the demo only**, deliberately wrong:
- auto-commit **on**, no locks
- read both balances with `SELECT balance …`
- compute the new values **in Java** (`fromBalance.subtract(amount)`, `toBalance.add(amount)`)
- write them back with `UPDATE accounts SET balance = ? WHERE account_no = ?`
- no checks and no transaction rows: it exists only to show what goes wrong

## Rules
- ❌ **Never** compute a new balance in Java from a value read earlier and write it back, except in `unsafeTransfer` (which exists to show why)
- ❌ Lock rows only with `ORDER BY account_no`, never one at a time in "from, then to" order (see viva Q6)
- ✅ Every exception inside the transaction leads to `rollback()` **before** it leaves the method
- ✅ All of `runM12Checks()` runs on `payvault_test`, which you rebuild at the start (reuse `resetTestDatabase()` from M11)

## 🤔 Design decision (D14)
**Why does the console app keep its in-memory transfer (saved by M11's transactional `saveAll`) instead of switching to `JdbcTransferDAO`?** Think about what the console holds in memory, what happens to it if the database changes behind its back, and where the ids come from. Then explain when a real multi-user system would switch to row-level SQL operations like `JdbcTransferDAO`, and what that would mean for `WalletService` and `FileAccountDAO`. Also explain `FOR UPDATE` + `balance = balance + ?`, and why the rows are locked in a fixed order.

## 🧪 Experiment (E8): a crash without a transaction
On a copy of the code: comment out `con.setAutoCommit(false);` in `transfer`, turn `failMidTransfer` on, and transfer 500 from S001 to C001 in `payvault_test`. Expected:
```
DataAccessException: Transfer S001 -> C001 failed in the database | cause: Can't call rollback when autocommit=true
C001=2000.00, S001=4500.00, total 6500.00        ← 500.00 has vanished
```
Every statement committed on its own, so the debit stayed and the credit never happened, and `rollback()` has nothing to undo. Record it as **E8** (it's the last item in your planned-experiments list), then put `setAutoCommit(false)` back.

## ✅ Done when

### Part A: `runM12Checks()` in `DemoChecks`
Skip with `M12 skipped: no db.test.url` if there's no test database. Otherwise rebuild `payvault_test`, and print the balances, the total and the number of transaction rows after each step (a small helper that runs one `SELECT`).

| # | Action | Expected |
|---|---|---|
| 0 | After the rebuild | `C001=2000.00, S001=5000.00 · total 7000.00 · 2 rows` |
| 1 | `transfer("S001", "C001", 1000)` | `C001=3000.00, S001=4000.00 · total 7000.00 · 4 rows`. The new rows are `3 S001 TRANSFER_OUT 1000.00 C001` and `4 C001 TRANSFER_IN 1000.00 S001` (ids from `AUTO_INCREMENT`). |
| 2 | `setFailMidTransfer(true)`, transfer 500, then switch it off | `IllegalStateException: Simulated crash after the debit of S001`, and **still** `C001=3000.00, S001=4000.00 · 4 rows`. The debit was rolled back. |
| 3 | Transfer 3000.01 (S001 can send 3000.00: 4000 − the 1000 minimum) | `InsufficientBalanceException`, short by **0.01**; nothing changed |
| 4 | Freeze C001 (`UPDATE accounts SET frozen = TRUE …`), transfer 10, then unfreeze | `AccountFrozenException: Account C001 is frozen` |
| 5 | Transfer to `X999` | `AccountNotFoundException` |
| 6 | Transfer S001 → S001, and an amount of −5 | `InvalidTransferException`, `InvalidAmountException` |
| 7 | Rebuild. Two threads at the same time, each calling **`unsafeTransfer`** S001 → C001 for 1.00, **50 times** (100 transfers in total) | **wrong**: S001 ends far above the correct 4900.00 (on the test machine: **4950.00**, so about half of the transfers were lost). The total may even change (one run gave **6999.00**: money destroyed). The result differs from run to run. |
| 8 | Rebuild. The same two threads, using **`transfer`** | exactly **`C001=2100.00, S001=4900.00 · total 7000.00 · 202 rows`**, every time |
| 9 | Earlier checks | unchanged, 0 `ERROR` lines |

### Part B: watch the lock happen (optional, a great demo)
1. Workbench, tab 1: `START TRANSACTION; SELECT * FROM payvault_test.accounts WHERE account_no = 'S001' FOR UPDATE;` (Workbench keeps the transaction open)
2. Workbench, tab 2: `UPDATE payvault_test.accounts SET balance = balance + 1 WHERE account_no = 'S001';`. It **hangs**: it's waiting for tab 1's lock.
3. Tab 1: `ROLLBACK;`. Tab 2 finishes immediately.

That's exactly what happens between your two threads in check 8.

## 🎤 Be ready to answer (review + viva)
1. What do `setAutoCommit(false)`, `commit()` and `rollback()` do? What is the default, and why is it dangerous for a transfer (E8)?
2. Explain each letter of ACID using the transfer.
3. In check 2, where was the 500 between the debit and the rollback? Could another connection have seen it?
4. What is a **lost update**? Trace two unsafe transfers step by step and show where one disappears.
5. How do `FOR UPDATE` and `balance = balance + ?` each prevent it? Would one of them alone be enough here?
6. Why are both rows locked in **`ORDER BY account_no`**? What could happen with one transfer S001 → C001 and another C001 → S001 at the same time, if each locked its "from" account first?
7. Why does `transfer` reuse `from.withdrawableAmount()` instead of writing the Savings and Current rules again in SQL?
8. Why doesn't the console app use `JdbcTransferDAO` yet (D14)?
9. Check 7's result changes from run to run. Why? Why is that what makes race conditions so hard to find?

## 📝 EST link
Transactions · ACID · auto-commit · `commit` / `rollback` · writing a JDBC transaction program (debit, credit, commit, rollback in `catch`) · `PreparedStatement` · exception handling around transactions · (beyond the slides, but excellent viva material: isolation, lost updates, row locks, deadlocks)

## Suggested commits
1. `Make toAccount reusable and the daily limit public`
2. `Add JdbcTransferDAO with a transactional, locked transfer`
3. `Add M12 checks: rollback and race condition`, plus D14 and E8

Then push and say **"review M12"**. In between, you can ask **"check M12.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U11 54–63 is almost exactly this transfer. Then ask for **"M12 hint 1"**.
