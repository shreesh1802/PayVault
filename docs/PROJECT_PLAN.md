# PayVault — Detailed Project Plan

Each phase lists what to build, which syllabus concepts it uses, and an **📝 EST prep** list: the exam topics that phase drills. Tick items off as you finish them.

---

## Phase 1 — Core logic (Units 1–7) · console app

Build everything with a `Scanner` menu first. No files, no database, no GUI.

### 1.1 Object model (Units 3, 4)

```java
public abstract class Account {                        // abstract class
    private final String accountNo;
    private BigDecimal balance;                        // BigDecimal, not double: no rounding errors
    protected List<Transaction> history = new ArrayList<>();

    public Account(String no) { this(no, BigDecimal.ZERO); }        // constructor overloading
    public Account(String no, BigDecimal opening) { ... }           // + chaining with this(...)

    public abstract BigDecimal withdrawableAmount();   // each subclass decides
    public void deposit(BigDecimal amt) { ... }                     // method overloading
    public void deposit(BigDecimal amt, String note) { ... }
}

public class SavingsAccount extends Account implements InterestBearing { ... }  // min balance ₹1000
public class CurrentAccount extends Account { ... }                             // overdraft ₹5000
public interface InterestBearing { BigDecimal calculateInterest(); }
```

- [x] `Account` (abstract), `SavingsAccount`, `CurrentAccount`
- [x] `InterestBearing` interface
- [x] `Transaction` with a `static class Builder` (static nested class)
- [x] `TransactionType` enum (`DEPOSIT`, `WITHDRAWAL`, `TRANSFER_IN`, `TRANSFER_OUT`, `INTEREST`), each knowing whether it is a credit
- ~~`Customer` (name, phone, PIN hash, accounts)~~ *Changed in M5: the PIN hash lives on `Account` (one login per account), matching the `accounts.pin_hash` column in the database schema.*
- [x] `equals()` / `hashCode()` on `Account`, based on `accountNo`
- [x] One `Comparator` written as an **anonymous class**, then rewritten as a lambda
- [x] Withdrawals use `withdrawableAmount()` with **no** `instanceof` (polymorphism). *The check lives in `Account.withdraw` / `transferOut`, and `WalletService.withdraw` takes the account number (D4).*

### 1.2 Exceptions (Unit 6)

```
WalletException (checked, extends Exception)
 ├── InsufficientBalanceException   (carries the shortfall amount)
 ├── AccountNotFoundException
 ├── AccountFrozenException
 └── DailyLimitExceededException
InvalidAmountException (unchecked, extends RuntimeException)  ← contrast on purpose
```

- [x] The exception classes above
- [x] Use `throw` and `throws` correctly; know why one is checked and one isn't
- [x] At least one multi-catch block
- [x] A `finally` block (e.g. closing the `Scanner`)

### 1.3 Collections (Unit 7)

| Collection | Used for | Why this one |
|---|---|---|
| `HashMap<String, Account>` | accounts by account number | O(1) lookup |
| `ArrayList<Transaction>` | history | ordered, indexed |
| `TreeMap<YearMonth, List<Transaction>>` | monthly statement | keys come out sorted |
| `HashSet<String>` | accounts this account has transferred with | fast `contains`, no duplicates |
| `ArrayDeque<Transaction>` | "last 5 transactions" widget | add at front, trim at the back |
| `Comparator.comparing(...).thenComparing(...)` | sort history by amount, then by id (older first) | |
| `Iterator.remove()` | remove never-used accounts safely | avoids `ConcurrentModificationException` |

*(Updated in M4: frozen state lives on `Account` as a `boolean` since M2, so the `HashSet` is used for counterparties instead.)*

- [x] All of the above used somewhere real

### 1.4 The core algorithm — `transfer(from, to, amount)`

Write this one entirely by yourself. Checks, in order:

1. amount > 0 and at most 2 decimal places
2. both accounts exist
3. not the same account
4. neither account frozen
5. within today's transfer limit
6. enough withdrawable funds
7. debit → credit → record two transactions

