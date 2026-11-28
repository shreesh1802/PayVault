# M8 — CSV Import, Backup & Restore

**Phase 2 · Week 2 · ~2 days · Unit 8**

## Goal
Two things every real bank system needs, and both are pure Unit 8 file handling:
1. **Bulk import.** A branch sends a spreadsheet of new customers as a CSV file. PayVault reads it **line by line**, opens an account for every valid row, and **skips and reports** every bad one (a negative amount, a wrong type, a missing PIN, `12abc` as a number) **without stopping**. One bad row must not cost you the other 99.
2. **Backup and restore.** Before anything risky (like an import), copy `data/wallet.dat` byte for byte into `backup/wallet_<date-time>.dat`. If something goes wrong, restore any earlier backup.

You'll write the byte copy **twice**: once the old way, closing streams in **`finally`**, and once with **try-with-resources**. Comparing the two is a classic EST question.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| Byte streams vs character streams | U8 File Handling | 5 |
| `FileReader`, character input | U8 | 46–49 |
| `BufferedReader.readLine()`: returns `null` at the end | U8 | 50–52 |
| `FileInputStream.read()`: returns `−1` at the end | U8 | 16–19 |
| `FileOutputStream.write()` | U8 | 23–25 |
| **Copying a file** | U8 | 26 |
| Exceptions during file operations | U8 | 20 |
| Closing in `finally` | U8 | 21–22 |
| try-with-resources (also with **two** resources) | U8 | 27–29 |
| `BufferedInputStream` / `BufferedOutputStream` | U8 | 30–35 |
| The `File` object: `exists()`, `mkdirs()`, `listFiles()`, "a `File` is not the file itself" | U8 | 42–43 |
| `String.split` | Not in the slides. `"a,b,,".split(",")` gives `[a, b]`: trailing empty parts are **dropped**. `split(",", -1)` keeps them: `[a, b, "", ""]`. You need `-1` to notice a missing last value. | — |
| `record` | Not in the slides (Java 16+). `public record ImportResult(List<String> createdAccounts, List<String> errors) {}` is a small immutable class: Java writes the constructor, the private final fields, the getters `createdAccounts()` / `errors()`, `equals`, `hashCode` and `toString` for you. | — |
| `Files.mismatch(a, b)` | Not in the slides. Compares two files byte by byte; returns **−1** if they're identical. Used in the checks to prove a copy is perfect. | — |

## Files

| File | Package | Kind |
|---|---|---|
| `samples/accounts.csv` | (project root) | **new**, test data, **committed** |
| `ImportResult.java` | `service` | **new** `record` |
| `ImportService.java` | `service` | **new** |
| `BackupService.java` | `service` | **new** |
| `ConsoleApp.java` | `ui` | modified: main menu gets Import, Backup, Restore |
| `Main.java` | — | modified: passes a `BackupService` to the console |
| `DemoChecks.java` | — | add `runM8Checks()` |

## Requirements

### 1. The test file `samples/accounts.csv`
Create it in the project root (next to `pom.xml`), exactly like this. Line 9 is **empty** on purpose.
```
type,name,openingBalance,pin
S,Priya Sharma,3000,5678
C,Kabir Rao,15000.50,1111
S,Bad Amount,-50,2222
X,Wrong Type,100,3333
S,Missing Pin,500
S,Bad Pin,700,12a4
C,Neha Gupta,0,4444

S,  Rohan Das ,2500,9999
S,Bad Number,12abc,1234
S,,500,1234
```

### 2. `ImportResult` (record)
`public record ImportResult(List<String> createdAccounts, List<String> errors) {}`
- `createdAccounts`: e.g. `"S002 Priya Sharma"`
- `errors`: e.g. `"Line 4: Amount must be positive: -50"`

