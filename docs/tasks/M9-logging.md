# M9 — Logging: an Audit Trail and a Security Log

**Phase 2 · Week 2 · ~1–2 days · Unit 10**

## Goal
A bank must be able to answer, weeks later: *who moved what money, when? Who tried to break into S001 last night?* `System.out.println` can't answer that: it disappears when the console closes, it has no levels, and it can't be switched off or redirected.

In M9 you add **Java Util Logging (JUL)** to PayVault:
- **`logs/wallet.log`**: an audit trail of everything that happens (accounts opened, deposits, transfers, imports, backups), plus errors with their stack traces.
- **`logs/security.log`**: **only** security events (wrong PINs, locks, logins to unknown accounts, frozen-account attempts, freeze/unfreeze/unlock), selected by a **`Filter`** written as a **lambda**.
- **Nothing** printed to the console: log lines must not appear in the middle of your menu.
- **`FINE`** debug messages that are hidden normally, and appear when you lower the level.

Unit 10 is a smaller unit, and almost every concept in it (levels, handlers, formatters, filters, parent handlers, duplicate output) gets used here.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| What logging is, and why not `System.out` | U10 Logging | 2–4 |
| Frameworks: JUL, Log4j, SLF4J, Logback | U10 | 5 |
| JUL components: `Logger`, `Handler`, `Formatter`, `Filter`, `Level` | U10 | 6–8 |
| Creating a `Logger` (`Logger.getLogger(…)`) | U10 | 9–11 |
| Logging methods (`info`, `warning`, `severe`, `fine`, `log(Level, msg, throwable)`) | U10 | 12–13 |
| Levels, the default level **INFO**, `setLevel` | U10 | 14–17 |
| Handlers (`ConsoleHandler`, `FileHandler`), **duplicate output**, `setUseParentHandlers(false)` | U10 | 18–21 |
| Formatters (`SimpleFormatter`, `XMLFormatter`) | U10 | 22–24 |
| `Filter`, `isLoggable`, the lambda version | U10 | 25–30 |
| JUL's limitations, Log4j | U10 | 31–32 |
| The `SimpleFormatter.format` pattern | Not in the slides. A `String.format` pattern applied to every record: `%1$tF %1$tT` = date and time, `%4$s` = level, `%3$s` = logger name, `%5$s` = message, `%6$s` = the exception's stack trace (empty if none), `%n` = new line. | — |
| The logger **hierarchy** | Not in the slides. Logger names work like packages: `com.payvault.service.WalletService` is a **child** of `com.payvault`, which is a child of the **root logger** `""`. A record is handled by its own logger's handlers **and then passed up** to every parent's handlers, unless `setUseParentHandlers(false)` stops it. That's why handlers set once on `com.payvault` receive messages from every PayVault class. | — |

## Files

| File | Package | Change |
|---|---|---|
| `LogConfig.java` | `util` | **new**: sets up handlers, levels, formatter and filter, once |
| `WalletService.java` | `service` | logs opening, deposits, withdrawals, transfers, freeze/unfreeze/unlock, PIN changes, blocked attempts |
| `AuthService.java` | `service` | logs logins, wrong PINs, locks, unknown accounts |
| `FileAccountDAO.java` | `dao` | `FINE` on save, `SEVERE` with the exception on failure |
| `ImportService.java`, `BackupService.java` | `service` | log imports, skipped lines, backups and restores |
| `Main.java` | — | calls `LogConfig.setup(Path.of("logs"), Level.INFO)` first |
| `DemoChecks.java` | — | calls `LogConfig.setup(Path.of("target", "logs"), Level.INFO)` first, and adds `runM9Checks()` |

## Requirements

### 1. Every class gets its own logger
```java
private static final Logger LOG = Logger.getLogger(WalletService.class.getName());
```
- `static final`: one logger per **class**, created once.
- The name is the full class name (`com.payvault.service.WalletService`), which puts it in the hierarchy **under `com.payvault`**.

