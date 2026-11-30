# PayVault — Design Log

A running record of design decisions, experiments and bugs, **written as you build**.
Add an entry whenever you make a choice, hit a bug, or learn something. These notes help you most in the viva.

---

## Decisions

<!-- Template for new decisions:
### D? — <short title>
- **Date:**
- **Decision:**
- **Alternatives considered:**
- **Why:**
-->

### D1 — Record the opening balance as a transaction
- **Date:** 26/11/2026
- **Decision:** When an account is opened with a balance greater than 0, the constructor records it as a `DEPOSIT` transaction with the note "Opening Balance". An account opened with 0 records nothing.
- **Alternatives considered:** Just set `balance` to the opening amount and leave the history empty. That's simpler and gives the history only "real" activity.
- **Why:** The history should fully explain the balance: opening deposit + later deposits − withdrawals = current balance. Without the opening entry, a customer who opened with ₹5000 would see a history that doesn't add up to their balance, and there'd be no record of where that money came from. A zero opening balance isn't recorded because a ₹0 "deposit" carries no information, and `Transaction` amounts should always be real money movements.

### D2 — Order of checks in deposit() and withdraw(): amount → frozen → balance
- **Date:** 26/11/2026
- **Decision:** Both methods run their checks in a fixed order, each one throwing straight away if it fails:
  1. **Amount** (`validateAmount`): null, ≤ 0, or more than 2 decimals → `InvalidAmountException`
  2. **Frozen**: the account is frozen → `AccountFrozenException`
  3. **Balance** (`withdraw` only): amount > `withdrawableAmount()` → `InsufficientBalanceException`

  Only after all checks pass do the balance change and the transaction get recorded. So a frozen account given −100 reports *"Amount must be positive"*, not *"Account is frozen"*.
- **Alternatives considered:**
  - **Frozen first:** a frozen account rejects everything with "frozen", whatever the amount. It's simple and reveals nothing about the account to someone it's locked away from. But it hides the caller's bug: −100 is wrong for *every* account, and the caller only finds out once the account is unfrozen.
  - **Balance before frozen:** this would tell a frozen account's user how much money it lacks, which they shouldn't learn while it's locked. And "insufficient balance" would mislead them: adding money wouldn't fix it, since deposits are blocked too.
  - **Collect all errors and report them together:** useful in forms (M15 validation), but overkill here. One clear reason per failure is enough.
- **Why:** The checks go from the cheapest and most general to the most specific:
  - **Amount** depends only on the input. It needs no account state, and a bad amount is a *programming or input mistake* (that's why it's unchecked). That's a bug to report first, wherever it happens.
  - **Frozen** depends on the account's *state*, not the amount. If the account is frozen, no valid amount can succeed, so there's no point comparing balances.
  - **Balance** needs a *valid* amount (you can't compute a shortfall from null or −100) and an *active* account, so it has to come last.

  **Key rule:** every check runs *before* `balance` is changed or `recordTransaction` is called. A thrown exception stops the method on that line, so a failed operation changes nothing: no balance change and no history entry. Done-when check 12 (3 history entries) proves this.

### D3 — Which exceptions are checked and which are unchecked
- **Date:** 27/11/2026
- **Decision:**
  - **Checked** (`WalletException` and subclasses): `InsufficientBalanceException`, `AccountNotFoundException`, `AccountFrozenException`, `DailyLimitExceededException`
  - **Unchecked** (`RuntimeException`): `InvalidAmountException`, and Java's own `IllegalArgumentException` for adding a duplicate account
- **Alternatives considered:**
  - **Everything checked:** every `deposit` call would have to handle `InvalidAmountException`, even where the amount is a constant like `new BigDecimal("500")` that can never be invalid. The `try`/`catch` blocks would be noise, and people start writing empty `catch {}`s to silence the compiler.
  - **Everything unchecked** (the style of Spring and many modern libraries): less code, but the compiler would no longer remind anyone that a withdrawal can fail for lack of money, and the UI could forget to show that case.
- **Why:** The test is **"whose fault is it, and can the caller recover?"**
  - **Checked = a normal business situation** that a correct program will meet at runtime: a customer really can be short of money, type a wrong account number, or use a frozen account. The caller *must* plan for it (show a message, ask again), so the compiler enforces handling.
  - **Unchecked = a programming mistake** that a correct program never makes: passing `null` or −100 to `deposit`, or registering the same account twice. The fix is to correct the calling code (or validate input earlier, in the UI in M15), not to catch the exception.
  - All checked ones share the parent `WalletException`, so a caller that doesn't care about the details can catch everything with one `catch (WalletException e)`. One that does care can catch the specific subclass first.

### D4 — WalletService finds the account, Account enforces the rules
- **Date:** 27/11/2026
- **Decision:** `WalletService` keeps all accounts in a `HashMap<String, Account>` keyed by account number. Each of its methods only (1) looks up the account with `findAccount`, which throws `AccountNotFoundException` if it's missing, and (2) **delegates** to the account's own method. It contains no amount, frozen or balance checks and catches nothing; checked exceptions propagate to the caller through its `throws` clauses.
- **Alternatives considered:**
  - **A `List<Account>` searched with a loop:** works, but every lookup checks accounts one by one (O(n)), and duplicates aren't easy to detect. A `HashMap` gives O(1) lookup by key and `containsKey` for the duplicate check.
  - **Putting the rules in the service** (`if (account.isFrozen()) throw …` inside `WalletService`): then the rules exist in two places, and anyone calling `account.withdraw()` directly would bypass them.
  - **Catching and printing exceptions inside the service:** the service doesn't know who's calling. A console should print, a JavaFX screen should show an alert (M15). Catching here would hide the failure from the caller.
- **Why:** Each class has one job. `Account` owns its data **and** the rules that protect it (encapsulation), so they can never be skipped. `WalletService` is the single entry point the rest of the app uses: Main now, the UI later, transfers in M3. Keeping it thin means M3 (transfers) and M11 (database) only add new behaviour there, without touching the rules.

### D5 — A transfer checks everything that can fail before any money moves
- **Date:** 27/11/2026
- **Decision:** `WalletService.transfer(from, to, amount)` runs in this order:
  1. validate the amount (`Validator`)
  2. find both accounts
  3. reject a transfer to the same account (`fromNo.equals(toNo)`)
  4. reject a **frozen destination**
  5. `from.transferOut(...)`: source frozen → daily limit → funds → debit
  6. `to.transferIn(...)`: credit

  After step 5 takes the money, **nothing is allowed to fail**. Every check that could fail has already run.
- **Alternatives considered:**
  - **No step 4, relying on `transferIn`'s own frozen check:** the check would still happen, but too late. Transferring ₹100 from S001 into a frozen S002: `transferOut` succeeds and S001 drops by ₹100, then `transferIn` throws `AccountFrozenException`. The exception propagates out of `transfer`, S002 never receives the money, and **₹100 has vanished**. Done-when check 5 proves this doesn't happen: S001 is still 50000.00.
  - **Undo on failure** (catch the exception after the debit and put the money back with another `transferIn`): works for this case, but the undo itself could fail, and the history would show a TRANSFER_OUT that never really happened. Preventing the problem is simpler than repairing it.
  - **Implement transfer as `withdraw()` + `deposit()`:** the history would say WITHDRAWAL/DEPOSIT with no counterparty, so nobody could tell where the money went, and withdrawals don't count towards the daily limit, so the limit could be bypassed.
- **Why:** The rule for M3 is that **money is never created or lost: either both accounts change, or neither does**. Since the debit and the credit are two separate steps, the only safe design in plain Java is to make the second step unable to fail. Step 4 is the one check that belongs to the *destination* but has to run *before* the debit, which is why it lives in `WalletService` and not only in `Account`. Done-when check 11 confirms that the total of all balances (67000.00) is the same before and after.
- **What this still doesn't protect against:** a failure **outside** Java's exceptions, such as the program crashing, the power going off, or the process being killed between step 5 and step 6. S001 would already be debited in memory (and later in the database), and the credit would never happen. Ordering checks can't fix that. It needs a real **transaction**: in M12 the transfer runs inside a database transaction with `setAutoCommit(false)`, and either `commit()` saves both updates together or `rollback()` cancels both (ACID atomicity).

### D6 — Two accounts are equal when their account numbers are equal
- **Date:** 29/11/2026
- **Decision:** `Account` overrides `equals` and `hashCode`, and both use **only `accountNo`**:
  - `equals`: same object → `true`; not an `Account` (or `null`) → `false`; otherwise `accountNo.equals(other.accountNo)`
  - `hashCode`: `Objects.hash(accountNo)`
  So `new SavingsAccount("S001", "Aman", 5000)` and `new SavingsAccount("S001", "Someone Else", 100)` are equal, even though they are two different objects (`==` is `false`).
- **Alternatives considered:**
  - **Don't override at all** (keep `Object`'s versions, which compare memory addresses): then two objects that represent the same bank account count as different. A `HashSet<Account>` could hold "S001" twice, and `contains` would fail for any object except the exact one that was added (see E3).
  - **Compare every field** (number, name, balance, frozen, history): the account would stop being "equal to itself" the moment money moved, which makes no sense for a bank account. Worse, its `hashCode` would **change** after every deposit (next point).
  - **Compare number + holder name:** the name isn't what identifies an account; a holder could be renamed and it's still the same account. The bank's identifier is the account number, and `WalletService` already uses it as the `HashMap` key.
