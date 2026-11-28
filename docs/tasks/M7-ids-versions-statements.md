# M7 — Fixing the Id Bug, Class Versions & Statement Export

**Phase 2 · Week 2 · ~1–2 days · Units 9 and 8**

## Goal
M6 saved the wallet, but **E4** showed one thing that didn't survive a restart: the transaction-id counter. It's `static`, static fields are never serialized, so after a restart new transactions reuse old ids. In M7 you:
1. **Fix the id bug**, so a deposit after a restart continues the numbering (`#6`, not `#1`).
2. Run two **experiments** that show exactly what U9 warns about:
   - what happens to saved data when a class changes without a fixed `serialVersionUID` (**E5**)
   - what `transient` does, and why it would be a **security hole** on the wrong field (**E6**)
3. **Export a monthly statement as a text file** with `BufferedWriter` / `FileWriter`, so a customer gets a real statement.
4. Practise **data streams** (`DataOutputStream` / `DataInputStream`), including the classic "how many bytes is this file?" exam question.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| Static fields aren't serialized | U9 Serialization | **26** |
| The version problem, `serialVersionUID`, `InvalidClassException` | U9 | 20–22 |
| `transient` | U9 | 23–25 |
| Byte streams vs character streams | U8 File Handling | 5 |
| `FileWriter` | U8 | 46–49 |
| `BufferedWriter`, `newLine()`, `flush()` | U8 | 53–54 |
| try-with-resources | U8 | 27–29 |
| `DataOutputStream` / `DataInputStream` (`writeInt`, `writeLong`, `writeUTF`, `readInt`…) | U8 | 36–40 |
| The `File` object | U8 | 42–43 |
| Enum with a field and a constructor | Not in the slides. An enum constant can pass a value to the enum's constructor: `DEPOSIT(true)`. The constructor is always private. | — |
| `String.format("%-12s %10s", …)` | Not in the slides. `%-12s` = left-aligned in 12 characters, `%10s` = right-aligned in 10, `%d` = a whole number. It lines up columns in the statement. | — |
| `DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")` | Not in the slides. Formats a `LocalDateTime` as text, e.g. `2026-11-29 10:15`. | — |

## Files

| File | Package | Change |
|---|---|---|
| `TransactionType.java` | `model` | each type knows whether it's money **in** or **out** |
| `Transaction.java` | `model` | a static method to move the id counter forward |
| `WalletService.java` | `service` | after loading, continue ids after the highest saved one |
| `StatementService.java` | `service` | export a month to a `.txt` file |
| `ConsoleApp.java` | `ui` | offer to export after showing the statement |
| `DemoChecks.java` | — | add `runM7Checks()` |

## Requirements

### 1. `TransactionType`: money in or money out
Give the enum a `boolean credit` field and a constructor, plus `public boolean isCredit()`:
- `DEPOSIT(true)`, `WITHDRAWAL(false)`, `TRANSFER_IN(true)`, `TRANSFER_OUT(false)`, `INTEREST(true)`
- The statement uses it for the `+` / `−` sign and the totals, with no `if`/`switch` on the type. Each constant carries its own answer.

### 2. Fix the id bug (E4)
- **`Transaction`**: add `public static void continueIdsAfter(long highestId)`. If `highestId >= nextId`, set `nextId = highestId + 1`. **Never move the counter backwards**: in `DemoChecks`, many wallets share one JVM and one counter.
- **`WalletService(AccountDAO dao)`**: after putting the loaded accounts in the map, find the **highest transaction id** in every account's history (a private helper `highestTransactionId()`, with a loop and `Math.max`), and call `Transaction.continueIdsAfter(…)` with it.
- That's the whole fix. The data itself always knows the highest id used, so nothing extra has to be saved (see D9).