### 2. `LogConfig` (`util`)
`public final class LogConfig`, a private constructor, and:
- **`private static final Logger APP_LOGGER = Logger.getLogger("com.payvault");`**
  Keep it in a static field: JUL only holds loggers **weakly**, and a logger that nobody references can be garbage-collected, losing its handlers and level.
- **`public static void setup(Path logFolder, Level level) throws IOException`**:
  1. Set the one-line format **before** creating any `SimpleFormatter`:
     `System.setProperty("java.util.logging.SimpleFormatter.format", "%1$tF %1$tT %4$-7s [%3$s] %5$s%6$s%n");`
  2. Create the folder if it doesn't exist (`File.exists()` / `mkdirs()`, as in M8).
  3. **Remove and close any handlers already on `APP_LOGGER`**, so calling `setup` twice doesn't double every line.
  4. `APP_LOGGER.setLevel(level)` and **`APP_LOGGER.setUseParentHandlers(false)`**.
  5. **`wallet.log`**: `new FileHandler(folder/wallet.log, true)` (`true` = **append** to the existing file instead of overwriting it). Give it level `level` and a `SimpleFormatter`.
  6. **`security.log`**: another `FileHandler(…, true)` with level `INFO`, a `SimpleFormatter`, and **`setFilter(record -> record.getMessage().startsWith("SECURITY"))`**.
- **`public static Logger appLogger()`**, used by the checks.

### 3. What to log, and at which level
**Every security message starts with the word `SECURITY`**: that's what the filter selects on. **Never log a PIN or a PIN hash.**

| Where | When | Level | Message |
|---|---|---|---|
| `WalletService.addAccount` | an account is added | INFO | `Opened SavingsAccount S001 for Aman with 5000.00` |
| `deposit` | success | INFO | `Deposit 500.00 into S001, balance now 5500.00` |
| `withdraw` | success | INFO | `Withdrawal 200.00 from S001, balance now 5300.00` |
| `transfer` | success | INFO | `Transfer 1000.00 from S001 to C001` |
| `deposit` / `withdraw` / `transfer` | `AccountFrozenException` | WARNING | `SECURITY blocked deposit into frozen account C001` · `SECURITY blocked transfer S001 -> C001: Account C001 is frozen` |
| `freeze` / `unfreeze` / `unlock` | done | INFO | `SECURITY account C001 frozen by the bank` (`unfrozen`, `unlocked`) |
| `changePin` | success / refused | INFO / WARNING | `SECURITY PIN changed for S001` · `SECURITY PIN change refused for S001: …` |
| `AuthService.login` | correct PIN | INFO | `Login S001` |
| | wrong PIN | WARNING | `SECURITY wrong PIN for S001 (2 attempt(s) left)` |
| | this attempt **caused** the lock | **SEVERE** | `SECURITY account S001 locked after 3 wrong PINs` |
| | the account was **already** locked | WARNING | `SECURITY login refused for S001: account is locked` |
| | unknown account | WARNING | `SECURITY login attempt for unknown account X999` |
| `WalletService(AccountDAO)` | after loading | FINE | `Loaded 2 account(s); transaction ids continue after #5` |
| `FileAccountDAO.saveAll` | after saving | FINE | `Saved 2 account(s) to data\wallet.dat` |
| `FileAccountDAO` | load/save fails | SEVERE + **the exception** | `LOG.log(Level.SEVERE, "Could not load accounts from …", e)` |
| `ImportService` | each skipped line / the end | WARNING / INFO | `Import of samples\accounts.csv skipped Line 4: …` · `Imported 4 account(s) from …, skipped 6 line(s)` |
| `BackupService` | backup / restore | INFO / WARNING | `Backup backup\wallet_….dat (1063 bytes)` · `Restored data\wallet.dat from …` |

**Log, then rethrow.** To log a frozen-account attempt without changing behaviour, catch the exception, log it, and `throw e;` again. The caller still gets exactly the same exception as before:
```java
try { account.deposit(amount, note); }
catch (AccountFrozenException e)
{
    LOG.warning("SECURITY blocked deposit into frozen account " + accountNo);
    throw e;
}
```
**"Caused the lock" vs "already locked":** remember `account.isLocked()` **before** calling `verifyPin`. If it wasn't locked before but `AccountLockedException` comes out, this attempt locked it.

