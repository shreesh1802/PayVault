# M6 — Saving the Wallet: Serialization & the DAO Pattern

**Phase 2 · Week 2 · ~2 days · Units 9 and 11 (DAO part)**

## Goal
Close PayVault and everything is gone: every account, every transaction, every lock. A bank that forgets its customers' money every evening isn't a bank. In M6 the wallet is **saved to a file** after every change and **loaded back** when the app starts.

You'll use **Java serialization**: one `writeObject` call turns the whole list of accounts, together with every transaction inside them, into bytes in a file (the **object graph**), and one `readObject` call rebuilds all of those objects.

You'll also put the storage behind an interface, using the **DAO (Data Access Object) pattern**. `WalletService` will no longer care *where* accounts are stored: a file now, MySQL in M11. Switching storage then means changing **one line** in `Main`.

**Something will go wrong after a restart, on purpose.** Look closely at the transaction ids in Part B. That's the bug M7 fixes, so just record it for now.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| What serialization is, and why | U9 Serialization | 2–4 |
| The steps | U9 | 6 |
| `Serializable` as a **marker interface** | U9 | 7–8 |
| `ObjectOutputStream`, `writeObject()` | U9 | 9–15 |
| `ObjectInputStream`, `readObject()`, the cast, `ClassNotFoundException` | U9 | 16–19 |
| `serialVersionUID` (more in M7) | U9 | 20–22 |
| The object graph: one call saves everything an object refers to | U9 | 27–28 |
| A full example (shopping cart) | U9 | 30–32 |
| The DAO pattern, its components, an example | U11 JDBC | 64–75 |
| DAO advantages / disadvantages | U11 | 76–77 |
| `FileInputStream` / `FileOutputStream`, buffered streams | U8 File Handling | 30–35 |
| try-with-resources (closing streams automatically) | U8 | 27–29 |
| Exception chaining (`new X(message, cause)`) | U6 | 29–39 · and M2 viva Q7 |
| `Path`, `Files.exists`, `Files.createDirectories`, `Files.move` | Not in the slides. `java.nio.file`: `Path.of("data", "wallet.dat")` is a file path; `Files` has static helpers for checking, creating and moving files. | — |

## Files

| File | Package | Kind |
|---|---|---|
| `Account.java`, `Transaction.java` | `model` | modified: `implements Serializable` + `serialVersionUID` |
| `AccountDAO.java` | `dao` | **new** interface |
| `FileAccountDAO.java` | `dao` | **new**: saves to and loads from a file |
| `InMemoryAccountDAO.java` | `dao` | **new**: saves nothing (used by `DemoChecks`) |
| `DataAccessException.java` | `exception` | **new**, **unchecked** |
| `WalletService.java` | `service` | modified: takes a DAO, saves after every change |
| `AuthService.java` | `service` | modified: saves after every login attempt |
| `ConsoleApp.java` | `ui` | modified: change PIN through the service; catch `DataAccessException` |
| `Main.java` | — | modified: load from `data/wallet.dat` |
| `DemoChecks.java` | — | add `runM6Checks()` |

## Requirements