- [x] `transfer()` implemented
- [x] Each failed check throws the right exception with a clear message
- [x] Console menu: register, login, balance, deposit, withdraw, transfer, history, exit

**📝 EST prep:** abstract class vs interface · overloading vs overriding · constructor chaining · `super` / `this` · static nested vs inner vs anonymous classes · checked vs unchecked exceptions · exception hierarchy · `finally` behaviour · choosing List/Set/Map · `HashMap` internals · `Comparable` vs `Comparator` · fail-fast iterators

---

## Phase 2 — Persistence & logging (Units 8, 9, 10)

### 2.1 Serialization (Unit 9) — saving the whole wallet

```java
class Account implements Serializable {
    private static final long serialVersionUID = 1L;
    // transient: see E6 in DESIGN.md (PayVault ended up with no transient field on purpose)
}
```

- [x] Save the whole `HashMap<String, Account>` with **one** `writeObject()` call (object graph: accounts + their transaction lists)
- [x] Load it back with `readObject()` + a cast; handle `ClassNotFoundException`
- [x] **Experiment:** remove `serialVersionUID`, save, add a field, load → see `InvalidClassException`. Put it back → it works. Note the result in DESIGN.md.
- [x] ~~**Bug to discover:** `IdGenerator` uses `static int nextAccountNo`.~~ *Changed: account numbers are generated from the accounts that exist, so they never repeated. The same static-field bug appeared in `Transaction.nextId` instead: transaction ids repeated after a restart (E4), fixed by continuing from the highest saved id (D9).*

### 2.2 File handling (Unit 8)

| Feature | Classes used | Concept |
|---|---|---|
| ~~Store the ID counter between runs~~ *Changed in M7: ids continue from the highest saved id instead (D9). Data streams are practised in the M7 checks.* | `DataOutputStream.writeInt` / `DataInputStream.readInt` | Data streams for primitives |
| Export a monthly statement `.txt` | `BufferedWriter` + `FileWriter`, `newLine()` | Character streams |
| Bulk-import accounts from CSV | `BufferedReader.readLine()` + `split(",")` | Read line by line; skip and log bad rows |
| Backup `wallet.dat` → `backup/wallet_<date>.dat` | `BufferedInputStream` / `BufferedOutputStream` | Byte-stream copy |
| Create `exports/` and `backup/` folders | `File.exists()`, `mkdirs()` | A `File` object is not the file itself |

- [x] All five features
- [x] Every stream in **try-with-resources**
- [x] Write the backup once with `finally` first, then convert it, so you can explain the difference

### 2.3 Logging (Unit 10)

```java
private static final Logger log = Logger.getLogger(WalletService.class.getName());
```

- [x] `logs/wallet.log`: everything `INFO` and above (`FileHandler` + `SimpleFormatter`)
- [x] `logs/security.log` using a **Filter** lambda. *Changed in M9: the filter keeps messages starting with `SECURITY`, at any level, so unlocks and freezes (INFO) are recorded too (D11).*
- [x] `setUseParentHandlers(false)` — and be able to explain why messages would otherwise print twice
- [x] `FINE` messages for debugging; change the level and watch them appear and disappear
- [ ] Bonus: `XMLFormatter` audit file for admins *(not done)*

**📝 EST prep:** byte vs character streams · which class for which job · `read()` returns `-1` · `readLine()` returns `null` · try-with-resources vs `finally` · `flush()` vs `close()` · `mark` / `reset` / `skip` output tracing · `Serializable` as a marker interface · `transient` and static output questions · `serialVersionUID` · `readObject()` exceptions and the cast · JUL components · default level INFO · duplicate ConsoleHandler output · `Filter.isLoggable` · JUL vs Log4j

---

## Phase 3 — Database (Unit 11)

### 3.1 Schema (MySQL)

Use **MySQL**, not SQLite: SQLite has no stored procedures.

*The real schema, with constraints and a `transactions.account_no` foreign key, is in `sql/schema.sql` (D12).*

