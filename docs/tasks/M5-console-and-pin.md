# M5 — Console Menu & PIN Lock

**Phase 1 · Week 1–2 · ~2 days · Units 2, 6, 7 (and 1)**

## Goal
Until now, PayVault has only been a test script. In M5 it becomes a **program a person can use**: open an account, log in with a PIN, check the balance, deposit, withdraw, transfer, see recent transactions and the monthly statement, and change the PIN. All of it runs from a menu in the console.

Logging in brings in the security rules from the README:
- PINs are **never stored as plain text**, only as a SHA-256 **hash**
- **3 wrong PINs in a row lock the account**; only the bank can unlock it

A program that reads from a keyboard also has to survive **anything the user types**: letters instead of numbers, empty lines, `12a4` as a PIN. **The menu must never crash.**

This console version is also your **fallback demo** if the JavaFX part runs short on time.

## Step 0: M4 naming leftovers (Shift+F6)
- [ ] `getRecentTransaction` → `getRecentTransactions`
- [ ] `getCounterParties` → `getCounterparties`; inside it, `HashSet<String> CounterParties` → `Set<String> counterparties`
- [ ] In `getAllAccounts`: `List<Account> account` → `list`

Commit: `Tidy M4 naming`.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| Reading input with `Scanner` | U2 Project Structure, Packages and Classes | 10 |
| `switch`, `while` loops, `String` methods | U1 Introduction to Java | (basics) |
| `try` / `catch` / `finally` | U6 Exception Handling | 5–6, 17–20 |
| Multi-catch | U6 (and your M2 checks 8–9) | — |
| Exception chaining (`new X(msg, cause)`) | U6 | 29–39 |
| `Optional`: `ofNullable`, `isPresent`, `isEmpty`, `orElse`, `orElseThrow`, `map` | U7 Collection Framework | 134–144 |
| `static` utility classes (`PinHasher`) | U3 Method and Constructor Overloading | 26–28 |
| `String.format("%03d", n)` | Not in the slides. Formats a number with leading zeros: `5` → `"005"`. | — |
| `MessageDigest` (SHA-256) | Not in the slides. `MessageDigest.getInstance("SHA-256").digest(bytes)` returns 32 bytes; `HexFormat.of().formatHex(bytes)` turns them into a 64-character hex string. | — |
| `pin.matches("\\d{4}")` | Not in the slides. A **regular expression**: `\d` = one digit, `{4}` = exactly four times. In a Java String the backslash is written twice. A loop with `Character.isDigit` works too. | — |
| Arrow `switch` (`case 1 -> …`) | Not in the slides (Java 14+). Like the classic `switch`, but no `break` needed and no fall-through. The classic form is fine too. | — |

## Files

| File | Package | Kind |
|---|---|---|
| `AccountLockedException.java` | `exception` | **new**, `extends WalletException` |
| `IncorrectPinException.java` | `exception` | **new**, `extends WalletException`, stores `attemptsLeft` |
| `PinHasher.java` | `util` | **new**, utility class |
| `Validator.java` | `util` | modified: add `validatePin` |
| `Account.java` | `model` | modified: PIN, failed attempts, lock |
| `WalletService.java` | `service` | modified: `lookup`, open accounts, `unlock` |
| `AuthService.java` | `service` | **new** |
| `ConsoleApp.java` | `ui` | **new**: the menus |
| `Main.java` → **`DemoChecks.java`** | — | **renamed**: all your `runM2…M4Checks` move here, plus `runM5Checks` |
| `ConsoleApp.java` | — | **new**: starts the console app |

**Rename first:** right-click `Main.java` → **Refactor → Rename** → `DemoChecks`. IntelliJ renames the file and the class. Then create a new, small `Main`. From now on, `Main` (and `mvn exec:java`) starts the **app**, and you run `DemoChecks` to re-run all your checks.

## Requirements

### Exceptions
- `AccountLockedException(String accountNo)`. Message: `Account S001 is locked after 3 wrong PINs. Contact the bank to unlock it.`
- `IncorrectPinException(String accountNo, int attemptsLeft)` with `getAttemptsLeft()`. Message: `Incorrect PIN for S001: 2 attempt(s) left`

### `PinHasher` (util)
- `public final class`, private constructor, `public static String hash(String pin)`: SHA-256 of the PIN's UTF-8 bytes, as a 64-character lowercase hex string.
- `MessageDigest.getInstance` throws the **checked** `NoSuchAlgorithmException`. Every Java installation is required to support SHA-256, so it can't really happen: catch it and rethrow it as `new IllegalStateException("SHA-256 is not available", e)`. That's **exception chaining** (M2 viva Q7), and it keeps `throws NoSuchAlgorithmException` from spreading through the whole app.