- **Why:**
  - **Identity, not state.** An account *is* its number. The balance, name and history are its **state**, which changes over time, but it's still the same account.
  - **`hashCode` must not change while the object is in a hash collection.** A `HashSet`/`HashMap` stores each object in a "bucket" chosen by its `hashCode` **at the moment it was added**. If `hashCode` used the balance, a deposit would change it, the set would look in the wrong bucket, and `contains(account)` would return `false` for an account that is in the set; you couldn't even `remove` it. `accountNo` is `final`, so the hash can never change.
  - **`equals` and `hashCode` must always be overridden together.** The contract: if `a.equals(b)` then `a.hashCode() == b.hashCode()`. A hash collection first uses `hashCode` to pick the bucket and only then calls `equals` inside it. With `equals` overridden but not `hashCode`, two equal accounts usually get different hash codes, land in different buckets, and are never compared, so the set keeps both.
  - **`instanceof` instead of `getClass()`:** a `SavingsAccount` and a `CurrentAccount` with the same number count as equal. Account numbers are unique across all account types, so this is correct, and it keeps `equals` symmetric for subclasses. (`instanceof` is fine here; M1's "no `instanceof`" rule was about choosing *behaviour*, and `equals` is the standard exception.)

### D7 — Store only a hash of the PIN; "locked" is not "frozen"
- **Date:** 29/11/2026
- **Decision:**
  - Each `Account` stores **only `PinHasher.hash(pin)`**, the SHA-256 of the PIN as a 64-character hex string, and never the PIN itself. To log in, the typed PIN is hashed the same way, and the two **hashes** are compared.
  - **3 wrong PINs in a row lock the account** (`locked = true`). While locked, even the correct PIN is refused; only the bank's `unlock` clears it. A correct PIN resets the counter, so only wrong PINs *in a row* count.
  - **Locked** and **frozen** are two separate flags with separate meanings (see the table below).
- **Alternatives considered:**
  - **Store the PIN as plain text:** simplest, but anyone who can read the data (the M6 save file, a database backup in M10, a log line, a debugger) gets every customer's PIN, and many people reuse their PIN elsewhere.
  - **Encrypt the PIN** (so it can be decrypted later): the system never needs the PIN back, only to *check* it. Encryption needs a key, and whoever steals the key gets every PIN. A hash has no key and can't be reversed.
  - **One flag for both "locked" and "frozen":** then a customer who simply forgot their PIN would also stop receiving their salary, and an admin couldn't tell a security problem from a forgotten PIN.
- **Why:**
  - **A hash is one-way:** easy to compute from the PIN, practically impossible to turn back into the PIN. The same PIN always gives the same hash, so checking still works, and a tiny change gives a completely different hash (`1234` vs `1235` in check 2).
  - **Locked vs frozen:**

    | | Locked (M5) | Frozen (M2) |
    |---|---|---|
    | Caused by | 3 wrong PINs: **automatic**, a security reaction | the **bank's** decision (e.g. a suspicious account) |
    | Blocks | **logging in** | **money movement**: deposit, withdraw, send **and receive** |
    | Can still receive money? | **Yes** (check 8: 5100.00 while locked) | No |
    | Undone by | `unlock()` (the bank, after checking the customer's identity) | `unfreeze()` (the bank) |
  - The lock is the reason the hash is enough in the *running* app: an attacker who tries PINs through the login screen gets only 3 guesses.
- **Known weakness (what a real bank would add):** a 4-digit PIN has only **10,000** possible values. Anyone who steals the stored hashes can hash all 10,000 PINs in a fraction of a second and compare; the login lock doesn't help, because they never use the login screen. Two customers with the same PIN also have the **same** hash. Real systems add:
  - a **salt**: a random value stored per account and mixed into the hash, so equal PINs give different hashes, and a precomputed table of all 10,000 hashes is useless
  - a **slow hash** designed for passwords (bcrypt, scrypt, PBKDF2, Argon2) that takes, say, 100 ms per attempt instead of nanoseconds
  - **hardware security modules** and online-only PIN checks, so the hashes are never in a file an attacker could copy

  For PayVault, plain SHA-256 is enough to demonstrate the idea, and this limitation is documented on purpose.

### D8 — Storage behind a DAO interface; save after every change; storage errors are unchecked
- **Date:** 29/11/2026
- **Decision:**
  - `WalletService` talks to storage only through the **`AccountDAO` interface** (`loadAll()`, `saveAll(...)`). `FileAccountDAO` serializes the accounts to `data/wallet.dat`; `InMemoryAccountDAO` stores nothing (for `DemoChecks`). `Main` chooses which one in a single line.
  - The wallet is **saved after every change** (open, deposit, withdraw, transfer, freeze, unlock, PIN attempts), not once at exit. `login` and `changePin` save in **`finally`**, because a *failed* PIN attempt also changes the account.
  - A save writes to `wallet.dat.tmp` first, then **moves** it over `wallet.dat`.
  - Storage failures are wrapped in **`DataAccessException`**, which is **unchecked** (`extends RuntimeException`) and always carries the original `IOException` / `ClassNotFoundException` as its **cause**.
  - If loading fails at startup, the app **stops** and leaves the file untouched.
- **Alternatives considered:**
  - **`WalletService` reads and writes the file itself:** fewer classes, but then file code (streams, paths, `IOException`) is mixed into the business logic, and moving to MySQL in M11 would mean rewriting `WalletService`. With the interface, M11 adds a `JdbcAccountDAO` and changes one line in `Main`.
  - **Save only when the user chooses Exit:** far fewer writes, but closing the window, a crash or a power cut would lose the whole session, including money that was "transferred". And a customer could get around the PIN lock by making 2 wrong attempts and then killing the program.
  - **Write straight over `wallet.dat`:** if the program dies halfway through the write, the only copy is half-written and can't be loaded. With the temporary file, the worst case is a broken `.tmp` file and the previous complete `wallet.dat`.
  - **A checked `DataAccessException`** (for example under `WalletException`): every method that saves (nearly all of `WalletService`, plus `AuthService`, `Main` and `DemoChecks`) would need `throws DataAccessException`, and callers would be forced to catch something they can't fix.
  - **Start with an empty wallet when the file can't be read:** the app would look fine, but the very first change would call `save()` and **overwrite every real account with nothing**.
- **Why:**
  - **Depend on what something does, not on how it does it.** `WalletService` needs "load the accounts" and "save the accounts". Whether that means a file, a database or nothing at all is the DAO's business. This is the DAO pattern from U11 (64–77): `Account`/`Transaction` are the transfer objects, `AccountDAO` the DAO interface, `FileAccountDAO` the implementation, the file the data source, and `WalletService` the business object.
  - **Checked vs unchecked, the same test as D3: who can do something about it?** "Insufficient balance" is a normal business situation the caller *can* handle (show a message, ask for a smaller amount), so it's checked. "The disk is full" or "the file is corrupt" isn't something a `deposit` caller can fix, so forcing every caller to declare it would only add noise. It's still never hidden: the console's multi-catch reports it (`❌ Could not save…`), and `Main` refuses to start on a bad file. Spring makes the same choice with its own `DataAccessException`.
  - **Chaining keeps the real reason.** `getCause()` tells you *why* (a `StreamCorruptedException`, an `AccessDeniedException`, …), while the message tells you *what* PayVault was doing (`Could not load accounts from data\wallet.dat`).
- **Known limits:**
  - Every save rewrites the **whole** file. That's fine for a few hundred accounts, but a real bank would update one row at a time (M11's database does exactly that).
  - In-memory and on-disk state can briefly differ: if `save()` fails after a deposit, the balance has changed in memory but not on disk. The user sees the error; a database transaction (M12) solves this properly.
  - Changes made by calling `Account` methods directly (instead of through `WalletService`) aren't saved. That's why the console now changes PINs through `wallet.changePin`.

### D9 — After loading, continue ids from the highest saved id
- **Date:** 29/11/2026
- **Decision:** the id counter is **not saved anywhere**. When `WalletService` loads accounts from a DAO, it scans every account's history for the **highest transaction id** and calls `Transaction.continueIdsAfter(highest)`, which sets `nextId = highest + 1`. It only ever moves the counter **forward**, never back. This fixes E4: after a restart, the next deposit is `#6` instead of a second `#1`.
- **Alternatives considered:**
  - **(b) Save the counter in its own file** with `DataOutputStream.writeLong(nextId)`, and read it back at startup with `readLong()`. That's the textbook fix and works most of the time, but it means **two files that must always agree**. They're written one after the other, never together. If the program crashes after `wallet.dat` was saved but before the counter file was, the counter file still says (say) `5`, while `wallet.dat` already contains ids up to `7`. On the next start, ids 5, 6 and 7 are handed out a second time, and the duplicate-id bug is back, but only after a crash, which makes it very hard to find.
  - **(c) Put the counter inside the serialized data** (for example, a wrapper object holding both the accounts and `nextId`, written in the same `writeObject` call): consistent, because it's one file and one write, but it changes the file format, and it still stores a number that can be worked out from the data anyway.
  - **(d) Random or time-based ids** (UUIDs, timestamps): no counter needed at all, but they're long and unreadable (`#7f3e…`), and they lose the "a higher id means newer" property that M4's sorting relies on. E3 also showed that timestamps tie.
- **Why:**
  - **The data already contains the answer.** Every saved transaction carries its id, so the highest one tells us exactly where to continue. A value that can be **derived** from the data should be derived, not stored a second time: a second copy can only disagree with the first.
  - **It can't go wrong after a crash.** Whatever state `wallet.dat` is in, the counter is calculated from that same state.
  - **Never moving backwards** matters because the counter is shared by everything in the JVM. In `DemoChecks`, several wallets are created one after another; if loading a small file reset the counter to a low number, ids already given out to other wallets would be reused (M7 check 3 proves it can't happen).
- **Cost:** loading loops over every transaction once. That's cheap for a desktop wallet, and done only at startup.
- **What a database does (M10):** the `transactions` table will use `id INT AUTO_INCREMENT PRIMARY KEY`. The **database** hands out the next id itself, inside the same transaction that inserts the row, so the question disappears.

### D10 — CSV import skips bad rows and reports them; backup first; restore ends the program
- **Date:** 29/11/2026
- **Decision:**
  - `ImportService` reads the CSV **line by line**. Every valid row opens an account; every invalid row is **skipped** and added to a report with its **line number** (`Line 4: Amount must be positive: -50`). One bad row never stops the rest. The importer doesn't repeat any rules: it calls `openSavingsAccount` / `openCurrentAccount`, whose validation messages become the row errors.
  - A **missing or unreadable file** is not a row error: the `IOException` propagates, and the console reports it. The console checks `exists()` first, so no backup is made for a file that isn't there.
  - The console **makes a backup before every import**.
  - `restore` (1) checks that the chosen backup can actually be loaded, (2) backs up the current data, (3) copies the backup over `wallet.dat`, and then the console **ends the program** and asks for a restart.
- **Alternatives considered:**
  - **All or nothing:** check every row first, and import only if *all* of them are valid. Nothing half-done, but one typo in row 87 of 100 would reject 99 good customers, and the branch would have to fix the file and send it again just to get the good rows in. For **new accounts** the rows are independent of each other, so a partial import is safe and much more useful.
  - **Stop at the first bad row:** the worst of both: a partial import *and* no idea what's wrong with the rows after it.
  - **Skip bad rows silently:** the import looks successful, but customers are missing and nobody knows. Every skipped row must be reported, with enough detail (line number + reason) to fix it.
  - **Restore without checking the backup first:** restoring a broken file would make `wallet.dat` unreadable, and the app would refuse to start (M6) until someone repairs it by hand.
  - **Restore and keep running:** the `WalletService` in memory still holds the *old* accounts. The next deposit would call `save()` and write those old accounts straight over the backup that was just restored, silently undoing the restore.
- **Why:**
  - **Rows are independent, so failures can be too.** Each new account succeeds or fails on its own; nothing about Priya's row depends on Kabir's. Skip-and-report gives the most useful outcome *and* tells the user exactly what to fix.
  - **When all-or-nothing is the right choice:** when rows depend on each other or move money. A CSV of **transfers** (or a salary run) half-applied would leave balances in a state nobody intended. That calls for a **transaction**: apply every row, and if any fails, undo them all. Plain Java objects make "undo everything" hard; M12's database transactions (`setAutoCommit(false)` → `commit()` / `rollback()`) make it a few lines.
  - **Backup before risky work:** an import changes many accounts at once, and the backup is the undo button. It costs a few milliseconds and a small file.
  - **Restore is checked, safe and final:** verify first (nothing is touched if the backup is broken), keep a copy of the current state (in case the wrong backup was picked), and restart (so no stale data in memory can overwrite the restored file).
- **Known limits:**
  - `split(",")` can't handle a value that contains a comma (e.g. `"Rao, Kabir"`). Real CSV allows quoted values with commas inside; a proper CSV library (or a small parser that respects quotes) would be needed.
  - Each imported account triggers its own `save()`, so a 1000-row file rewrites `wallet.dat` 1000 times. Fine for PayVault; a real system would save once at the end, or insert rows into a database (M11).
  - Importing the same file twice opens every account twice (with new numbers), because nothing detects duplicate customers.
  - Backups pile up forever; a real system would keep, say, the last 10.

### D11 — Two log files, a `SECURITY` prefix, levels by seriousness, and no secrets
- **Date:** 30/11/2026
- **Decision:**
  - Every class has its own `static final Logger` named after the class. `LogConfig.setup` configures them all at once on the parent logger `com.payvault`: one-line `SimpleFormatter` output, `setUseParentHandlers(false)`, and two `FileHandler`s opened in **append** mode.
  - **`logs/wallet.log`** is the full **audit trail**: accounts opened, successful deposits, withdrawals and transfers, imports, backups, restores, and every security event. Errors are logged with their exception (`LOG.log(Level.SEVERE, msg, e)`), so the stack trace is in the file.
  - **`logs/security.log`** holds **only security events**: every such message starts with `SECURITY`, and a `Filter` lambda (`record -> record.getMessage().startsWith("SECURITY")`) lets only those through.
  - **Levels by seriousness:** INFO = normal activity and the bank's own admin actions (freeze, unfreeze, unlock); WARNING = something suspicious or refused (a wrong PIN, a login to an unknown account, a frozen-account attempt); **SEVERE** = an account was just **locked**, or data couldn't be loaded or saved; FINE = developer detail (loading, saving), hidden at the normal INFO level.
  - **Never log a PIN or a PIN hash.** Messages contain account numbers, amounts and names only.
  - **Log, then rethrow:** where an exception has to be logged (a frozen account, a wrong PIN), it's caught, logged and thrown again unchanged, so the program behaves exactly as before.
  - Refused withdrawals or transfers for **insufficient funds** aren't logged: they're normal business outcomes, the user is told on screen, and no money moved.
- **Alternatives considered:**
  - **`System.out.println`:** no time, no source, no levels, gone when the console closes, can't be switched off, and it would mix with the menu the user sees.
  - **One log file for everything:** a security reviewer would have to search through every deposit and backup to find the three wrong PINs from last night. A separate file holds exactly what they need.
  - **Select security events by level (≥ WARNING) instead of a prefix:** that would include non-security warnings (skipped CSV lines, a restore) and **miss** security events that are only INFO (`account C001 frozen by the bank`, `S001 unlocked by the bank`). Whether an event is security-relevant is a different question from how serious it is; the prefix answers the first, the level the second.
  - **Logging to the console as well:** log lines would interrupt the menu (E7). The console is for the person using the app; the files are for whoever investigates later.
  - **Overwrite the log on every start** (`append = false`): yesterday's audit trail would be gone each morning.
  - **Log the PIN to help debugging:** log files are read by admins and support staff and copied into backups. D7 keeps PINs hashed precisely so that nobody who reads stored data learns them, and a log line would undo that. Even the **hash** stays out: a 4-digit PIN's hash can be reversed by trying all 10,000 possibilities (D7).
- **Why:**
  - **Different readers, different needs.** The audit trail answers "what happened to this money?"; the security log answers "is anyone attacking us?". Each file is complete for its own question.
  - **One configuration point.** Because loggers form a hierarchy (`com.payvault.service.WalletService` → `com.payvault` → root), handlers set once on `com.payvault` receive every PayVault message, and new classes are covered automatically. `setUseParentHandlers(false)` stops the messages at `com.payvault`, so they never reach the root logger's `ConsoleHandler`.
  - **Two level checks give control.** The logger's level and each handler's level must both allow a message. Switching both to FINE turns on the debug lines without changing any code.
  - **A lock is SEVERE, a wrong PIN a WARNING:** one wrong PIN is usually a typo; three in a row is either a forgotten PIN or an attack, and it has already cut the customer off. That's what an admin should notice first.
- **Known limits:**
  - String messages are built even when their level is switched off (`LOG.fine("Loaded " + …)` still concatenates). For expensive messages, `LOG.fine(() -> …)` (a `Supplier`) only builds the text when it will actually be logged.
  - The log files grow forever. `FileHandler` can rotate them (a size limit and a file count, e.g. `new FileHandler("logs/wallet%g.log", 1_000_000, 5, true)`), and real systems also archive old logs.
  - Anyone who can open the `logs` folder can read the logs. A real bank restricts access and ships logs to a separate, append-only system, so an attacker can't delete the traces.
  - JUL is basic (U10 31–32). Larger projects use SLF4J with Logback or Log4j 2, which add things like per-environment configuration files and asynchronous logging.

### D12 — A MySQL schema that defends itself, a least-privilege user, and credentials outside git
- **Date:** 30/11/2026
- **Decision:**
  - Two InnoDB tables that mirror the Java model:
    - `accounts`: one row per `Account`, with `account_type` (`SAVINGS` / `CURRENT`) telling the subclasses apart
    - `transactions`: one row per `Transaction` **in one account's history**, so a transfer is two rows (`TRANSFER_OUT` on the sender, `TRANSFER_IN` on the receiver), exactly as in Java
  - Money is **`DECIMAL(12,2)`**, read in Java with **`getBigDecimal`**.
  - Transaction ids are **`BIGINT AUTO_INCREMENT`**: the database hands them out.
  - The schema repeats the important business rules as **constraints**:
    - `PRIMARY KEY (account_no)`: no two accounts with the same number
    - `FOREIGN KEY` from `transactions.account_no` to `accounts`: no transaction for an account that doesn't exist
    - `CHECK (amount > 0)`, `CHECK (type IN (…))`, `CHECK (account_type IN (…))`
    - `CHECK` on the balance: Savings never below 0, Current never below −5000.00
  - The app connects as its own MySQL user **`payvault`**, granted only `SELECT, INSERT, UPDATE, DELETE, EXECUTE` on the `payvault` database, **never as `root`**.
  - Connection settings live in **`db.properties`** (ignored by git). Only **`db.properties.example`**, with a placeholder password, is committed.
  - `sql/schema.sql` and `sql/seed.sql` are committed, so the database can be rebuilt from scratch on any computer.
- **Alternatives considered:**
  - **No constraints, "the Java code already checks everything":** true for PayVault's own code, but the database outlives and outnumbers any single program. Someone running SQL in Workbench, a future admin tool, an import script, or a bug in M11's DAO would all write straight to the tables. Without constraints, bad rows go in silently and are found weeks later; with them, the database refuses immediately (M10 checks 7–10: error 1062, 1452, 3819 ×2).
  - **`DOUBLE` / `FLOAT` columns:** binary floating point, the same rounding problems as E1 (`0.1 + 0.2 = 0.30000000000000004`). `DECIMAL(12,2)` stores exact decimal digits, the database's equivalent of `BigDecimal` (amounts up to 9,999,999,999.99).
  - **One row per transfer with `from_acc` / `to_acc`** (the original plan): fewer rows, but it no longer matches the Java model. Every query for "S001's history" would have to look in two columns and work out the direction, and deposits and withdrawals would leave one column empty. One row per account per movement maps 1:1 to `Transaction` and to each account's statement.
  - **Keep generating ids in Java** (D9): with several program instances (or an admin inserting rows by hand), two writers could pick the same "next" id. `AUTO_INCREMENT` is handed out by the database itself, safely, even with many connections at once.
  - **Connect as `root`:** simpler setup, but a single SQL injection or bug could drop tables, read other databases, or create users. The `payvault` user can only change rows in its own database, so even a mistake there can't destroy the schema (least privilege).
  - **Put the password in the Java code or in a committed file:** it would be on GitHub for anyone who can see the repository, forever, because git keeps history even after the line is deleted. A separate ignored file keeps the secret on this computer; the `.example` file documents what's needed without giving it away.
- **Why:**
  - **Defence in depth:** two independent layers check the same rules. Java gives clear, friendly messages (`Amount must be positive: -5`); the database is the last line that **cannot be bypassed** by any program.
  - **Mirror the model:** a table design that matches the classes 1:1 keeps M11's `JdbcAccountDAO` simple (one row ↔ one object), and makes the data easy to inspect in Workbench.
  - **Rebuildable and shareable:** anyone can recreate the database from `sql/schema.sql` + `sql/seed.sql`, and the examiner can see the exact schema in the repository.
- **Known limits:**
  - The balance `CHECK` only knows the **absolute** limits (Savings ≥ 0, Current ≥ −5000). The Savings **minimum balance of ₹1,000** for withdrawals and the **daily transfer limit** depend on history and the operation, so they stay in Java.
  - `failed_pin_attempts`, `locked` and `frozen` are stored, but nothing in the database stops the app from, say, unlocking an account. Security rules about *who* may do *what* stay in Java (and in the logs, D11).
  - `db.properties` is plain text on this computer. Real deployments use environment variables or a secrets manager, and encrypted connections (TLS) to the database.
  - `schema.sql` drops and recreates the tables. That's fine for development, but a real system changes a live schema with **migrations** (e.g. Flyway or Liquibase) that keep the data.

### D13 — `JdbcAccountDAO` saves the whole wallet in one transaction, behind the same interface
- **Date:** 30/11/2026
- **Decision:**
  - `JdbcAccountDAO` implements the **same** `AccountDAO` interface as `FileAccountDAO` (`loadAll`, `saveAll`). `Main` picks one in a single line: `DBConnection.isConfigured() ? new JdbcAccountDAO() : new FileAccountDAO(dataFile)`. `WalletService`, `AuthService` and the console's business logic did **not** change.
  - **Loading** reads every transaction into a map by account number, then every account row, and rebuilds each object with a **restore constructor**: `new SavingsAccount(AccountData)` / `new CurrentAccount(AccountData)` (`protected` in `Account`) and `Transaction.restore(...)`. These copy the stored values exactly: no validation, no new "Opening Balance", and the saved id instead of the counter.
  - **Saving** happens in **one database transaction** (`setAutoCommit(false)` → `commit()`, or `rollback()` on any error):
    1. read the highest transaction id already in the table
    2. for every account: `UPDATE` its row; if `executeUpdate()` returns **0**, `INSERT` it instead
    3. insert only the transactions with an id **above** that highest saved id, with their own ids, as one **batch**
    4. `DELETE` accounts that are no longer in the wallet (removed by `removeEmptyAccounts`)
  - **Every value goes through a `PreparedStatement` parameter**; all SQL is in constants. `SQLException` is logged (SEVERE) and wrapped in `DataAccessException` with its cause.
  - The DAO receives a **`ConnectionFactory`** (`DBConnection::getConnection` for the app, `DBConnection::getTestConnection` for the checks). `DemoChecks` works only on **`payvault_test`**, which it rebuilds from `sql/schema.sql` + `sql/seed.sql` on every run.
  - Backup/Restore stay for file storage only; with MySQL, the console points to `mysqldump` / Workbench.
- **Alternatives considered:**
  - **A row-level DAO** (`updateBalance(accountNo, amount)`, `insertTransaction(…)`, `findById(…)`) called by `WalletService` for each change: far less work per operation (one deposit = one `UPDATE` + one `INSERT`, instead of rewriting every account). But `WalletService` would have to change everywhere it calls `save()`, and `FileAccountDAO` would need the same methods even though a serialized file can only be rewritten as a whole. That breaks D8's "one line in `Main`" promise. It's the right design for a large system, and the natural next step if PayVault grew.
  - **Save without a transaction** (auto-commit on, each statement permanent immediately): if anything fails halfway (here, a name that's too long for its column, in check 8), the accounts before the failure are already written and the rest aren't, leaving a mix of old and new state. With one transaction, a failed save leaves the database exactly as it was (`3 -> 3` rows).
  - **Delete everything and re-insert all rows on every save:** simple, but it would give every transaction a new id each time (or fight `AUTO_INCREMENT`), and briefly leaves the tables empty. Upsert + "only new transactions" changes only what's needed.
  - **`INSERT … ON DUPLICATE KEY UPDATE`** (MySQL's one-statement upsert): shorter, but MySQL-specific. `UPDATE`-then-`INSERT` works on any database and shows how `executeUpdate`'s return value is used.
  - **`INSERT IGNORE` to skip already-saved transactions:** it silently turns other errors (like a `CHECK` violation) into warnings, which would defeat D12. Comparing with the highest saved id never hides an error.
  - **Rebuild accounts with the normal constructors** (`new SavingsAccount(no, name, balance)`): every load would record a fresh "Opening Balance" transaction and validate the balance, so a Current account at −4000 couldn't even be loaded. Loading must restore, not open.
  - **Require MySQL always:** the examiner's laptop (or yours, if the service is stopped) couldn't run the app at all. Falling back to the file when `db.properties` is missing keeps PayVault working everywhere, and shows the DAO switch working in both directions.
  - **Run the checks against the real `payvault` database:** `saveAll` makes the tables match the wallet in memory, so a check wallet with two accounts would delete everyone else's. A separate test database, rebuilt every run, is the only safe option.
- **Why:**
  - **The interface is the contract.** Because `WalletService` only knows `AccountDAO`, moving from a file to MySQL was an implementation detail: new class, one line in `Main`. That's what U11's DAO slides mean by "separating business logic from data access".
  - **All or nothing, again.** D5 made a transfer safe against *exceptions* in memory; the database transaction makes every *save* safe too: either the whole new state is stored, or none of it.
  - **`PreparedStatement` everywhere** removes SQL injection (check 9 vs check 10: 3 rows vs 0), and lets the driver convert `BigDecimal`, `boolean` and `LocalDateTime` correctly.
  - **Recognising new transactions by id works because of D9:** ids only ever grow, and after loading they continue after the database's highest one, so "new" always means "higher than anything saved".
- **Known limits:**
  - Every change rewrites every account row: fine for a demo with a few accounts, wasteful with thousands (see the row-level DAO above).
  - The wallet is still held **in memory**. Two copies of the app running at once would each save their own picture and overwrite each other's changes (the lost-update problem from the race-condition discussion). The database can't prevent that while the app saves whole snapshots; operations would have to run as SQL directly on the rows (`UPDATE … SET balance = balance - ? WHERE … AND balance - ? >= …`), inside transactions. That's M12's topic.
  - If the app crashes **after** changing memory but **before** `save()`, that last change is lost. The database transaction protects the save itself, not the gap before it.
  - `instanceof SavingsAccount` decides the `account_type` column. It's mapping, not behaviour, but a new account type would need this line changed too.

### D14 — A transfer done in SQL: one transaction, rows locked in a fixed order, relative updates
- **Date:** 30/11/2026
- **Decision:** `JdbcTransferDAO.transfer(from, to, amount)` moves money **directly in the database**, inside **one transaction**:
  1. `setAutoCommit(false)`
  2. `SELECT … WHERE account_no IN (?, ?) ORDER BY account_no FOR UPDATE`: read **and lock** both rows, always in account-number order
  3. check the rules on the **locked** data: both accounts exist, neither is frozen, today's `TRANSFER_OUT` total + amount ≤ `Account.DAILY_TRANSFER_LIMIT` (a SQL `SUM`), and amount ≤ `withdrawableAmount()`. The row is turned into a real `SavingsAccount` / `CurrentAccount` with `JdbcAccountDAO.toAccount`, so the ₹1,000 minimum and the ₹5,000 overdraft come from the model, not from duplicated SQL.
  4. debit and credit with **`UPDATE … SET balance = balance + ?`** (−amount, then +amount)
  5. insert the `TRANSFER_OUT` and `TRANSFER_IN` rows (ids from `AUTO_INCREMENT`)
  6. `commit()`, or **`rollback()`** on any exception, then rethrow
  - A `failMidTransfer` switch throws between the debit and the credit, to prove the rollback. An `unsafeTransfer` (read → compute in Java → write, no transaction, no locks) exists **only** to demonstrate the race condition.
  - **The console app keeps its in-memory transfer** (D5), saved by M11's transactional `saveAll`. `JdbcTransferDAO` is a separate, database-centric component, demonstrated by `DemoChecks`.
- **Alternatives considered:**
  - **Auto-commit on** (the JDBC default): every statement is saved on its own, so a crash after the debit keeps the debit and loses the credit. E8 shows it on the real database: ₹500 vanished.
  - **Read the balance, compute the new one in Java, write it back** (`unsafeTransfer`): correct for one user at a time, but two concurrent transfers both read the same old balance and one overwrites the other's update (a **lost update**). M12 check 7: 100 transfers of ₹1 moved only ₹50, and one run destroyed ₹1 (total 6999.00).
  - **Relative updates (`balance = balance + ?`) without `FOR UPDATE`:** the debit itself can no longer be lost, but the **funds check** reads the balance *before* the update, so two transfers could both pass the check and together overdraw the account. The check and the change must happen while the row is locked.
  - **Lock the "from" row first, then the "to" row:** a transfer S001 → C001 and one C001 → S001 at the same time could each hold one lock and wait forever for the other (a **deadlock**; MySQL would kill one of them with an error). Locking both in `ORDER BY account_no` means every transfer takes the locks in the same order, so it can't happen.
  - **Switch the console app to `JdbcTransferDAO` now:** the app holds every account and its history **in memory** (loaded once at start). After a transfer done in SQL, the in-memory accounts would be out of date, and the next `saveAll` would write the **old** balances back over the new ones. Making it work means reloading the affected accounts after every operation, and reconciling the database's `AUTO_INCREMENT` ids with Java's id counter (D9). That's a redesign of `WalletService`, too big for the remaining time, and `FileAccountDAO` couldn't offer it at all.
  - **Higher isolation levels** (e.g. `SERIALIZABLE` for the whole connection): would also prevent the race, but with more blocking and more aborted transactions. Locking exactly the two rows involved is precise and cheap.
- **Why:**
  - **Atomicity (the A in ACID):** the debit, the credit and both history rows are one unit: all four happen, or none do (check 2: still 4000.00 / 3000.00 after the simulated crash).
  - **Isolation (the I):** while one transfer holds the two rows, another one touching either row **waits**, then sees the updated balance (check 8: exactly 4900.00 / 2100.00 and 202 rows, every run).
  - **Consistency (the C):** the total money stays 7000.00 in every check, and the schema's `CHECK` constraints (D12) still apply to every `UPDATE`.
  - **Durability (the D):** after `commit()`, MySQL (InnoDB) keeps the change even if the program or the computer crashes a moment later.
  - **The rules live in one place:** `withdrawableAmount()` is reused on the locked row, so the transfer in SQL obeys exactly the same Savings and Current rules as the Java transfer.
- **Known limits:**
  - Two transfer paths now exist (in memory for the console, in SQL in `JdbcTransferDAO`). A production system would have **one**, the database-centric one, with `WalletService` reading accounts on demand instead of keeping them all in memory.
  - Holding row locks makes other transfers on the same accounts wait. Transactions must stay short; never wait for user input (like a confirmation dialog) while holding a lock.
  - `JdbcTransferDAO` doesn't write the application logs' audit details beyond one INFO line, and doesn't update the in-memory model; that's by design here (it isn't wired into the console).

### D15 — Monthly interest as a stored procedure, a scrollable report, and `reload()` afterwards
- **Date:** 30/11/2026
- **Decision:**
  - Monthly interest is applied by a **stored procedure** in MySQL, `apply_monthly_interest(IN annual_rate, OUT credited)` (`sql/procedures.sql`). In **one transaction** it inserts an `INTEREST` row for every eligible Savings account and adds the same amount to its balance: interest = `ROUND(balance × rate ÷ 12, 2)`, only if it's > 0 and the account isn't frozen. It returns the number of credited accounts through the OUT parameter.
  - The procedure enforces **"once per calendar month"** itself: if an `INTEREST` row already exists this month, it raises `SIGNAL SQLSTATE '45000'`. An `EXIT HANDLER` rolls back and re-raises any error.
  - Java calls it with a **`CallableStatement`** (`{call apply_monthly_interest(?, ?)}`): `setBigDecimal` for IN, `registerOutParameter(2, Types.INTEGER)` before `execute()`, `getInt(2)` after. Java passes **`SavingsAccount.ANNUAL_RATE`**, so the rate has one source of truth. SQLState 45000 becomes a checked `WalletException` (with the `SQLException` as its cause); anything else becomes a `DataAccessException`.
  - After the procedure, the console calls **`WalletService.reload()`**, which re-reads every account from the DAO and continues the transaction ids after the highest one.
  - The admin report uses a **`TYPE_SCROLL_INSENSITIVE`, `CONCUR_READ_ONLY`** `ResultSet`: `last()` + `getRow()` for the row count, `beforeFirst()` + `next()` for the first n rows, and `afterLast()` + `previous()` for the last n, newest first.
  - The Admin menu works only with MySQL storage (with the file, there's no database to run the procedure in).
- **Alternatives considered:**
  - **Calculate the interest in Java** (load every account, `calculateInterest()`, `deposit`, `saveAll`): it reuses the Java model, but every account travels to Java and back. With M11's DAO, it also rewrites every account row for a single change, and nothing stops two admins from applying interest twice in the same month. The procedure does the whole job in **one round trip, in one transaction**, next to the data.
  - **Two separate SQL statements sent from Java** (an `INSERT … SELECT` and an `UPDATE`) inside a JDBC transaction: almost as good, but the "once per month" check and the two statements would live in Java, so any other tool (Workbench, a scheduled job) could apply interest without the check. Inside the procedure, the rule applies to **every** caller.
  - **Enforce "once per month" in Java only:** a second program, or someone running `CALL` in Workbench, would bypass it. `SIGNAL` makes the database refuse, whoever asks (the same defence-in-depth idea as D12).
  - **Return the count with a `SELECT` (a result set) instead of an OUT parameter:** works, but the OUT parameter shows exactly what the U11 slides on `CallableStatement` describe, and it's the natural way for a procedure to return a single value.
  - **Don't reload, just restart the app** (as after a restore in M8): clumsy for an admin task that runs while customers are using the app. And **don't reload at all** would be a real bug: the wallet in memory would still hold the old balances, and the next `saveAll` (any deposit) would write them **back over the interest**, silently undoing it.
  - **A forward-only `ResultSet` + `COUNT(*)` + a second query for the last rows:** works, and is cheaper on huge tables, but needs several queries. The scrollable result set does it in one query, and demonstrates `last`, `getRow`, `beforeFirst`, `afterLast` and `previous` (U11 45–50).
  - **`TYPE_SCROLL_SENSITIVE`:** it would try to reflect other connections' changes while scrolling, which a report doesn't need (and MySQL's driver doesn't really support it). A report should be a consistent **snapshot**, which is what "insensitive" means.
- **Why:**
  - **Bulk work belongs next to the data.** One `CALL` replaces loading, computing and saving every Savings account. The database runs both statements in one transaction, so either every eligible account gets its interest and its history row, or none does.
  - **The same answer as Java.** The procedure uses the same rate and the same rounding as `calculateInterest()` (`ROUND(…, 2)` is half-up for positive amounts, like `RoundingMode.HALF_UP`). `DemoChecks` M13 confirms it: 16.67 and 10.00 from both.
  - **Errors cross the boundary cleanly.** `SIGNAL SQLSTATE '45000'` becomes an `SQLException` in Java with that SQLState and message, so the console can show `❌ Interest has already been applied this month`.
  - **`reload()` keeps memory and database in step** whenever the database is changed directly, which is the simple answer to D14's "stale memory" problem.
- **Known limits:**
  - **Business logic in two languages:** the interest formula now exists in Java (`calculateInterest`) **and** in SQL. If the rate rule changed (say, tiers), both would need changing; the `DemoChecks` cross-check is what catches a mismatch.
  - Stored procedures are **MySQL-specific** SQL, harder to debug (no breakpoints in IntelliJ) and harder to unit-test than Java.
  - "Once per month" is based on `CURRENT_DATE` on the database server. The month boundary depends on the server's clock and time zone.
  - `reload()` replaces every account object in memory. Any `Account` reference the console was still holding (e.g. a logged-in customer's) now points to an old copy until the next login. The Admin menu is only reachable from the main menu, when no customer is logged in, so it's not a problem here.
  - A scroll-insensitive `ResultSet` may hold the whole result in memory (MySQL Connector/J reads it all). Fine for a report on a few thousand rows, but for millions you'd use `LIMIT` / `ORDER BY … DESC LIMIT` queries instead.

### D16 — The JavaFX GUI: one Stage, one small class per screen, callbacks between them
- **Date:** 30/11/2026
- **Decision:**
  - A second front end next to the console, in the package `com.payvault.ui.fx`. It uses the **same** `WalletService`, `AuthService` and DAOs, so no business logic changed for the GUI.
  - **`PayVaultApp extends Application`** owns the lifecycle and the single window:
    - `init()` sets up logging and loads the wallet (MySQL or file, the same one-line choice as `Main`), **without any UI code**
    - `start(Stage)` shows the login scene, or an error `Alert` if loading failed
    - `stop()` logs the shutdown
  - **One `Stage`, changing `Scene`s:** `showLogin()` and `showWelcome(account)` each build a new scene and put it on the same stage.
  - **One small class per screen** (`LoginView` with a `GridPane`, `WelcomeView` with a `VBox`). Each builds its own nodes and offers `getRoot()`. A view **doesn't know the other views or `PayVaultApp`**: it receives **callbacks**, `Consumer<Account> onSuccess` and `Runnable onLogout`, which `PayVaultApp` fills with method references (`this::showWelcome`, `this::showLogin`).
  - Screens are built **in Java code**, not FXML.
  - A separate **`FxLauncher`** class (a plain `main` calling `Application.launch(PayVaultApp.class)`) starts the app; `pom.xml`'s `javafx-maven-plugin` points to it.
  - Login errors are shown **in a red `Label` on the form**, not in pop-ups; an `Alert` is used only when the whole app can't start.
- **Alternatives considered:**
  - **One big `start()` method building every screen:** works for one screen, but quickly becomes hundreds of lines mixing layout, event handling and navigation. Small view classes keep each screen readable on its own.
  - **Views calling `PayVaultApp` directly** (e.g. `app.showWelcome(account)`): simpler at first, but every view then depends on the application class, and can't be reused or tested without it. With callbacks, `LoginView` only says *"login succeeded, here's the account"*, and whoever created it decides what happens next.
  - **A new window (`Stage`) per screen:** windows would pile up and have to be closed by hand; the login → dashboard flow is one window whose content changes. Separate stages are kept for real **dialogs** (M16's transfer dialog, as a modal secondary stage).
  - **FXML + Scene Builder:** separates the layout into XML and is common in industry, but adds a second language, controllers wired by annotations, and a visual tool. Building nodes in Java matches how the U12/U13 slides teach JavaFX, and every layout call (`GridPane.add(node, col, row, colSpan, rowSpan)`) stays visible in the code for the viva.
  - **Load the data in `start()`:** it would work, but slow loading (a database over the network) would delay the first window, and `init()` exists for exactly this kind of preparation. The rule is the reverse: `init()` may prepare data, **only** `start()` (on the JavaFX Application Thread) may build UI.
  - **Pop-up `Alert`s for every login error:** each wrong PIN would need a click to dismiss. An inline message is faster to read, and stays visible next to the field it's about.
  - **Making `PayVaultApp` the `main` class:** from a normal classpath, Java refuses to start a class that extends `Application` unless JavaFX is on the module path (*"JavaFX runtime components are missing"*, hit in the prototype). A small launcher class avoids it without introducing modules.
- **Why:**
  - **Layered architecture, again.** The GUI is only a new top layer: it collects input, calls `AuthService.login`, and shows the result or the exception's message. The rules (PIN lock, hashing, logging) are reused unchanged, which is why the GUI took four small classes and no changes below `ui`.
  - **Separation of concerns inside the UI:** `PayVaultApp` = lifecycle + navigation; each view = layout + its own events. Adding M15's dashboard means a new `DashboardView` and one new `showDashboard` method, not editing the login screen.
  - **The threading rule is built in:** loading happens on the launcher thread in `init()`, while every node is created and changed on the JavaFX Application Thread (U12 slide 7).
  - **Two styles of handler on purpose:** the Log in button uses a **lambda** (`event -> login()`) and the Log out button an **anonymous `EventHandler<ActionEvent>`**, to show they're the same thing written two ways.
- **Known limits:**
  - Long operations (a slow database) still run **on** the JavaFX Application Thread when a button is clicked, so the window would freeze until they finish. A real app would move them to a background `Task` and update the UI with `Platform.runLater`.
  - The views are built in code without CSS yet; styling comes in M17 (`styles.css`).
  - The GUI and the console must not run at the same time on the same data: each keeps its own copy of the wallet in memory (the D13 / D14 limitation).
  - `WelcomeView` is temporary: M15 replaces it with the dashboard.

### D17 — The dashboard: one BorderPane with a swappable centre, and a history search driven by a listener
- **Date:** 30/11/2026
- **Decision:**
  - After login, `PayVaultApp.showDashboard(account)` puts a **`DashboardView`** on the stage (820 × 520). `WelcomeView` is gone.
  - `DashboardView` is a **`BorderPane`**:
    - **top:** an `HBox` with the holder's name and account, an empty `Region` that grows (`HBox.setHgrow`), and **Log out** (still the anonymous `EventHandler<ActionEvent>`)
    - **left:** a `VBox` menu with **Overview** and **History** (lambda handlers)
    - **center:** the current page, replaced with `root.setCenter(...)`
    - **bottom:** a status `Label`
  - **Pages are rebuilt on every menu click.** `showOverview()` builds a new `VBox` (balance card, withdrawable amount, last five transactions), and `showHistory()` builds a new `HistoryView`.
  - The balance card is a **`StackPane`**: a rounded `Rectangle` added first, then a `VBox` of labels on top of it.
  - `HistoryView` shows a **`TableView<Transaction>`**. Simple columns use `PropertyValueFactory` (`id`, `type`, `counterparty`, `note`); computed ones (the formatted date, the signed amount) use a lambda that returns a `ReadOnlyStringWrapper`.
  - **Search:**
    - an anonymous **`ChangeListener<String>` on `searchField.textProperty()`** calls `filter(newValue)` on every keystroke
    - `filter` rebuilds an `ObservableList` (`shown`, the table's items) from the full, never-modified list (`all`), matching type, note, counterparty or amount, ignoring case
  - A second listener, a lambda on `selectedItemProperty()`, reports the selected row.
  - `HistoryView` reports to the status bar through a **`Consumer<String>`** (`status::setText`). It doesn't know `DashboardView` exists.
- **Alternatives considered:**
  - **A new `Scene` per page:** the top bar, menu and status bar would have to be rebuilt (or shared) for every page, and the window could change size. A `Scene` change suits a whole different screen (login ↔ dashboard, D16); inside the dashboard only the **centre** changes, which is exactly what a `BorderPane` region is for (one child per region, `setCenter` replaces it).
  - **Build each page once and keep it:** switching back to History would keep the search text and selection. But the Overview balance and the history would be **stale** after a change to the account (M16's transfer). Rebuilding costs a few milliseconds and is always correct.
  - **A Search button with a handler:** the user would have to click after typing. The search reacts to a **property changing** (the text), not to a one-off event, so a **listener** is the natural fit (U13 slide 18: handler = a specific event, listener = observes a property).
  - **`FilteredList` + `setPredicate`:** JavaFX's own way. It wraps the list and re-filters without copying, and is what I'd use in a real app. The manual loop was chosen here because it uses only what the slides and U7 cover (`ObservableList`, a `for` loop, `contains`), and every step is visible for the viva.
  - **Passing the status `Label` into `HistoryView`:** simpler, but `HistoryView` would then depend on how the dashboard displays messages. With a `Consumer<String>`, it only says *"here's a status message"*; the dashboard decides it goes in the status bar (the same callback idea as D16).
  - **`PropertyValueFactory` for every column:** it can only show a getter's raw value. A formatted date (`30-11-2026 14:05`) and a `+`/`-` amount need computing, hence the lambdas.
- **Why:**
  - **Layouts nested inside layouts** (the scene graph, U12 8–11): `BorderPane` for the frame, `HBox` for the bar, `VBox` for the menu and pages, `StackPane` for the card. Each container does one job.
  - **Observer pattern twice:** the `TableView` watches the `ObservableList` (so changing `shown` updates the table with no `refresh()`), and our listeners watch the text and selection properties.
  - **Still only the UI layer.** The dashboard only **reads** the account (`getBalance`, `withdrawableAmount`, `getRecentTransaction`, `getHistoryNewestFirst`); nothing below `ui` changed.
  - **One anonymous handler (Log out) and one anonymous listener (search)**, with lambdas elsewhere, so both forms can be compared in the viva.
- **Known limits:**
  - **The Amount column sorts as text**, because its cell value is a `String` (`+500.00`). Strings compare character by character, so `+2000.00` sorts before `+500.00` (`'2'` < `'5'`), and every `+` amount comes before every `-` one (`'+'` < `'-'`). A fix would make the column's value the `BigDecimal` and format it in a cell factory.
  - The filter runs on **every keystroke** and copies the matching rows. Fine for hundreds of rows; with 100,000 it would lag, and a `FilteredList` or a short delay (`PauseTransition`) before filtering would help.
  - Rebuilding History resets the search text and selection when you switch pages.
  - The selection listener receives `null` when the filter removes the selected row, so it has to check for it.
  - `TableView.CONSTRAINED_RESIZE_POLICY` is deprecated in newer JavaFX versions (still works in 21).

### D18 — Transfers in the GUI: a modal window, live validation, and the service has the last word
- **Date:** 30/11/2026
- **Decision:**
  - **The window:** a **Transfer…** button in the dashboard menu opens a `TransferDialog`, a **secondary `Stage`**:
    - `initOwner(dashboard window)` and **`Modality.APPLICATION_MODAL`**, opened with `showAndWait()`
    - a `GridPane` form: To account, Amount, and Cancel / Send
  - **Live validation:** two lambda `ChangeListener`s on the fields' `textProperty()` show feedback as you type, such as `→ Ritesh (CurrentAccount)` or `Max transferable: ₹4000.00`. **Send stays disabled** until both fields are valid.
    - **Max transferable** = the smaller of `withdrawableAmount()` and what's left of the daily limit.
  - **The four validation types (U13 24–25)** live in two methods, `recipientProblem` and `amountProblem`, which return the problem text or `null`:
    - **empty:** a blank field
    - **numeric:** `new BigDecimal(text)` throws `NumberFormatException`
    - **range:** the amount must be above 0, have at most 2 decimals, and be no more than the max
    - **format:** the account number must match the regex `^[SC]\d{3}$`
  - **`send()`, in order:**
    1. validates **again** with the same two methods
    2. shows a **CONFIRMATION** alert (`Optional<ButtonType>`); anything but OK cancels
    3. for **₹10,000 or more**, asks for the PIN again in a **`TextInputDialog`** (`Optional<String>`) and checks it with **`auth.login(...)`**
    4. calls **`wallet.transfer(...)`**
    5. shows an **INFORMATION** alert, closes the window, and runs `onSuccess` (the dashboard rebuilds Overview)
  - **Errors** are **ERROR alerts** with the exception's own message. The catches go from most specific to least:
    - `IncorrectPinException`
    - `AccountLockedException` (also closes the window and runs `onLocked`, which logs out)
    - `WalletException` (the transfer is refused)
    - `InvalidAmountException`
  - `TransferDialog` knows neither `DashboardView` nor `PayVaultApp`: it gets the owner `Window` and two `Runnable` callbacks (D16 again).
- **Alternatives considered:**
  - **A transfer page in the dashboard's centre (D17):** the user could click away halfway through, or open History while a half-filled transfer sits there. A transfer is a short task that should be finished or cancelled, so a **modal** window fits.
  - **`WINDOW_MODAL` or `NONE` (U12 33):** with `NONE`, the user could open several transfer windows and keep using a dashboard that shows an old balance. `WINDOW_MODAL` blocks only the owner window; PayVault has only one main window, so `APPLICATION_MODAL` is the clearest choice.
  - **A custom `Dialog<T>` (U13 38):** neater for returning a result, but more API to learn. A `Stage` with a `GridPane` reuses what M14 already uses, and shows "secondary stage + modality" directly for the EST.
  - **Validating only on Send:** works, but the user finds mistakes one click at a time. Listeners give feedback **while typing** (handler vs listener, U13 18).
  - **Trusting the disabled button and skipping the check in `send()`:** a disabled button is only UI state. A later change or a missed listener case could enable it, so `send()` checks again.
  - **Re-implementing the money rules in the UI:** the live checks look like the rules (minimum balance, overdraft, daily limit), but they are only **hints**. `WalletService.transfer` (via `Account.transferOut`) makes the **final** decision, as it does for the console. Frozen accounts, for example, are checked only there.
  - **`account.verifyPin(pin)` for the large-transfer PIN:** it would check the PIN, but skip the `SECURITY` logging in `AuthService`. With `auth.login`, a wrong PIN here counts toward the lock and appears in `security.log`, exactly like at login.
  - **A red `Label` for transfer errors, as on the login form (D16):** login errors are about a field the user is looking at. A refused transfer (frozen account, daily limit) is a **result** of a confirmed action, and an alert makes sure it's noticed.
  - **Adding a note to transfers:** `WalletService.transfer(from, to, amount)` has no note parameter. Adding one would change the service, `Account.transferOut`, the JDBC transfer and the schema, which is too much for a UI milestone.
- **Why:**
  - **Layered architecture, again.** The GUI collects and checks input for early feedback, but the rules stay in the model and service. The console and the GUI enforce exactly the same rules.
  - **The exception hierarchy pays off.** One `catch (WalletException e)` covers insufficient balance, the daily limit, frozen accounts, not-found accounts and same-account transfers, each with its own message from M2. Only the cases that need a different **action** (wrong PIN, locked) get their own `catch`, and they must come **before** `WalletException`, or the compiler reports them as unreachable.
  - **Every Unit 13 feedback type in one place:** a label hint, CONFIRMATION, ERROR and INFORMATION alerts, and a `TextInputDialog`.
- **Known limits:**
  - **`TextInputDialog` shows the PIN as plain text.** A custom `Dialog` with a `PasswordField` (U13 38) would hide it.
  - **Max transferable is worked out once,** when the window opens. If the console transferred money in the meantime (the D13 / D14 two-copies problem), the hint is out of date; the service still refuses correctly.
  - **The ₹10,000 threshold is a constant in the UI,** not a bank rule in the service, so the console doesn't ask for the PIN again.
  - **Cancelling the PIN dialog** leaves the transfer window open with no message; the user simply tries again or cancels.
  - **The transfer runs on the JavaFX Application Thread** (D16), so a slow database would freeze the window briefly.
  - **No ChoiceDialog yet:** choosing Savings or Current at registration comes in M17.

### D19 — Finishing the GUI: registration, the admin screen, notifications, one stylesheet and a clean shutdown
- **Date:** 30/11/2026
- **Decision:**
  - **Registration:**
    - an **Open an account…** link on the login screen first shows a **`ChoiceDialog<String>`** (Savings / Current, `Optional<String>`)
    - then a modal **`RegisterDialog`** asks for name, opening balance, PIN and PIN again
    - on **Create** it checks **every** field, **collects all the problems in a `List<String>`**, and shows them together in one red label
    - if there are none, it calls `openSavingsAccount` / `openCurrentAccount`, and an INFORMATION alert gives the new account number
  - **Admin screen:**
    - a **Bank admin** link opens `AdminView`, a `BorderPane` with a `TableView<Account>` (account, holder, type, balance, status)
    - a **selection listener** enables only the buttons that make sense for the selected row: Freeze (not frozen), Unfreeze (frozen), Unlock (locked)
    - **Freeze asks for confirmation**; unfreeze and unlock don't
    - bank actions: **Apply monthly interest** (the stored procedure, then `wallet.reload()`, D15) and **Transaction report** with MySQL; **Back up now** with file storage. The buttons that don't apply are disabled.
  - **Notifications** (U13 39–40): a `Notification` class wraps a `Label` (slide 40's green look) and hides it after **3 seconds** with a **`PauseTransition`**. It's used for routine successes:
    - `C001 frozen ✓`
    - `Interest credited to 2 account(s) ✓`
    - `Backup saved ✓`
    - `Statement exported ✓` (the dashboard's new **Export statement** button)
  - **One stylesheet:**
    - every colour and style lives in `src/main/resources/styles.css`, with style classes such as `title`, `error`, `hint`, `ok`, `notification`, `top-bar`, `menu`, `card`, and `:hover` on the menu buttons
    - a small `Styles` helper adds the stylesheet to every `Scene` and switches a label between `hint` / `error` / `ok`
    - no `setStyle(...)` is left in `ui/fx`
  - **`stop()`, in order:**
    1. in file mode, an **automatic backup**
    2. the last INFO line, `PayVault GUI closed`
    3. **every log handler closed** (flushed, `.lck` files released)
    - no UI at all
- **Alternatives considered:**
  - **One feedback style everywhere:** U13 slide 39 separates them on purpose.
    - A **dialog/alert** interrupts, so it's for things the user must decide (confirm a freeze, a transfer) or must not miss (errors).
    - A **notification** doesn't interrupt, so it's for "done" messages after an action the user already chose.
    - An alert for every "frozen ✓" would mean an extra click each time.
  - **Live validation in the registration form, as in the transfer window (D18):**
    - possible, but a four-field form would show half-typed errors while the user is still filling it in
    - checking on Create and listing **everything** at once lets the user fix all problems in one go. This is the "collect all errors" option set aside early in this file as "useful in forms".
    - login keeps one message (D16): it has only two fields, and for security it shouldn't say more than necessary.
  - **A `ComboBox` or `RadioButton`s for the account type inside the form:** works, and needs one window fewer. The plan uses a `ChoiceDialog` to show the third kind of dialog from U13 37; asking first also lets the form title say which account is being opened.
  - **Leaving every admin button enabled and showing an error after the click** (e.g. "C001 isn't locked"): simpler, but the user learns by failing. Disabling buttons from the selection listener shows what's possible **before** clicking.
  - **Inline `setStyle` (U13 40's way):** fine for one label, but the same red was written in four places. With a stylesheet, a new colour scheme is one file, the Java code is about structure only, and `:hover` (impossible with inline styles) works.
  - **`Thread.sleep(3000)` to hide the notification:** it would run on the **JavaFX Application Thread** and freeze the whole window for 3 seconds (U12 7). A background thread could sleep, but would then need `Platform.runLater` to touch the label. `PauseTransition` waits without blocking and runs `setOnFinished` on the right thread.
  - **An admin password:** stays out, the same as the console's Admin menu. A real bank needs it (see Known limits); doing it properly means admin users, hashed passwords and roles, which is a milestone of its own.
  - **A backup in MySQL mode too:** `BackupService` copies `wallet.dat`, which MySQL doesn't use. MySQL is backed up with its own tools (`mysqldump`), not by the app.
- **Why:**
  - **Feature parity with the console, without new business logic.** Every new GUI action calls a method that already existed (`openSavingsAccount`, `freeze`, `unfreeze`, `unlock`, `applyMonthlyInterest`, `transactionReport`, `exportMonthlyStatement`, `backup`). The layered design from M1 means the GUI is finished without a single change below `ui`.
  - **The right feedback for each moment**, covering every row of U13's summary (slide 44):
    - handling: buttons
    - listening: the selection and text listeners
    - validation: registration and transfer
    - alerts: confirm and error
    - dialogs: `ChoiceDialog`, `TextInputDialog`
    - notifications: `Notification`
  - **`stop()` does the cleanup `init()` set up:** logging opened in `init()` is closed in `stop()`, and the data is backed up when the window closes, which is the lifecycle used as intended (U12 25–27).
- **Known limits:**
  - **No admin password:** anyone at the login screen can freeze accounts or apply interest. All admin actions are logged (`SECURITY` lines in `security.log`), but nothing prevents them.
  - The admin and a customer can't use the app at the same time in one window; leaving the admin screen goes back to login.
  - `stop()` runs only when the app closes normally (the window's ✕ or `Platform.exit()`). Stopping the process in IntelliJ, or a crash, skips the automatic backup and the last log line.
  - The report always shows the first **5** transactions; the number isn't configurable in the GUI.
  - `RegisterDialog` lets a Savings account open with less than its ₹1000 minimum balance, because the model allows it (the minimum only limits withdrawals). The UI doesn't add a rule the service doesn't have.
  - `TableView.CONSTRAINED_RESIZE_POLICY` is deprecated (D17); it still works in JavaFX 21.

---

## Experiments

<!-- Template for new experiments:
### E? — <what you tried>
- **Date:**
- **What I expected:**
- **What actually happened:**
- **What I learned:**
-->

### E1 — Adding 0.1 + 0.2 with double vs BigDecimal
- **Date:** 26/11/2026
- **What I expected:** `0.3` from all three lines.
- **What actually happened:**
  ```
  0.1 + 0.2                                        → 0.30000000000000004
  new BigDecimal("0.1").add(new BigDecimal("0.2")) → 0.3
  new BigDecimal(0.1)                              → 0.1000000000000000055511151231257827021181583404541015625
  ```
- **What I learned:** `double` stores numbers in binary, and 0.1 has no exact binary form, so tiny errors appear even in simple sums. That's why PayVault uses `BigDecimal` for all money. The third line shows that `BigDecimal` only helps if it's built from a **String**: the `double` constructor copies the already-inaccurate binary value. So money values are always written as `new BigDecimal("...")`.

### E2 — Depositing 10.500 shows a balance of 5010.500
- **Date:** 27/11/2026
- **What I expected:** S001 (opened with 5000) would show `5010.50` after depositing `10.500`, since `10.500` and `10.50` are the same amount.
- **What actually happened:**
  ```
  balance after deposit 10.500        → 5010.500
  withdraw 4500 → shortfall message   → short by ₹489.500
  ```
- **What I learned:** A `BigDecimal` stores two things: the digits and a **scale** (the number of digits after the point). `10.500` has scale 3, and `add`/`subtract` keep the larger scale, so the 3 decimals spread into the balance and everything computed from it. It's the same reason `new BigDecimal("2.0").equals(new BigDecimal("2.00"))` is `false` (different scales) while `compareTo` returns 0 (same value). Fix: after `validateAmount` has guaranteed ≤ 2 real decimals, normalise the amount once with `setScale(2)`. That can't lose digits, so no `RoundingMode` is needed, and every balance and transaction stays at exactly 2 decimals. **Fixed (27/11/2026):** `deposit` and `withdraw` call `amount = amount.setScale(2)` right after `validateAmount`, and the constructor stores `openingBalance.setScale(2)` as the balance (and records that same value in the opening transaction). Running `Main` now gives `5010.50`, `489.50` and `-5000.00`.

### E3 — Two "S001" objects in a HashSet, and timestamps that tie
- **Date:** 29/11/2026
- **Part A: `HashSet` before and after `equals`/`hashCode`**
  - **What I expected:** the set would notice that both objects are account S001 and keep only one.
  - **What actually happened** (two `new SavingsAccount("S001", …)` objects with different names and balances):
    ```
    without equals/hashCode (commit c15dc43):  equals → false | HashSet size → 2 | set.contains(other S001) → false
    with equals/hashCode (M4):                 equals → true  | HashSet size → 1
    ```
  - **What I learned:** by default, `equals` is inherited from `Object` and is the same as `==`: it compares **memory addresses**, not content. The `HashSet` had no way of knowing the two objects mean the same account, so it kept both. Once `equals` says "same number = same account" and `hashCode` gives both the same hash, the set puts them in the same bucket, compares them, and rejects the duplicate. (See D6.)
- **Part B: ordering transactions by timestamp**
  - **What I expected:** every transaction gets a different `LocalDateTime.now()`, so sorting by timestamp gives the true order.
  - **What actually happened:** in a loop of 1000 back-to-back `LocalDateTime.now()` calls, **999 returned exactly the same value** as the previous call. An early version of "newest first" sorted by timestamp and put `#4 DEPOSIT 500` at the top instead of the real newest, `#11 TRANSFER_OUT 300`, because most transactions created in one run had identical timestamps.
  - **What I learned:** the timestamp has nanosecond *digits*, but on Windows the clock only *updates* every few milliseconds, and the code runs much faster than that. So timestamps can't break ties. The **transaction id** is unique and only ever goes up (it's the `static` counter from M1), so `getHistoryNewestFirst` and the tie-break in `getHistoryByAmount` use the id. Timestamps are still right for grouping by **month** (`StatementService`), where a few milliseconds don't matter.

### E4 — After a restart, new transactions reuse old ids
- **Date:** 29/11/2026
- **What I expected:** after restarting the app, the wallet comes back exactly as it was, and the next transaction continues the numbering (the run before had used ids #1–#4, so the next one would be #5).
- **What actually happened** (run 1: log in as S001, deposit 500, transfer 1000 to C001, exit; run 2: log in, deposit 100, "Last 5"):
  ```
  Loaded 2 account(s) from data\wallet.dat
    #1 DEPOSIT ₹100.00 (after restart)      ← new, and numbered #1 again
    #4 TRANSFER_OUT ₹1000.00 [C001]
    #3 DEPOSIT ₹500.00 (salary)
    #1 DEPOSIT ₹5000.00 (Opening Balance)   ← the original #1
  ```
  Balances, histories, PIN hashes, frozen and locked states all came back correctly. **Only the ids were wrong**: two different transactions in the same account now share `#1`.
- **What I learned:**
  - Ids come from `Transaction`'s counter `private static long nextId`. A **static field belongs to the class, not to any object**, and serialization saves **objects**. So the counter was never written to `wallet.dat` (U9 slide 26). On a new run the JVM loads the class fresh, `nextId` starts at 1 again, and it hands out numbers that are already in the file.
  - The *saved* transactions keep their old ids, because `id` is an ordinary instance field, and those are saved.
  - **Why it matters:** M4 uses the id to decide "newer" (`getHistoryNewestFirst`, and the tie-break in `getHistoryByAmount`), so ordering is now wrong after a restart. Statements, audit logs (M9) and the database (M10, where `id` will be a primary key) all need ids to be unique.
  - It didn't show up in `DemoChecks`: there, "restarting" means creating a new `WalletService` **in the same JVM**, so the static counter simply carries on. Only a real restart, a new JVM, shows the bug.
  - **To fix in M7:** after loading, the counter must continue from the highest id in the file, or the counter must be saved separately (for example with a `DataOutputStream`, U8 36–40). **Fixed in M7** by recalculating from the data (see D9): after the same restart, the new deposit is now `#6`.

### E5 — Changing `Transaction` after the wallet was saved
- **Date:** 29/11/2026
- **Setup:** a `data/wallet.dat` saved by the normal code (with `serialVersionUID = 1L` on `Transaction`), backed up first.
- **Part A: remove `serialVersionUID` and add a field `private String category;`**
  - **What I expected:** the old file would still load, maybe with `category` empty.
  - **What actually happened:** the app refused to start:
    ```
    ❌ Could not load accounts from data\wallet.dat (java.io.InvalidClassException: com.payvault.model.Transaction;
       local class incompatible: stream classdesc serialVersionUID = 1, local class serialVersionUID = -6140406849778457192)
    The file was left untouched. Fix or remove it, then start again.
    ```
- **Part B: put `serialVersionUID = 1L` back, keeping the new field**
  - **What actually happened:** the file loaded normally. Every balance and transaction was there, and every old transaction's `category` was **`null`**.
- **What I learned:**
  - Every serialized object is stored with its class's **version number** (`serialVersionUID`). On loading, Java compares the number in the file with the number of the class in the running program. If they differ, it refuses with **`InvalidClassException`**, because it can't be sure the bytes still fit the class.
  - **Without an explicit `serialVersionUID`, Java calculates one** from the class's name, fields, methods and so on. *Any* change, even adding one field, gives a new number (here `-6140406849778457192` instead of `1`), so every file saved before the change becomes unreadable.
  - **With a fixed `serialVersionUID`,** *I* decide when the class is incompatible. Java then matches fields **by name**: fields in the class but not in the file get their **default value** (`null`, `0`, `false`), and fields in the file but not in the class are ignored.
  - That's why `Account` and `Transaction` declare `serialVersionUID = 1L`: PayVault can add fields later without losing every saved wallet. You only change the number on purpose, when old data really can't be used any more (e.g. a field changed its *type*).
  - The M6 design paid off here: a file that couldn't be read was reported clearly and **left untouched**, so restoring the backup was enough.

### E6 — `transient` on the wrong field
- **Date:** 29/11/2026
- **What I did:** changed `private int failedPinAttempts = 0;` in `Account` to `private transient int failedPinAttempts = 0;`, deleted `data/wallet.dat`, then:
  - run 1: two wrong PINs for S001, exit
  - run 2: two more wrong PINs for S001
- **What I expected:** the 3-strike lock to trigger on the third wrong PIN overall, as in M6.
- **What actually happened:**
  ```
  run 1:  ❌ Incorrect PIN for S001: 2 attempts left.   ❌ … 1 attempt left.
  run 2:  ❌ Incorrect PIN for S001: 2 attempts left.   ❌ … 1 attempt left.   ← counter back to 0
  ```
  The account never locked. Every restart gave two fresh guesses.
- **What I learned:**
  - A **`transient`** field is **skipped by serialization**. After loading, it holds its type's default value (`0` for `int`, `null` for objects, `false` for `boolean`). The field initializer `= 0` doesn't even run, because deserialization doesn't call constructors or initializers; the field simply stays at its default.
  - On `failedPinAttempts`, that's a **security hole**: the M6 `finally` still saves after every attempt, but the one value that matters is left out of the file, so the lock can be bypassed by restarting the app. I removed `transient` again.
  - **When `transient` *is* right:** for values that can be recalculated, or that only make sense while the program runs. For example a cached total, an open file or database connection, a logger, or a "who is logged in right now" session field. They'd be wrong or meaningless after a restart, and some (a `Connection`, a `Scanner`) can't be serialized at all.
  - Rule of thumb: before marking a field `transient`, ask "**is it safe if this is 0 / null after a restart?**" For a security counter, it isn't.

### E7 — Log lines leaking into the console, and printed twice
- **Date:** 30/11/2026
- **What I did:** a small test that opens account S001 (5000) and deposits 500, run four ways:
  1. **without** calling `LogConfig.setup` at all
  2. with `LogConfig.setup` as written (parent handlers **off**)
  3. with setup, but then `setUseParentHandlers(true)`
  4. like 3, **plus** an extra `new ConsoleHandler()` added to the `com.payvault` logger
- **What I expected:** log messages only in the files, never on the console.
- **What actually happened** (console output):
  ```
  1) no setup:
     Nov 29, 2026 5:03:30 AM com.payvault.service.WalletService addAccount
     INFO: Opened SavingsAccount S001 for Aman with 5000.00
     Nov 29, 2026 5:03:30 AM com.payvault.service.WalletService deposit
     INFO: Deposit 500.00 into S001, balance now 5500.00

  2) setup, parent handlers off:
     (nothing)

  3) setup, parent handlers on:
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Opened SavingsAccount S001 for Aman with 5000.00
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Deposit 500.00 into S001, balance now 5500.00

  4) parent handlers on + an extra ConsoleHandler:
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Opened SavingsAccount S001 for Aman with 5000.00
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Opened SavingsAccount S001 for Aman with 5000.00
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Deposit 500.00 into S001, balance now 5500.00
     2026-11-29 05:03:30 INFO    [com.payvault.service.WalletService] Deposit 500.00 into S001, balance now 5500.00
  ```
- **What I learned:**
  - **Out of the box, JUL already logs to the console.** The **root logger** (`""`) comes with a `ConsoleHandler` at level **INFO** and the default two-line `SimpleFormatter` format (run 1). That's why any `LOG.info` appears on the console (on `System.err`, shown in red in IntelliJ) even when you've configured nothing. It's also why `DemoChecks` must call `LogConfig.setup` first.
  - **Records travel up the logger hierarchy.** A message logged by `com.payvault.service.WalletService` is handled by that logger's handlers, then by `com.payvault`'s, then by the root's. `setUseParentHandlers(false)` on `com.payvault` stops it there, so the files get it and the console doesn't (run 2).
  - **Turning parent handlers back on lets the root's `ConsoleHandler` print every message** (run 3), now in our one-line format, because the format property applies to every `SimpleFormatter`. In the console app, those lines would appear in the middle of the menu.
  - **Duplicate output:** with our own `ConsoleHandler` **and** the root's, every record reaches two console handlers, so it's printed **twice** (run 4). That's the classic duplicate-logging problem from U10 18–21. The fix is never "add fewer handlers here and there", but deciding **where** handlers live and stopping propagation with `setUseParentHandlers(false)`.
  - The same effect happens if `LogConfig.setup` is called twice **without** removing the old handlers: each line would be written to each file twice. That's why `setup` removes and closes existing handlers first.

### E8 — A crash in the middle of a transfer, with and without a transaction
- **Date:** 30/11/2026
- **What I did:** in `payvault_test` (S001 = 5000.00, C001 = 2000.00, total 7000.00), turned on `failMidTransfer` (it throws right after the debit) and transferred 500 from S001 to C001 twice:
  - **with** `con.setAutoCommit(false)` (the normal code)
  - on a copy of the code **without** that line (auto-commit left on, the JDBC default)
- **What I expected:** an error in both cases, and probably the same balances.
- **What actually happened:**
  ```
  with the transaction:
    IllegalStateException: Simulated crash after the debit of S001
    C001=2000.00, S001=5000.00 | total 7000.00              ← nothing changed: rolled back

  without the transaction (auto-commit on):
    DataAccessException: Transfer S001 -> C001 failed in the database
      | cause: Can't call rollback when autocommit=true
    C001=2000.00, S001=4500.00 | total 6500.00              ← 500.00 has vanished
  ```
- **What I learned:**
  - **With auto-commit on, every statement is its own transaction** and becomes permanent the moment it runs. The debit was saved before the "crash", and the credit never ran. The money left S001 and arrived nowhere: exactly the failure D5 warned about in M3, and that ordering checks in Java can't prevent.
  - **`rollback()` can only undo what is still part of an open transaction.** With auto-commit on, there's nothing to undo, so MySQL Connector/J refuses with *"Can't call rollback when autocommit=true"*. That error even **replaced** the original exception, so the real cause (the crash) was hidden.
  - **With `setAutoCommit(false)`**, the debit was only *pending*: no other connection could see it, and `rollback()` discarded it. The database looked exactly as if the transfer had never started. That's **atomicity**: all of a transfer's changes happen, or none do.
  - So the rule for any operation that changes more than one row: `setAutoCommit(false)` **first**, `commit()` only at the very end, and `rollback()` in the `catch`.

Planned experiments:
- [x] Remove `serialVersionUID`, change the class, load old data → what happens? (E5)
- [x] Add a `ConsoleHandler` without `setUseParentHandlers(false)` → what happens? (E7)
- [x] Force a failure mid-transfer with and without `setAutoCommit(false)` → compare the balances (E8)
- [x] Use `double` instead of `BigDecimal` for `0.1 + 0.2` → what's printed? (E1)

---

## Bugs

<!-- Template for new bugs:
### B? — <symptom>
- **Date:**
- **Symptom:**
- **Cause:**
- **Fix:**
-->

### B1 — IntelliJ reports "cannot find symbol: class TransactionType"
- **Date:** 26/11/2026
- **Symptom:** After changing `withdraw()` to return `void`, IntelliJ's build failed with 18–20 errors, including *cannot find symbol: class TransactionType* in `Transaction.java` and `Account.java`. Those files hadn't changed, and `TransactionType.java` was still there.
- **Cause:** Not a code problem. The only real errors were in `Main` (it still used `withdraw()`'s old `boolean` result). IntelliJ builds incrementally and caches compiled classes; when part of a build fails, its cache can go stale and report unrelated classes as missing. `mvn clean compile` (which always starts from scratch) showed only the real `Main` errors.
- **Fix:** Fixed the real errors in `Main` (commented out the old `boolean` checks, added `throws WalletException` to `main`), then **Build → Rebuild Project** to throw away IntelliJ's cache. **Lesson:** when the IDE's errors don't make sense, compare with a clean Maven build: Maven's errors are the ones to trust. *(Happened again on 27/11 with 91 errors during M3; the same fix worked.)*

### B2 — Received transfers counted towards the receiver's daily limit
- **Date:** 27/11/2026
- **Symptom:** In `runM3Checks`, check 13 printed `C001 sent today: 54000.00` although C001 never sent anything; it only **received** three transfers. C001's history showed `TRANSFER_OUT [S001]` for money coming **in**.
- **Cause:** `Account.transferIn` was written by copying `transferOut`, and the transaction type was never changed: it recorded `TransactionType.TRANSFER_OUT`. `getTransferredToday()` adds up every `TRANSFER_OUT` from today, so it counted the received money as sent. Real impact: C001 would have been blocked from sending its own money by the limit.
- **Fix:** `transferIn` records `TransactionType.TRANSFER_IN`. Check 13 now prints `0.00`, and C001's history shows `TRANSFER_IN`. **Lesson:** copy-pasted code is where bugs hide. After copying a method, check every line that should differ. And a test that checks a value you *don't* expect to change (check 13) catches bugs that the obvious tests miss.

### B3 — The daily limit printed as ₹50000 instead of ₹50000.00
- **Date:** 27/11/2026
- **Symptom:** The `DailyLimitExceededException` message said `Daily transfer limit ₹50000 exceeded`, without the `.00` that every other amount has.
- **Cause:** The constant was created with the **`double`** constructor: `new BigDecimal(50000.00)`. To Java, `50000.00` is just the `double` `50000.0`, so the decimals written in the source are lost, and the BigDecimal becomes `50000` (scale 0). It happens to be exact for 50000, but with a value like `0.1` the `double` constructor gives the inaccurate `0.1000000000000000055511…`, exactly as E1 showed.
- **Fix:** `new BigDecimal("50000.00")`, using the **String** constructor, which keeps exactly the digits written. **Lesson:** the E1 rule applies to constants too: a `BigDecimal` is always created from a `String`.

### B4 — The console app crashed on the first wrong PIN
- **Date:** 29/11/2026
- **Symptom:** In the real app (`Main`), typing a wrong PIN at login ended the program with a stack trace instead of printing a message:
  ```
  Exception in thread "main" com.payvault.exception.IncorrectPinException: Incorrect PIN for S001: 2 attempts(s) left.
      at com.payvault.model.Account.verifyPin(Account.java:267)
      at com.payvault.service.AuthService.login(AuthService.java:21)
      at com.payvault.ui.ConsoleApp.login(ConsoleApp.java:94)
  ```
  `DemoChecks` didn't show the problem: all 16 M5 checks passed.
- **Cause:** `IncorrectPinException` was declared as `extends RuntimeException` instead of `extends WalletException`. `ConsoleApp.login` catches `WalletException`, and a `catch` only catches the named class and its **subclasses**. `IncorrectPinException` wasn't one, so it passed straight through `login`, `run` and `main`, and stopped the program. Because it was unchecked, the compiler didn't warn either. `DemoChecks` missed it because its `tryLogin` helper caught `IncorrectPinException` **by its own name**, so the wrong parent class made no difference there.
- **Fix:** `public class IncorrectPinException extends WalletException`. Now it's checked like the other business exceptions (D3), `catch (WalletException e)` handles it, and the app prints `❌ Incorrect PIN…` and stays in the menu.
- **Lessons:**
  - Which parent an exception extends decides **which `catch` blocks see it**. This is the same trap as "`catch (WalletException e)` doesn't catch `InvalidAmountException`", but this time for real.
  - A test that catches an exception by its exact name can't detect that it has the wrong parent. **Run the real app too**, not only the checks.
  - Making business exceptions checked is a safety net: with `extends WalletException` from the start, the compiler would have forced the UI to handle it.