```sql
CREATE TABLE accounts (
    account_no  VARCHAR(10) PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    type        VARCHAR(10)  NOT NULL,
    balance     DECIMAL(12,2) NOT NULL,
    pin_hash    VARCHAR(64)  NOT NULL,
    frozen      BOOLEAN DEFAULT FALSE
);

CREATE TABLE transactions (
    id          INT AUTO_INCREMENT PRIMARY KEY,
    from_acc    VARCHAR(10),
    to_acc      VARCHAR(10),
    amount      DECIMAL(12,2) NOT NULL,
    type        VARCHAR(15)  NOT NULL,
    created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
```

### 3.2 DAO pattern — the most important design point

*The real interface became `loadAll()` / `saveAll(...)`: the service keeps the accounts in a `HashMap` and saves after every change (D8, D13).*

```java
public interface AccountDAO {
    Account findById(String no) throws AccountNotFoundException;
    void save(Account a);
    void updateBalance(Connection con, String no, BigDecimal newBal) throws SQLException;
}
// Phase 2:  AccountDAO dao = new FileAccountDAO();
// Phase 3:  AccountDAO dao = new JdbcAccountDAO();   ← one-line switch
```

| DAO component | PayVault class |
|---|---|
| Transfer Object | `Account`, `Transaction` |
| DAO interface | `AccountDAO` |
| DAO implementation | `JdbcAccountDAO`, `FileAccountDAO` |
| Data Source | `DBConnection` |
| Business Object | `WalletService` |

### 3.3 JDBC features

| Feature | JDBC concept |
|---|---|
| Login, find account, insert | `PreparedStatement` with `?`, never string concatenation |
| `executeUpdate()` returns 0 | Throw `AccountNotFoundException` (use the return value) |
| **Transfer** | `setAutoCommit(false)` → debit → credit → insert two transaction rows → `commit()`; any exception → `rollback()` |
| Monthly interest | `CallableStatement` → `{call apply_interest(?)}` stored procedure |
| Admin report: first/last 10 transactions | Scrollable `ResultSet` (`TYPE_SCROLL_INSENSITIVE`, `absolute()`, `last()`) |
| Connections | try-with-resources; `SQLException` wrapped in `WalletException` (exception chaining) |

- [x] Schema created
- [x] `JdbcAccountDAO`. *Changed in M11: it saves the transactions too, in the same database transaction (D13), so there is no separate `TransactionDAO`.*
- [x] Transactional transfer with rollback (`JdbcTransferDAO`, D14)
- [x] `apply_monthly_interest` stored procedure + `CallableStatement` (D15)
- [x] **Demo flag** `failMidTransfer` that throws after the debit — show both balances unchanged. *In `JdbcTransferDAO`, shown by `DemoChecks` M12. The GUI's transfer goes through `WalletService` and `JdbcAccountDAO.saveAll` (also one transaction, D13), so the flag can't be switched on from the GUI.*

**📝 EST prep:** JDBC architecture (2-tier / 3-tier) · 4 driver types · JDBC steps · `Statement` vs `PreparedStatement` vs `CallableStatement` · `execute` / `executeQuery` / `executeUpdate` return types · SQL injection · ResultSet types / concurrency / holdability · navigation methods · ACID · auto-commit · `commit` / `rollback` · DAO components, advantages and disadvantages

---

## Phase 4 — JavaFX GUI (Units 12, 13)

### 4.1 Lifecycle (Unit 12)

- [x] `init()`: set up logging and load the data — **no UI code** (launcher thread). ~~Open the DB connection~~ *Changed: PayVault opens a connection per operation with try-with-resources (D13), so there is no long-lived connection.*
- [x] `start(Stage)`: build the login scene
- [x] `stop()`: auto-backup (file storage), flush and close log handlers (D19). ~~Close the DB connection~~ *nothing to close, see `init()`.*

### 4.2 Screens and layouts

| Screen | Layout | Controls |
|---|---|---|
| Login | `GridPane` (labels col 0, fields col 1, button colspan 2) | `TextField`, `PasswordField` |
| Dashboard | `BorderPane`: top `HBox` (name + logout), left `VBox` menu, center content, bottom status label | |
| Balance card | `StackPane` (rounded rectangle + label on top) | |
| Transfer | **Secondary Stage**, `Modality.APPLICATION_MODAL` | to-account, amount. ~~note~~ *`WalletService.transfer` has no note (D18)* |
| History | `TableView` + search `TextField` | |