### `Validator.validatePin(String pin)`
- Throws `IllegalArgumentException("PIN must be exactly 4 digits")` if the PIN is `null` or isn't exactly 4 digits.

### `Account`
New fields: `pinHash` (`String`, starts `null`), `failedPinAttempts` (`int`), `locked` (`boolean`), and a constant `MAX_PIN_ATTEMPTS = 3`.

- **`setPin(String pin)`**: for a **new** account only. Validate the PIN, and throw `IllegalStateException` if a PIN is already set (`"PIN already set for S001: use changePin"`). Store **only** `PinHasher.hash(pin)`.
- **`verifyPin(String pin) throws AccountLockedException, IncorrectPinException`**, in this order:
  1. locked → `AccountLockedException`. Even the **correct** PIN is refused while the account is locked.
  2. no PIN set → `IllegalStateException`
  3. hash of `pin` equals `pinHash` → reset `failedPinAttempts` to 0 and return
  4. otherwise add 1 to `failedPinAttempts`. If it has reached 3, set `locked = true` and throw `AccountLockedException`. If not, throw `IncorrectPinException` with the attempts left.
- **`changePin(String oldPin, String newPin)`**:
  1. validate the **new** PIN's format **first**, so a typo in the new PIN doesn't use up an attempt
  2. `verifyPin(oldPin)`
  3. new PIN equal to old → `IllegalArgumentException("The new PIN must be different from the old one")`
  4. store the new hash
- `isLocked()`, `unlock()` (clears `locked` **and** resets the counter)
- `getPinHash()`, used only by the checks to prove the PIN isn't stored in plain text
- **Locking is about logging in only.** A locked account still has its money and can still **receive** transfers. That's different from **frozen** (M2), where the bank blocks money movement. See D7.

### `WalletService`
- **`public Optional<Account> lookup(String accountNo)`**: `Optional.ofNullable(accounts.get(accountNo))`. It never throws.
- **Rewrite `findAccount`** with it, in one line: `return lookup(accountNo).orElseThrow(() -> new AccountNotFoundException(accountNo));`
- **`openSavingsAccount(String holderName, BigDecimal openingBalance, String pin)`** and **`openCurrentAccount(...)`**:
  1. validate the PIN **before** anything else, so a bad PIN creates nothing
  2. generate the next free number
  3. create the account
  4. `setPin`
  5. `addAccount`
  6. return the account
- **`private String generateAccountNo(String prefix)`**: the first free number of the form `S001`, `S002`, … (or `C001`, …). Start at 1 and count up while `accounts.containsKey(...)`. Use `String.format("%03d", n)`.
- **`unlock(String accountNo) throws AccountNotFoundException`**: the bank's admin action

### `AuthService` (new)
- Takes a `WalletService` in its constructor and keeps it in a `private final` field.
- **`public Account login(String accountNo, String pin) throws AccountNotFoundException, AccountLockedException, IncorrectPinException`**: find the account, `verifyPin`, return the account.
- It's small now, but in M9 it's where wrong-PIN attempts get written to the **security log**.

### `ConsoleApp` (ui)
- Fields: the `WalletService`, an `AuthService` and **one** `Scanner(System.in)`, created in the constructor.
- **`run()`**: the main menu in a loop:
  ```
  1. Register   2. Login   3. Exit
  ```
  - **Register:** ask for the type (`S`/`C`), name, opening balance and a 4-digit PIN, then print `✅ Account created: S003`
  - **Login:** ask for the account number (accept lowercase: `c001` → `C001`) and the PIN. On success, open the account menu.
  - **Exit:** print `Goodbye!` and leave the loop
- **Account menu**, until Logout:
  ```
  [S001] 1. Balance  2. Deposit  3. Withdraw  4. Transfer
          5. Last 5 transactions  6. Monthly statement  7. Change PIN  8. Logout
  ```
  - **Balance:** balance and withdrawable amount
  - **Deposit:** amount, then an optional note (empty → no note)
  - **Withdraw:** amount
  - **Transfer:** ask for the recipient and check it with **`lookup`** first (no account → message, back to the menu). Then ask for the amount, and **confirm** with the recipient's name: `Send ₹1000 to Ritesh (C001)? (y/n)`. Anything but `y`/`Y` cancels.
  - **Last 5:** `getRecentTransactions(5)`
  - **Monthly statement:** `StatementService.groupByMonth(account.getHistory())`, printed month by month
  - **Change PIN:** current PIN, then the new PIN. If 3 wrong current PINs lock the account here, print `You have been logged out.` and go back to the main menu.