### 3. `ImportService`
- Constructor takes the `WalletService`.
- **`public ImportResult importAccounts(Path csvFile) throws IOException`**:
  - Open `new BufferedReader(new FileReader(csvFile.toFile()))` with try-with-resources.
  - Loop with the classic pattern: `while ((line = reader.readLine()) != null)`, counting line numbers from 1.
  - Skip line 1 (the header) and blank lines (`line.isBlank()`).
  - For every other line, call a private `importLine(line)` inside a `try`. On success, add `"<number> <name>"` to the created list. Catch `IllegalArgumentException | InvalidAmountException` and add `"Line <n>: <message>"` to the errors. **Then carry on with the next line.**
  - A missing or unreadable file is **not** a row error: let the `IOException` propagate (it's declared).
- **`private Account importLine(String line)`**:
  1. `line.split(",", -1)`. Anything other than exactly 4 parts → `IllegalArgumentException("Expected 4 values (type,name,openingBalance,pin) but found 3")`
  2. **`trim()`** every part, and upper-case the type
  3. empty name → `"Name is missing"`
  4. `new BigDecimal(amountText)`: catch `NumberFormatException` → `"Not a number: 12abc"`
  5. `S` → `wallet.openSavingsAccount(...)`, `C` → `wallet.openCurrentAccount(...)`, anything else → `"Unknown account type 'X' (use S or C)"`
  - **Don't re-check** the amount or PIN here: `openSavingsAccount` / `openCurrentAccount` already validate them (through `Validator`), and their messages become the row errors. The rules stay in one place.

### 4. `BackupService`
Constructor: `BackupService(Path dataFile, Path backupFolder)`.

**Copying bytes, written two ways** (both `public static long …(File from, File to) throws IOException`, returning the number of bytes copied):
- **`copyWithFinally`**, the old way:
  - declare `InputStream in = null; OutputStream out = null;` **before** the `try`
  - open `BufferedInputStream(FileInputStream)` and `BufferedOutputStream(FileOutputStream)` inside it
  - copy in a loop with a `byte[4096]` buffer: `while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);`
  - in **`finally`**, close each stream **only if it isn't `null`**
- **`copyWithResources`**: exactly the same copy, but with both streams declared in **one** try-with-resources header, separated by `;`. No `finally`, no `null` checks.

**`public Path backup() throws IOException`**:
- Make a `File` for the backup folder. If it doesn't `exists()`, call `mkdirs()`.
- Name the copy `wallet_` + `LocalDateTime.now()` formatted as `yyyy-MM-dd_HHmmss` + `.dat`. If that file already exists (two backups in the same second), try `…_2.dat`, `…_3.dat`, and so on.
- Copy with `copyWithResources`, and return the new file's path.

**`public List<Path> listBackups()`**:
- `backupFolder.toFile().listFiles()`. **It returns `null` if the folder doesn't exist**, so return an empty list in that case.
- Keep only files ending in `.dat`, sorted **newest first** (by name, reversed; the date-time in the name makes that work).

**`public void restore(Path backupFile) throws IOException`**, in this order:
1. **Check the backup is readable first:** `new FileAccountDAO(backupFile).loadAll()`. A broken backup throws `DataAccessException`, and nothing has been touched yet.
2. **Back up the current data** with `backup()`, in case you picked the wrong one.
3. Copy the backup over the data file.

### 5. `ConsoleApp`
- Add a `BackupService backups` field. The constructor becomes `ConsoleApp(WalletService wallet, BackupService backups)`.
- Main menu: `1. Register   2. Login   3. Import accounts (CSV)   4. Backup   5. Restore   6. Exit`
- **Import:** ask for the file path. If `!file.toFile().exists()` → `❌ No such file: …` (no backup is made). Otherwise make a backup **first** and print `Backup made first: …`, then import, print `✅ Imported 4 account(s):` with each one, then `⚠️ Skipped 6 line(s):` with each error. Catch `IOException`.
- **Backup:** `✅ Backup saved to backup\wallet_2026-11-29_104512.dat`
- **Restore:**
  - list the backups numbered (or print `No backups yet.`)
  - ask `Restore which one? (0 = cancel)`
  - on success, print `✅ Restored … Start PayVault again to load it.` and **end the program**
  - on `IOException | DataAccessException`, print `❌ Restore failed: … (your data was not changed)`
  - **Why end the program?** The wallet in memory still holds the *old* accounts. The next deposit would `save()` them and silently overwrite the backup you just restored.

### 6. `Main`
`new ConsoleApp(wallet, new BackupService(dataFile, Path.of("backup"))).run();`

`backup/` is already in `.gitignore`. **`samples/` is not**: commit `samples/accounts.csv`, it's test data.

## Rules
- ❌ One bad CSV row must never stop the import, and must never be silently ignored: it goes into `errors` with its **line number**
- ❌ No business rules in `ImportService` (amount, PIN): reuse `openSavingsAccount` / `openCurrentAccount`
- ❌ `copyWithResources` and every reader/writer close their streams with try-with-resources; `copyWithFinally` is the **only** place `finally` closes streams, kept for comparison
- ✅ In the copy loop, write **`count`** bytes, not the whole buffer (see viva Q5)
- ✅ Restore checks the backup **before** changing anything

## 🤔 Design decision (D10)
**Should an import with bad rows import the good rows (skip and report), or import nothing at all (all or nothing)?** You implement *skip and report*. In D10, say when *all or nothing* would be the better choice (hint: a file of money **transfers** rather than new accounts), and what M12's database transactions would make easy. Also explain why the import **makes a backup first**, and why restore **ends the program**.

## ✅ Done when

### Part A: `runM8Checks()` in `DemoChecks`
Use a folder `target/m8` (delete it at the start) for every file you create.

| # | Action | Expected |
|---|---|---|
| 1 | New in-memory wallet with Aman (S, 5000, `1234`) and Ritesh (C, 2000, `4321`). Import `samples/accounts.csv` | created: **`S002 Priya Sharma, C002 Kabir Rao, C003 Neha Gupta, S003 Rohan Das`** |
| 2 | Print the errors | exactly **6**, in this order: `Line 4: Amount must be positive: -50` · `Line 5: Unknown account type 'X' (use S or C)` · `Line 6: Expected 4 values (type,name,openingBalance,pin) but found 3` · `Line 7: PIN must be exactly 4 digits` · `Line 11: Not a number: 12abc` · `Line 12: Name is missing` |
| 3 | `accountCount()`, C002's balance, S003's name, C003's history size | **6** · **15000.50** · **`Rohan Das`** (spaces trimmed) · **0** (an opening balance of 0 records nothing, D1) |
| 4 | Import `samples/nope.csv` | `FileNotFoundException` (an `IOException`), caught: the whole file is missing, not one row |
| 5 | A file-backed wallet in `target/m8/wallet.dat` with Aman, and a `BackupService` with folder `target/m8/backup`. Print `exists()` of the backup folder | **false** (no folder yet) |
| 6 | `backup()` | a file `wallet_<date>_<time>.dat`; the folder now exists; same size as `wallet.dat`; `Files.mismatch(backup, data)` → **−1** (identical) |
| 7 | `backup()` again straight away | a second file ending in **`_2.dat`**; `listBackups()` has **2** entries, newest first |
| 8 | `copyWithFinally` and `copyWithResources` from `wallet.dat` to two new files | both return the **same byte count** as the file size, and `Files.mismatch` of the two copies → **−1** |
| 9 | Deposit 1000 into S001 (the file now says 6000.00), then `restore(<the first backup>)` and load the file again | S001 is back to **5000.00**, and there are now **3** backups (restore saved the current state first) |
| 10 | Write `broken` into a file `target/m8/backup/wallet_broken.dat` and try to restore it | `DataAccessException` (`Could not load accounts from …`), and `wallet.dat` is **unchanged** (same size as before) |
| 11 | `copyWithResources` from a file that doesn't exist | `FileNotFoundException` |
| 12 | `runM2Checks()` to `runM7Checks()` | unchanged, 0 `ERROR` lines |

### Part B: the real app
Delete `data/` and `backup/` first.

| # | Run | Do | Expected |
|---|---|---|---|
| 1 | Run 1 | `3`, `samples/accounts.csv` | `Backup made first: backup\wallet_….dat`, then the same 4 imported accounts and 6 skipped lines as Part A |
| 2 | Run 1 | `4` | `✅ Backup saved to backup\wallet_…_2.dat` (or a new time) |
| 3 | Run 1 | `3`, `samples/missing.csv` | `❌ No such file: samples\missing.csv`, and **no** extra backup |
| 4 | Run 2 | `Loaded 6 account(s)`. Log in S001/`1234`, deposit 999, log out, then `5` and pick the backup from step 2 | `✅ Restored … Start PayVault again to load it.` and the program ends |
| 5 | Run 3 | log in S001, option 1 | balance **5000.00**: the deposit of 999 is gone, because it happened after that backup |

## 🎤 Be ready to answer (review + viva)
1. Byte streams vs character streams: which did the import use, which did the backup use, and why?
2. What does `readLine()` return at the end of the file? And `read()`? And `read(byte[])`? Why can't `read()` return `0` to mean "the end"?
3. Why `split(",", -1)` and not just `split(",")`? What goes wrong with `S,Missing Pin,500,` (a trailing comma and an empty PIN)?
4. Compare `copyWithFinally` and `copyWithResources`. Why does the `finally` version need the `null` checks? What happens to `in` if `out.close()` throws in the `finally` version? Does try-with-resources have that problem?
5. Why `out.write(buffer, 0, count)` and not `out.write(buffer)`? What would the copy contain at the end if the file size isn't a multiple of 4096?
6. Why do both copy methods use *buffered* streams, when they already copy 4096 bytes at a time? (Hint: what if you copied one byte at a time with `read()`?)
7. "A `File` object is not the file itself." What does that mean? What does `new File("backup")` do if the folder doesn't exist? What does `listFiles()` return then?
8. Why must restore check the backup *before* copying, back up the current data, and end the program afterwards?
9. Why does a bad row throw an exception that is then caught in the loop, instead of `importLine` returning `null`?
10. What's a CSV row this importer can't handle correctly? (Hint: a name containing a comma.)

## 📝 EST link
Byte vs character streams · `FileReader` / `BufferedReader.readLine()` and `null` · `FileInputStream.read()` and `−1` · copying a file with a buffer (code-writing question!) · closing in `finally` vs try-with-resources (compare, write both) · buffered streams · the `File` class (`exists`, `mkdirs`, `listFiles`, `isFile`) · exceptions during file operations (`FileNotFoundException` ⊂ `IOException`)

## Suggested commits
1. `Add CSV account import with per-line error report`
2. `Add backup and restore with two versions of the byte copy`
3. `Add import, backup and restore to the console menu`
4. `Add M8 checks`, with `samples/accounts.csv`, plus D10 in `DESIGN.md`

Then push and say **"review M8"**. In between, you can ask **"check M8.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U8 50–52 for `readLine()`, U8 26 and 30–35 for the copy, U8 21–22 vs 27–29 for `finally` vs try-with-resources. Then ask for **"M8 hint 1"**.