### 4. `Main` and `DemoChecks`
- `Main.main`: first line `LogConfig.setup(Path.of("logs"), Level.INFO);` (add `throws IOException`, or catch it and print a message).
- `DemoChecks.main`: first line `LogConfig.setup(Path.of("target", "logs"), Level.INFO);`. **Without this, every INFO message would be printed to the console in JUL's default two-line format** (E7), right in the middle of your check output.
- `logs/` and `*.log` are already in `.gitignore`.

## Rules
- ❌ **No PINs and no PIN hashes in any log line**, ever (check 6 tests it)
- ❌ No `System.out.println` in the services or DAOs for things that should be logged. The console only shows what the **user** needs to see; the logs record what **happened**.
- ❌ Logging must never change behaviour: every caught exception is rethrown unchanged
- ❌ Don't build expensive messages for `FINE` without need: string concatenation still runs even when the level is off (viva Q7)
- ✅ Errors are logged with the exception object (`LOG.log(Level.SEVERE, message, e)`), so the stack trace goes into the file

## 🤔 Design decision (D11)
**What goes in which log, at which level, and what must never be logged?** Explain:
- why security events get their **own** file
- why the filter checks a `SECURITY` prefix instead of just using level WARNING (look at `frozen by the bank`: INFO, but security-relevant)
- why a lock is `SEVERE` but a single wrong PIN is `WARNING`
- why logs must never contain PINs or hashes (think of who can read log files, and D7)
- why the logs go to files and not the console

## 🧪 Experiment (E7): duplicate and leaking output
Temporarily, in a copy of the code or with a quick test class:
1. **Without `LogConfig.setup`** at all: run a deposit. JUL's root logger has a `ConsoleHandler` at INFO, so you get two lines per message on the console, in the default format:
   ```
   Nov 29, 2026 5:03:30 AM com.payvault.service.WalletService deposit
   INFO: Deposit 500.00 into S001, balance now 5500.00
   ```
2. **With setup, but `setUseParentHandlers(true)`**: each record goes to your files **and** is passed up to the root's `ConsoleHandler`. Log lines appear in the console, mixed into the menu.
3. **Also add a `new ConsoleHandler()` to `APP_LOGGER`**: every line is printed **twice**, once by your handler and once by the root's.

Record all three as **E7**, with the reason, then restore `setUseParentHandlers(false)`.

## ✅ Done when

### Part A: `runM9Checks()` in `DemoChecks`
Start with `LogConfig.setup(Path.of("target", "m9-logs"), Level.INFO)` (delete that folder first), and use a file wallet in `target/m9/wallet.dat` (deleted first).