- **Input helpers** (private):
  - `readLine(prompt)`: print the prompt, return `nextLine().trim()`
  - `readInt(prompt)`: loop until `Integer.parseInt` succeeds, catching `NumberFormatException` → `Please enter a number.`
  - `readAmount(prompt)`: loop until `new BigDecimal(text)` succeeds, catching `NumberFormatException` → `Please enter an amount like 500 or 99.50.`
- **Errors:** every failing operation prints `❌ ` + the exception's message and returns to the menu. Catch `WalletException`, `InvalidAmountException` and `IllegalArgumentException`, with **multi-catch** where it fits.
- **Closing:** close the `Scanner` in a **`finally`** at the end of `run()`. If the input ends (`nextLine` throws `NoSuchElementException`, e.g. when input comes from a file), print `Input ended. Goodbye!` and stop cleanly.

### `Main` (new)
Create a `WalletService`, open two demo accounts so you can log in straight away, and start the app:
- `openSavingsAccount("Aman", 5000, "1234")` → **S001**
- `openCurrentAccount("Ritesh", 2000, "4321")` → **C001**
- `new ConsoleApp(wallet).run();`

There's no saving yet: every run starts fresh. That's what M6 fixes.

## Rules
- ❌ **Never store or print a plain-text PIN.** Not in a field, not in `toString`, not in a message.
- ❌ No `Scanner.nextInt()` / `nextBigDecimal()`. Read whole lines with `nextLine()` and convert them yourself (viva Q4 explains why).
- ❌ Only **one** `Scanner` on `System.in`, and close it **once**, at the end
- ❌ No business rules in `ConsoleApp`: it only asks, calls the service and prints. Amount, frozen, limit and PIN checks stay in `Account` / `Validator`.
- ✅ The app must never crash on bad input. Try letters, empty lines, `-5`, `10.555`, `12a4`, an unknown account and your own account number.

## 🤔 Design decision (D7)
**Why store a hash of the PIN instead of the PIN, and how is "locked" different from "frozen"?** Answer both in **D7**:
- What could someone who reads the data (the M6 save file, or the M10 database) do if PINs were stored as plain text? What can they do with only the hash?
- A 4-digit PIN has only 10,000 possibilities. Why does that make a plain SHA-256 hash **weak**, and what would a real bank add? (Look up "salt" and "slow hash", e.g. bcrypt.)
- Why can a locked account still receive money, but a frozen one can't? Who sets each, and who can undo it?

## ✅ Done when

### Part A: `runM5Checks()` in `DemoChecks`
Setup: a **new** `WalletService` and an `AuthService`. Open Aman (Savings, 5000, PIN `1234`), then Ritesh (Current, 2000, `4321`), then Priya (Savings, 3000, `5678`).

| # | Action | Expected |
|---|---|---|
| 1 | Print the three generated account numbers | **S001, C001, S002** |
| 2 | S001's `getPinHash()` | 64 characters, not equal to `"1234"`. `PinHasher.hash("1234")` twice gives the same value; `"1234"` and `"1235"` give completely different ones. |
| 3 | `login("S001", "1234")` | ✅ returns Aman's account |
| 4 | `login("S001", "0000")` | `IncorrectPinException`, **2** attempts left |
| 5 | `login("S001", "1234")` | ✅ (and the counter is back to 0) |
| 6 | Three wrong PINs in a row (`1111`, `2222`, `3333`) | 2 left → 1 left → **`AccountLockedException`** |
| 7 | `login("S001", "1234")`: the **correct** PIN | still `AccountLockedException` |
| 8 | Transfer 100 C001 → S001 while S001 is locked | ✅ succeeds. S001 **5100.00**, still locked (lock ≠ freeze) |
| 9 | `unlock("S001")`, then `login("S001", "1234")` | ✅ |
| 10 | `login("X999", "1234")` | `AccountNotFoundException` |
| 11 | `openSavingsAccount("Bad", 100, "12a4")` | `IllegalArgumentException`, and **no** account created (still 3) |
| 12 | `changePin("1234", "9999")`, then `login` with `9999` | ✅ both work; `login` with `1234` now fails |
| 13 | `changePin("9999", "12")`, then `login("S001", "0000")` | `IllegalArgumentException` (bad new PIN), then `IncorrectPinException` with **2** left. The format error **didn't** use up an attempt. |
| 14 | `lookup("S001").isPresent()`, `lookup("X999").isEmpty()`, `lookup("X999").map(Account::getHolderName).orElse("unknown")`, the same for `C001` | `true`, `true`, `unknown`, `Ritesh` |
| 15 | `setPin("1111")` on S001 (which already has a PIN) | `IllegalStateException` |
| 16 | `changePin("5678", "5678")` on S002 | `IllegalArgumentException` (must be different) |
| 17 | `runM2Checks()`, `runM3Checks()` and `runM4Checks()` still print what they did before | ✅ |