### 3. `StatementService.exportMonthlyStatement(Account account, YearMonth month, Path folder) throws IOException`
- Take that month's transactions from `groupByMonth(account.getHistory())`. A month with none gives an empty list (`getOrDefault`).
- Create the folder if needed. Write to `folder/S001-2026-11.txt` and **return the path**.
- Write with `new BufferedWriter(new FileWriter(file.toFile()))` in **try-with-resources**, ending every line with `newLine()`.
- Content (columns lined up with `String.format`):
  ```
  PayVault - Monthly statement
  Account: S001 (Aman)
  Month:   2026-11
  ------------------------------------------------------------
  #1    2026-11-29 10:15  DEPOSIT      +   5000.00  Opening Balance
  #3    2026-11-29 10:16  DEPOSIT      +    500.00  salary
  #4    2026-11-29 10:16  WITHDRAWAL   -    200.00
  #5    2026-11-29 10:17  TRANSFER_OUT -   1000.00  [C001]
  #8    2026-11-29 10:17  TRANSFER_IN  +    300.00  [C001]
  ------------------------------------------------------------
  Transactions: 5
  Money in:     5800.00
  Money out:    1200.00
  Balance now:  4600.00
  ```
  The last column is the counterparty in brackets if there is one, otherwise the note, otherwise empty.
- `IOException` is **declared**, not caught here: the caller decides what to tell the user.
- `exports/` is already in `.gitignore`.

### 4. `ConsoleApp`: export from the statement menu
After option 6 prints the statement, ask `Export this month to a file? (y/n)`. On `y`, export the **current month** into `exports/` and print `✅ Statement saved to exports\S001-2026-11.txt`. Catch `IOException` → `❌ Could not write the statement: …`.

## Rules
- ❌ No `if (type == DEPOSIT || type == TRANSFER_IN …)` to decide the sign: use `isCredit()`
- ❌ Streams and writers are always closed, with try-with-resources
- ❌ Don't save the id counter in a separate file (see D9: it can get out of sync with `wallet.dat`)
- ✅ Run E5 and E6 on a **copy** of your code changes, and **undo them afterwards**. Commit only the final versions.

## 🧪 Experiment E5: changing a class after data was saved
You need a `data/wallet.dat` with a few transactions in it (run the app, deposit something, exit). **Copy it** to `wallet-backup.dat` first.
1. In `Transaction`, **delete** the `serialVersionUID` line **and** add a new field `private String category;`. Rebuild and run `Main`.
   - Expected: the app refuses to start:
     `❌ Could not load accounts from data\wallet.dat (java.io.InvalidClassException: com.payvault.model.Transaction; local class incompatible: stream classdesc serialVersionUID = 1, local class serialVersionUID = -6140406849778457192)` (your long number will differ)
2. Put `serialVersionUID = 1L` **back**, keeping the new field. Restore your backup copy and run `Main` again.
   - Expected: it loads normally, and every old transaction's `category` is **`null`**: a field that wasn't in the file gets its default value.
3. Remove the `category` field again.

Record what happened and why as **E5**. Hint: without a `serialVersionUID`, Java *calculates* one from the class's fields and methods, so any change gives a different number.

## 🧪 Experiment E6: `transient` on the wrong field
1. In `Account`, change `private int failedPinAttempts = 0;` to `private transient int failedPinAttempts = 0;`. Delete `data/wallet.dat` and run `Main`.
2. Log in to S001 with two wrong PINs (2 left → 1 left), exit, start again, try two more wrong PINs.
   - Expected: **2 left → 1 left again**. The counter came back as **0**, because `transient` fields aren't saved. An attacker gets unlimited guesses just by restarting. The M6 `finally` save is useless for this field.
3. Remove `transient` again.

Record it as **E6**: what `transient` does, what default value a `transient` field comes back with (`0`, `null`, `false`), and which kind of field *should* be transient (one that can be recalculated, or that only makes sense while the program is running, like a cache or an open connection).

## 🤔 Design decision (D9)
**How should ids continue after a restart?** Compare:
- **(a)** recalculating from the data: the highest id in the loaded histories, + 1. That's what you implement.
- **(b)** saving the counter in its own file with `DataOutputStream.writeLong` and reading it back at startup (the "textbook" fix).

What happens with (b) if the program crashes **after** `wallet.dat` was saved but **before** the counter file was? Which approach can never disagree with the data? What would a database do instead (M10: `AUTO_INCREMENT`)?

## ✅ Done when

### Part A: `runM7Checks()` in `DemoChecks`