### 4.3 Events (Unit 13)

- [x] `setOnAction` lambdas for every button; **one** written as an anonymous `EventHandler<ActionEvent>`
- [x] `ChangeListener` on the amount field: shows "Max transferable: ₹X" live and disables Transfer while the input is invalid
- [x] `ChangeListener` on the search field: filters the history table as you type
- [x] All four validation types: empty, numeric (`NumberFormatException`), range, format (regex)
- [x] `CONFIRMATION` alert before every transfer → `showAndWait()` → `Optional<ButtonType>`
- [x] `ERROR` alert showing each custom exception's message
- [x] `INFORMATION` alert on success
- [x] `TextInputDialog` asking for the PIN again before large transfers
- [x] `ChoiceDialog` to pick Savings / Current at registration
- [x] Notification `Label` ("Statement exported ✓")
- [x] `styles.css` for colours, rounded cards, hover effects

**📝 EST prep:** JavaFX architecture layers · lifecycle order + threads · Stage vs Scene vs scene graph · modality types · each layout's behaviour and methods · `GridPane.add(node, col, row, colspan, rowspan)` · event source / object / handler · `EventHandler.handle()` · handler vs listener · `ChangeListener` parameters · validation types · alert types · `showAndWait()` return values · dialog vs notification

---

## Timeline (about 4 weeks)

| Week | Build | Revise for EST alongside |
|---|---|---|
| 1 | Phase 1 — model, exceptions, transfer logic, console menu | Units 3, 4, 6, 7 |
| 2 | Phase 2 — serialization, files, logging | Units 8, 9, 10 |
| 3 | Phase 3 — MySQL, DAO switch, transactions | Unit 11 |
| 4 | Phase 4 — JavaFX screens, polish, DESIGN.md, demo rehearsal | Units 12, 13 |

## 5-minute demo script

*Rewritten in M18: the original step 3 (`failMidTransfer` with an error alert) can't be done from the GUI, so the crash is shown with `DemoChecks` M12. Reset the data first (`sql/seed.sql`, or delete `data/wallet.dat`).*

| Time | Show | Say (one sentence) |
|---|---|---|
| 0:00 | GUI login → wrong PIN twice → right PIN; open `logs/security.log` | PINs are stored as hashes; 3 wrong attempts lock the account, and every attempt is logged |
| 0:45 | Dashboard → History → type `transfer` | a `BorderPane` with a `StackPane` card; a `ChangeListener` filters the `TableView` as you type |
| 1:30 | Transfer… → `C0`, `abc` → valid input → confirm | the four validation types live, a modal secondary stage, CONFIRMATION → `Optional<ButtonType>` |
| 2:15 | Admin → freeze C001 → transfer to it as S001 | the GUI holds no money rules: `WalletService` refuses and the alert shows the custom exception's message |
| 2:45 | `DemoChecks` M12: crash in the middle of a transfer | `setAutoCommit(false)` + `rollback()`: both balances unchanged (ACID) |
| 3:30 | Admin → Apply monthly interest → again | a `CallableStatement` runs the stored procedure; the second run is refused by `SIGNAL` |
| 4:00 | Rename `db.properties` → restart → the same GUI on file storage | the DAO interface: the service doesn't know where the data lives |
| 4:30 | Close the window → show the new backup and the last log lines | the lifecycle: `stop()` backs up and closes the log handlers |

## Viva questions to prepare

- Why an abstract class here and not an interface?
- Why `BigDecimal` and not `double` for money?
- What happens if `commit()` is never called?
- What does `transient` do, and what value does a transient field have after loading? (PayVault has no transient field: see E6 for why `failedPinAttempts` must not be one)
- Why did the transaction ids repeat after a restart? (E4, D9)
- `Statement` vs `PreparedStatement` — why did you choose this one?
- Why do log messages print twice without `setUseParentHandlers(false)`?
- Why can't you create UI components in `init()`?
- What happens to the UI if a database call takes 10 seconds?