### Part B: a session in the real app (run `Main`)

| # | Type | Expected |
|---|---|---|
| 1 | `abc` at the main menu | `Please enter a number.`, asked again, no crash |
| 2 | `2`, `s001`, `1234` | `✅ Welcome, Aman!`, then the account menu |
| 3 | `1` | `Balance: ₹5000.00 \| Withdrawable: ₹4000.00` |
| 4 | `2`, `500`, `salary` | `✅ Deposited. Balance: ₹5500.00` |
| 5 | `4`, `c001`, `1000`, `y` | confirmation shows **Ritesh (C001)**, then `✅ Sent. Balance: ₹4500.00` |
| 6 | `4`, `X999` | `❌ No account X999`: you're **not** asked for an amount |
| 7 | `3`, `hello`, then `50000` | `Please enter an amount…`, then `❌ Insufficient Balance in: S001 falling short by: ₹46500.00` (your current message wording) |
| 8 | `5` | 3 transactions, newest first: `TRANSFER_OUT 1000 [C001]`, `DEPOSIT 500 (salary)`, `DEPOSIT 5000 (Opening Balance)` |
| 9 | `8`, then log in to S001 three times with wrong PINs | 2 left → 1 left → locked. A 4th try with `1234` → still locked. |
| 10 | `1`, `S`, `Priya`, `3000`, `12a4` | `❌ PIN must be exactly 4 digits` |
| 11 | `1`, `S`, `Priya`, `3000`, `5678` | `✅ Account created: S002` |
| 12 | Log in as S002 / `5678`, `8`, then `3` | Welcome → Logged out → `Goodbye!` |

**Tip:** to replay part B without typing, put the inputs in a text file, one per line, and run `Get-Content inputs.txt | mvn -q exec:java` in PowerShell. When the file runs out, the app should print `Input ended. Goodbye!` instead of crashing.

## 🎤 Be ready to answer (review + viva)
1. Why is the PIN stored as a hash? Can you get the PIN back from the hash? How does login work if you can't?
2. Why is a plain SHA-256 of a 4-digit PIN still weak? What are a **salt** and a **slow hash**?
3. Locked vs frozen: who sets each, what does each block, and who can undo it?
4. Why read everything with `nextLine()` instead of `nextInt()`? What goes wrong when `nextInt()` is followed by `nextLine()`? (A classic EST question.)
5. `findAccount` throws, while `lookup` returns an `Optional`. When is each one the better choice? Why not just return `null`?
6. `NoSuchAlgorithmException` is checked, but `PinHasher.hash` doesn't declare it. How? Is that hiding the error?
7. Why must `changePin` check the new PIN's format **before** verifying the old PIN?
8. Why does `login` give a different message for "unknown account" and "wrong PIN"? Why might a real bank show the **same** message for both?
9. Why is there only one `Scanner`, closed in `finally`? What happens if you close a `Scanner` on `System.in` and create a new one?
10. The menu catches `IllegalArgumentException`, which is unchecked. Isn't that against D3's "unchecked = programming mistake"? (Hint: who caused it here?)

## 📝 EST link
`Scanner` and the `nextInt`/`nextLine` trap · `Integer.parseInt` and `NumberFormatException` · `try`/`catch` in a retry loop · `finally` for cleanup · exception chaining · `Optional` (`ofNullable`, `orElse`, `orElseThrow`, `map`, `isPresent`) · `switch` · `String` methods (`trim`, `toUpperCase`, `equalsIgnoreCase`, `matches`) · `static` utility classes

## Suggested commits
1. `Tidy M4 naming` (Step 0)
2. `Add PIN hashing and lock to Account`
3. `Add Optional lookup, account opening and AuthService`
4. `Rename Main to DemoChecks and add M5 checks`
5. `Add console menu`

Then push and say **"review M5"**. In between, you can ask **"check M5.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U2 10 for `Scanner`, U7 134–144 for `Optional`. Then ask for **"M5 hint 1"**.