| # | Action | Expected |
|---|---|---|
| 1 | After setup: `appLogger().getHandlers().length` and `getUseParentHandlers()` | **2** handlers, **false** |
| 2 | Open Aman (S, 5000, `1234`) and Ritesh (C, 2000, `4321`); deposit 500 into S001 (`salary`); transfer 1000 S001 → C001; login S001/`1234`; logins S001 with `0000`, `1111`, `2222`, then `1234`; login X999; freeze C001; try a deposit of 100 into C001 and a transfer of 100 S001 → C001; unfreeze C001; unlock S001. Catch every exception. | no output on the console from logging |
| 3 | Print `wallet.log` without the timestamps (`line.substring(20)`) | exactly these 15 lines, in this order (logger names shortened here): Opened S001 · Opened C001 · `Deposit 500.00 into S001, balance now 5500.00` · `Transfer 1000.00 from S001 to C001` · `Login S001` · WARNING wrong PIN (2 left) · WARNING wrong PIN (1 left) · **SEVERE** `SECURITY account S001 locked after 3 wrong PINs` · WARNING `login refused for S001: account is locked` · WARNING `login attempt for unknown account X999` · INFO `frozen by the bank` · WARNING `blocked deposit into frozen account C001` · WARNING `blocked transfer S001 -> C001: Account C001 is frozen` · INFO `unfrozen` · INFO `S001 unlocked by the bank` |
| 4 | Print `security.log` | exactly the **10** `SECURITY` lines from check 3, and nothing else (no "Opened", "Deposit", "Transfer" or "Login S001") |
| 5 | `new FileAccountDAO(<a file containing "garbage">).loadAll()`, catch the `DataAccessException`, then look at `wallet.log` | a `SEVERE … Could not load accounts from …` line, **followed by the stack trace** (`java.io.StreamCorruptedException: invalid stream header …` and `at …` lines) |
| 6 | Search both files for `1234` and for `PinHasher.hash("1234")` | **not found** in either |
| 7 | `LogConfig.setup(Path.of("target", "m9-fine"), Level.FINE)`, then load the wallet file and `save()` | `wallet.log` there contains the FINE lines `Loaded 2 account(s); transaction ids continue after #…` (the highest id in that file; it's a large number in `DemoChecks`, because the earlier checks already used many ids) and `Saved 2 account(s) to …` |
| 8 | The `wallet.log` from check 3 (setup with INFO) | contains **no** `FINE` line |
| 9 | `runM2Checks()` to `runM8Checks()` | unchanged, 0 `ERROR` lines, and **no log lines on the console** |

### Part B: the real app
Delete `logs/`. Run `Main`: log in, deposit, transfer, type a wrong PIN for another account twice, import `samples/accounts.csv`, make a backup, exit. Then open `logs/wallet.log` and `logs/security.log` in IntelliJ.
- `wallet.log` tells the whole story of the session, with times.
- `security.log` has only the wrong-PIN lines.
- The console menu showed **no** log lines.
- Run it a second time: the new lines are **added to the end** of both files (`append = true`).

## 🎤 Be ready to answer (review + viva)
1. Why use a logger instead of `System.out.println`? Give three reasons.
2. Name JUL's components and what each one does.
3. List the levels from highest to lowest. What's the default level, and what does that mean for `fine()` messages?
4. A record has to pass **two** level checks before it reaches a file. Which two? What happens if the logger is set to FINE but the handler is left at INFO?
5. Why does output appear **twice** if you add a `ConsoleHandler` and forget `setUseParentHandlers(false)`?
6. What does the `Filter` lambda do? Rewrite it as an anonymous class implementing `Filter` with `isLoggable(LogRecord)`.
7. `LOG.fine("Loaded " + accounts.size() + …)`: is the string built even when FINE is switched off? How can you avoid that? (Look at `LOG.fine(() -> …)` or `isLoggable`.)
8. Why does the `FileHandler` use `append = true`? What would `false` do to yesterday's audit trail?
9. Why is a frozen-account attempt logged with "log, then rethrow" instead of catching it in `WalletService`?
10. Why must the `com.payvault` logger be kept in a `static` field?
11. JUL vs Log4j: name one limitation of JUL (U10 31–32).

## 📝 EST link
JUL components · `Logger.getLogger` · logging methods · the level order and the **default INFO** · handlers and **duplicate console output** · `setUseParentHandlers(false)` · `SimpleFormatter` vs `XMLFormatter` · `Filter` / `isLoggable`, as a lambda and as an anonymous class · JUL vs Log4j

## Bonus (optional)
Add a third `FileHandler` writing `logs/audit.xml` with an **`XMLFormatter`** (U10 22–24), and open it in a browser to see the structure of a `LogRecord`.

## Suggested commits
1. `Add LogConfig with wallet and security log files`
2. `Log account activity and security events`
3. `Log storage errors, imports and backups`
4. `Add M9 logging checks`, plus D11 and E7

Then push and say **"review M9"**. In between, you can ask **"check M9.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U10 18–21 (handlers and duplicates) and 25–30 (filters) are the heart of this milestone. Then ask for **"M9 hint 1"**.