### 1. Make the model serializable
- `Account implements Serializable` (from `java.io`). `SavingsAccount` and `CurrentAccount` inherit it.
- `Transaction implements Serializable`.
- Both get `private static final long serialVersionUID = 1L;` (what it's for is M7's topic).
- Nothing else is needed. `BigDecimal`, `String`, `LocalDateTime`, `ArrayList` and every `enum` are already serializable. Check that **every field** of a serializable class is itself serializable (or `static`, which isn't saved at all: remember this).

### 2. `DataAccessException` (unchecked)
- `extends RuntimeException`, one constructor `(String message, Throwable cause)`.
- It wraps the low-level `IOException` / `ClassNotFoundException` and keeps it as the **cause**: exception chaining, which `WalletException` was given a constructor for back in M2.
- It's **unchecked on purpose**. A broken disk isn't something every caller can fix, and if it were checked, `throws DataAccessException` would spread to nearly every method in the app. That's the same choice Spring makes with its own `DataAccessException`. You'll explain this in D8.

### 3. The DAO layer (`dao` package)
**`AccountDAO`** (interface):
```java
List<Account> loadAll();
void saveAll(Collection<Account> accounts);
```
**`InMemoryAccountDAO implements AccountDAO`**: `loadAll()` returns a new empty list, and `saveAll` does nothing. It's for `DemoChecks`, which shouldn't write files.

**`FileAccountDAO implements AccountDAO`**: constructor `FileAccountDAO(Path file)`.
- **`loadAll()`**:
  - If the file doesn't exist yet (the very first run), return an empty list.
  - Otherwise open `ObjectInputStream(new BufferedInputStream(new FileInputStream(file.toFile())))` with **try-with-resources**, call `readObject()` once, and **cast** the result to `List<Account>`. The cast gives an "unchecked" warning, because Java can't check the `<Account>` part at runtime. Put `@SuppressWarnings("unchecked")` on the method and be ready to explain why.
  - Catch `IOException | ClassNotFoundException` → throw `new DataAccessException("Could not load accounts from " + file, e)`.
- **`saveAll(accounts)`**:
  - Create the folder if needed: `Files.createDirectories(file.getParent())`.
  - Write `new ArrayList<>(accounts)` with **one** `writeObject` call to a **temporary file** next to the real one (`wallet.dat.tmp`).
  - Then replace the real file with it: `Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING)`.
  - Catch `IOException` → `DataAccessException("Could not save accounts to " + file, e)`.
  - **Why the temporary file?** If the program crashes halfway through writing, only the `.tmp` file is damaged, and the last good `wallet.dat` is still there. Writing straight over `wallet.dat` would destroy the only copy.

### 4. `WalletService`
- New field `private final AccountDAO dao;`
- **Two constructors**, chained:
  - `WalletService()` → `this(new InMemoryAccountDAO())`. Your M2–M5 checks keep working unchanged.
  - `WalletService(AccountDAO dao)`: stores the DAO, then puts every account from `dao.loadAll()` into the map.
- `public void save()`: `dao.saveAll(accounts.values())`
- `public int accountCount()`
- **Call `save()` at the end of every method that changes something:** `addAccount` (which covers opening accounts), `deposit`, `withdraw`, `transfer`, `freeze`, `unfreeze`, `unlock`, and `removeEmptyAccounts` (only if something was removed). If the operation throws, nothing changed and `save()` is never reached, which is fine.
- **New `changePin(String accountNo, String oldPin, String newPin)`**: find the account, call its `changePin` inside a `try`, and call `save()` in **`finally`**. Even a **failed** attempt changes the wrong-PIN counter, and that has to be saved too.

### 5. `AuthService.login`
Wrap `account.verifyPin(pin)` in `try { … } finally { wallet.save(); }`.
- **Why `finally`?** A **wrong** PIN changes the account (the counter goes up, maybe it locks), but it ends with an exception. Without `finally`, that change would never be saved. Then someone could try 2 wrong PINs, restart the app, try 2 more, and so on forever: the 3-strike lock would be useless.

### 6. `ConsoleApp`
- Change PIN goes through `wallet.changePin(account.getAccountNo(), …)` instead of calling `account.changePin` directly, so it gets saved.
- Add `DataAccessException` to the account menu's multi-catch, so a failed save prints `❌ Could not save…` instead of crashing (remember B4).

### 7. `Main`
- Create the wallet with `new WalletService(new FileAccountDAO(Path.of("data", "wallet.dat")))`. **This is the one line that M11 will change to a database DAO.**
- If loading throws `DataAccessException`: print the message **and the cause**, then print `The file was left untouched. Fix or remove it, then start again.` and **return**. Never start with an empty wallet when the file couldn't be read: the first save would overwrite every real account with nothing.
- If `accountCount()` is 0 (first run), open the two demo accounts as before and print `First run: created demo accounts S001 and C001 in data\wallet.dat`. Otherwise print `Loaded 2 account(s) from data\wallet.dat`.
- `data/` and `*.dat` are already in `.gitignore`, so your saved accounts are **never committed**.

## Rules
- ❌ **One** `writeObject` per save and **one** `readObject` per load. Don't loop over the accounts writing each one; let the object graph do the work.
- ❌ No `catch (Exception e)` in the DAO. Catch exactly `IOException` and `ClassNotFoundException`.
- ❌ Never swallow a storage error. Wrap it in `DataAccessException` **with the cause**.
- ❌ `WalletService` must not mention `File`, `Path` or any stream: it only knows `AccountDAO`.
- ✅ Streams are always closed, with try-with-resources.

## 🤔 Design decision (D8)
**Why is `DataAccessException` unchecked, when D3 made every business failure checked?** Compare who can do something about "insufficient balance" and "the disk is full". Also answer:
- Why does `WalletService` take an `AccountDAO` **interface** instead of a `FileAccountDAO`?
- Why save after **every** change instead of once when the app exits?
- Why write to a temporary file first?

## 🧪 Experiment (E4)
Do Part B below, and look at the transaction ids after the restart: a new deposit gets an id that **already exists**. Record what you see as **E4**, and try to explain it before M7: what does `Transaction` use to create ids, and was that saved in the file? (U9 slide 26 is the big hint.)

## ✅ Done when

### Part A: `runM6Checks()` in `DemoChecks`
Use the file `target/m6-check.dat` (`target/` is deleted by `mvn clean` and never committed). Delete it at the start with `Files.deleteIfExists`.

| # | Action | Expected |
|---|---|---|
| 1 | `new FileAccountDAO(file).loadAll()` before the file exists | an empty list, size **0**, no exception |
| 2 | `wallet1 = new WalletService(new FileAccountDAO(file))`. Open Aman (S, 5000, `1234`) and Ritesh (C, 2000, `4321`), deposit 500 into S001 (`salary`), transfer 1000 S001 → C001, freeze C001, and try 2 wrong PINs for S001 through an `AuthService` | the two `IncorrectPinException` messages: 2 left, then 1 left |
| 3 | Look at the file | it exists, it's more than 1000 bytes (about **1.7 KB**), and no `.tmp` file is left over |
| 4 | **"Restart"**: `wallet2 = new WalletService(new FileAccountDAO(file))` | **2** accounts. S001 **4500.00** with **3** history entries (opening, salary, `TRANSFER_OUT [C001]`); C001 **3000.00** and still **frozen** |
| 5 | Compare `wallet1`'s S001 with `wallet2`'s | `==` → **false** (new objects were built from the file); `equals` → **true** (D6); the PIN hashes are equal |
| 6 | One more wrong PIN for S001 on `wallet2` | **`AccountLockedException`**: the 2 earlier failures were saved (that's the `finally` in `login`) |
| 7 | Log in to C001 with `4321` on `wallet2` | ✅ works: the PIN hash survived the save |
| 8 | Load the file a third time | S001 is still **locked** |
| 9 | Overwrite the file with the text `this is not a wallet`, then create a `WalletService` from it | `DataAccessException`: `Could not load accounts from target\m6-check.dat`. `getCause()` is a **`StreamCorruptedException`**. The file still contains the text: nothing was overwritten. |
| 10 | `new WalletService()` (no DAO argument), open an account | works as before, and no file is written |
| 11 | `runM2Checks()` to `runM5Checks()` | still print what they did before, with 0 `ERROR` lines |

### Part B: the real app across restarts
Delete `data/wallet.dat` first if it exists.

| # | Run | Do | Expected |
|---|---|---|---|
| 1 | Run 1 | start `Main` | `First run: created demo accounts S001 and C001 in data\wallet.dat` |
| 2 | Run 1 | log in S001/`1234`, deposit 500 (`salary`), transfer 1000 to C001 (`y`), log out, exit | balance **4500.00** |
| 3 | Run 2 | start `Main` again | `Loaded 2 account(s) from data\wallet.dat` |
| 4 | Run 2 | log in S001/`1234`, deposit 100 (`after restart`), then `5` (last 5) | balance **4600.00**. The list shows the new deposit as **`#1`**, and the opening balance **is also `#1`**. ⚠️ **That's the E4 bug**, for M7. |
| 5 | Run 2 | log out, then two wrong PINs for S001, exit | 2 left → 1 left |
| 6 | Run 3 | one more wrong PIN for S001, then `1234` | **locked** both times: the counter survived the restart |
| 7 | — | copy `data/wallet.dat` somewhere safe, replace its contents with `garbage`, start `Main` | `❌ Could not load accounts from data\wallet.dat (java.io.StreamCorruptedException: invalid stream header: …)`, then `The file was left untouched…`. The app stops, and the file still says `garbage`. Put your copy back afterwards. |

## 🎤 Be ready to answer (review + viva)
1. What is serialization? What does "marker interface" mean, and why does `Serializable` have no methods?
2. You call `writeObject` **once**, on a list. How do the accounts, their history lists and every `Transaction` all get saved? (The object graph.)
3. What happens if one field's class isn't `Serializable`? Which exception do you get, and when: at compile time or at runtime?
4. `readObject()` returns `Object`. Why the cast, why the "unchecked" warning, and why can it throw `ClassNotFoundException`?
5. After a reload, `wallet1`'s S001 `==` `wallet2`'s S001 is `false`, but `equals` is `true`. Why? What would have gone wrong here without D6?
6. Why do transaction ids repeat after a restart (E4)? Which kind of field is never serialized?
7. Why does `login` save in `finally`? What attack would work without it?
8. Why must the app refuse to start when the file is corrupt, instead of starting empty?
9. Name the five parts of the DAO pattern (U11 64–75) and which PayVault class plays each role.
10. Why does `WalletService` depend on the `AccountDAO` interface and not on `FileAccountDAO`? What does M11 have to change?

## 📝 EST link
Serialization steps · `Serializable` as a marker interface · `ObjectOutputStream`/`ObjectInputStream` code · `readObject()` cast and exceptions · object graphs · `NotSerializableException` · static fields aren't serialized (output-tracing question!) · the DAO pattern and its components · try-with-resources · exception chaining

## Suggested commits
1. `Make Account and Transaction serializable`
2. `Add AccountDAO with file and in-memory implementations`
3. `Save the wallet after every change and load it on start`
4. `Add M6 persistence checks`

Then push and say **"review M6"**. In between, you can ask **"check M6.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U9 9–19 for the streams, and U9 30–32 for a complete example very close to this one. Then ask for **"M6 hint 1"**.