| # | Action | Expected |
|---|---|---|
| 1 | Print `isCredit()` for every `TransactionType` (`values()`) | `DEPOSIT=true WITHDRAWAL=false TRANSFER_IN=true TRANSFER_OUT=false INTEREST=true` |
| 2 | `Transaction.continueIdsAfter(1000)`, then build one transaction | its id is **1001** |
| 3 | `continueIdsAfter(5)`, then build another | **1002**: the counter never goes backwards |
| 4 | New in-memory wallet: open Aman (S, 5000, `1234`) and Ritesh (C, 2000, `4321`); S001 deposits 500 (`salary`) and withdraws 200; transfer 1000 S001 → C001 and 300 C001 → S001. Export S001 for `YearMonth.now()` into `target/exports` | the file `target\exports\S001-<this month>.txt` exists and has **14 lines**: 4 header lines, 5 transaction lines, a separator and 4 totals |
| 5 | Read the file back with `Files.readAllLines` and print it | totals: **5 transactions, in 5800.00, out 1200.00, balance now 4600.00**; `TRANSFER_OUT` and `WITHDRAWAL` lines show `-`, the others `+` |
| 6 | Export S001 for `YearMonth.of(2020, 1)` | the file exists with **9 lines**: 0 transactions, totals 0.00 |
| 7 | With a `DataOutputStream`, write `writeLong(42)`, `writeUTF("S001")`, `writeInt(3)`, `writeBoolean(true)` to `target/record.bin` | the file is exactly **19 bytes**. Work it out before running: long 8 + UTF (2-byte length + 4) + int 4 + boolean 1. |
| 8 | Read them back with a `DataInputStream`, **in the same order** | `42 S001 3 true` |
| 9 | Read one more `readInt()` after the last value | `EOFException`: data streams have no "end" marker, so reading past the end throws, unlike `read()`, which returns −1 |
| 10 | `runM2Checks()` to `runM6Checks()` | unchanged, 0 `ERROR` lines |

### Part B: the real app across restarts
Delete `data/wallet.dat` first.

| # | Run | Do | Expected |
|---|---|---|---|
| 1 | Run 1 | log in S001/`1234`, deposit 500 (`salary`), transfer 1000 to C001, exit | the ids used so far are #1–#5 (2 openings, the deposit, and the two halves of the transfer) |
| 2 | Run 2 | log in S001, deposit 100 (`after restart`), option 5 | the new deposit is **`#6`**: no more duplicate `#1` (E4 fixed) |
| 3 | Run 2 | option 6, then `y` | `✅ Statement saved to exports\S001-<month>.txt`. Open the file in Notepad: it lists all 4 of S001's transactions this month |

## 🎤 Be ready to answer (review + viva)
1. Why weren't the ids saved? Which fields does serialization skip?
2. Explain your fix. Why can't it ever hand out an id that's already in the file?
3. What is `serialVersionUID`? What happens when it's missing and the class changes? When it matches, but a field was added or removed?
4. What does `transient` do? What value does a transient field have after loading? Give one good and one dangerous use.
5. Byte streams vs character streams: which did the statement use, which did serialization use, and why?
6. Why wrap `FileWriter` in a `BufferedWriter`? What do `newLine()` and `flush()` do, and why don't you call `flush()` yourself here?
7. `DataOutputStream` wrote 19 bytes. Why is `writeUTF("S001")` 6 bytes and not 4?
8. Reading past the end: what does `FileInputStream.read()` return, what does `BufferedReader.readLine()` return, and what does `DataInputStream.readInt()` do?
9. Why does `TransactionType` carry `isCredit()`, instead of the statement checking the type with `if`s? (Hint: what happens when someone adds a new type?)

## 📝 EST link
Static and transient fields in serialization (output-tracing) · `serialVersionUID` and `InvalidClassException` · byte vs character streams · `FileWriter` / `BufferedWriter` · `DataOutputStream` / `DataInputStream` and the bytes each type takes · `EOFException` vs `read()` returning −1 · try-with-resources · enums with fields and constructors

## Suggested commits
1. `Continue transaction ids after loading saved data`
2. `Add credit flag to TransactionType and statement export`
3. `Offer statement export in the console`
4. `Add M7 checks`, plus D9, E5 and E6 in `DESIGN.md`

Then push and say **"review M7"**. In between, you can ask **"check M7.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U9 20–26 for the experiments, U8 53–54 for `BufferedWriter`, and U8 36–40 for data streams. Then ask for **"M7 hint 1"**.
