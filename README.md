# PayVault — Digital Wallet & Banking System

> A desktop banking application built in Java that lets customers manage accounts, move money safely between them, and keep a complete, auditable record of every transaction.

**Course:** UCS553 — Enterprise Web Applications (Java)
**Type:** Semester evaluation project
**Status:** ✅ Complete: console and JavaFX GUI, file and MySQL storage

---

## 1. Project Description

PayVault is a desktop-based digital wallet and banking system that simulates the core operations of a real bank. Customers can open Savings or Current accounts, deposit and withdraw money, transfer funds to other accounts, review their transaction history, and export monthly statements. Administrators can manage accounts, freeze suspicious ones, import customers in bulk, apply monthly interest, and back up the system's data.

The project focuses on **correctness and reliability** rather than on the number of features. Money must never be created or lost. That means every operation is validated, every failure is handled, and a transfer either fully completes or leaves both accounts untouched. Every important action is recorded in log files so the system's behaviour can be audited later.

The application is built in four layers, each one adding on top of the last without rewriting it:

1. **Core logic**: an object-oriented model of accounts and transactions, driven from a console menu
2. **Persistence & logging**: data saved to disk with serialization and file streams; activity recorded with Java Util Logging
3. **Database**: storage moved to MySQL via JDBC behind a DAO interface, with transfers run as database transactions
4. **Graphical interface**: a JavaFX desktop UI with live validation, alerts and dialogs

## 2. Problem Statement

A banking system has to handle many failure cases that a simple CRUD application can ignore: insufficient funds, invalid input, frozen accounts, wrong PINs, daily limits, and a system crash halfway through moving money. A transfer that debits one account but fails before crediting the other destroys money. A system that keeps no record of failed logins can't detect misuse.

PayVault addresses these problems with:
- **Strict validation** of every operation before it changes any data
- **A meaningful exception hierarchy** so every failure has a clear cause and message
- **Atomic transfers**: database transactions with commit and rollback
- **Audit and security logs** for every important or suspicious event
- **A storage layer that can be swapped** (file ↔ database) without touching business logic

## 3. Objectives

- Apply object-oriented design (abstraction, inheritance, polymorphism, interfaces) to a real domain
- Build a robust error-handling strategy using checked and unchecked custom exceptions
- Choose the right Java collection for each job and justify the choice
- Persist application state using file I/O streams and object serialization
- Instrument the application with structured logging, levels, handlers, formatters and filters
- Connect to a relational database using JDBC, the DAO pattern and transaction management
- Build an event-driven JavaFX GUI with input validation and user feedback
- Organise the code as a professional Maven project with packages and naming conventions

## 4. Features

PayVault has two front ends over the same service layer: a **console** app (`Main`) and a **JavaFX GUI** (`FxLauncher`).

### Customer

| Feature | Console | GUI |
|---|:---:|:---:|
| Open a Savings or Current account with a 4-digit PIN | ✓ | ✓ (`ChoiceDialog` + form) |
| Log in with a PIN (locked after 3 wrong PINs) | ✓ | ✓ |
| See balance and withdrawable amount | ✓ | ✓ (balance card) |
| Deposit, withdraw | ✓ | — |
| Transfer to another account, with confirmation | ✓ | ✓ (live validation; PIN asked again for ₹10,000 or more) |
| Recent transactions | ✓ (last 5) | ✓ (last 5 on Overview) |
| Full history, searchable and sortable | — | ✓ (`TableView` + live search) |
| Monthly statement on screen | ✓ | — |
| Export this month's statement to `exports/` | ✓ | ✓ |
| Change PIN | ✓ | — |

### Administrator

| Feature | Console | GUI | Storage |
|---|:---:|:---:|---|
| View all accounts with their status | — | ✓ | both |
| Freeze / unfreeze an account | — | ✓ | both |
| Unlock an account after 3 wrong PINs | — | ✓ | both |
| Apply monthly interest (stored procedure) | ✓ | ✓ | MySQL |
| Transaction report (scrollable `ResultSet`) | ✓ | ✓ | MySQL |
| Bulk-import accounts from a CSV file | ✓ | — | both |
| Back up `wallet.dat` | ✓ | ✓ (+ automatically when the GUI closes) | file |
| Restore a backup | ✓ | — | file |

There is no admin password (see the known limits in [DESIGN.md](docs/DESIGN.md), D19). Wrong PINs, locks, freezes and blocked operations are written to `logs/security.log`.

### Business rules
| Rule | Detail |
|---|---|
| Savings minimum balance | ₹1,000 must always remain after a withdrawal or transfer |
| Current account overdraft | Up to ₹5,000 below zero |
| Daily transfer limit | ₹50,000 per account per day |
| PIN lock | Account locked after 3 consecutive wrong PINs, until an admin unlocks it |
| Amounts | Must be positive, at most 2 decimal places (`BigDecimal`) |
| Self-transfer | Not allowed |
| Frozen accounts | Cannot send or receive money |
| Monthly interest | Savings accounts only, once per calendar month |

## 5. Technology Stack

| Layer | Technology |
|---|---|
| Language | Java 21 (Eclipse Temurin JDK) |
| Build tool | Apache Maven (`exec-maven-plugin`, `javafx-maven-plugin`) |
| GUI | JavaFX 21, styled with CSS (`src/main/resources/styles.css`) |
| Database | MySQL 8 via JDBC (MySQL Connector/J), one stored procedure |
| Persistence without a database | Java Object Serialization, `java.io` streams |
| Logging | Java Util Logging (`java.util.logging`) |
| Testing | `DemoChecks` (a runnable check program per milestone, including MySQL checks against a separate test database) and manual test tables in [docs/tasks/](docs/tasks/). No JUnit tests. |
| IDE | IntelliJ IDEA |
| Version control | Git |

## 6. Architecture

```
┌──────────────────────────────────────────────────────┐
│  UI layer          ui/      ConsoleApp               │  input, output, validation for feedback
│                    ui/fx/   JavaFX screens           │
├──────────────────────────────────────────────────────┤
│  Service layer     service/                          │  finds accounts, runs operations, logs
├──────────────────────────────────────────────────────┤
│  DAO layer         dao/     AccountDAO interface     │
│    ├── FileAccountDAO      (serialization)           │
│    ├── JdbcAccountDAO      (MySQL)                   │
│    └── InMemoryAccountDAO  (checks)                  │
├──────────────────────────────────────────────────────┤
│  Model             model/                            │  Account rules, Transaction
└──────────────────────────────────────────────────────┘
   Cross-cutting: exception/   util/ (logging, validation, PIN hashing, DB connection)
```

The service layer depends only on the `AccountDAO` **interface**. Both front ends choose the storage in one line: `DBConnection.isConfigured() ? new JdbcAccountDAO() : new FileAccountDAO(...)`, so PayVault runs on MySQL when `db.properties` exists and on the `data/wallet.dat` file otherwise, with no other change.

### Package structure
```
com.payvault
├── model        Account (abstract), SavingsAccount, CurrentAccount, InterestBearing,
│                Transaction (+ Builder), TransactionType, AccountData
├── exception    WalletException (checked) and its subclasses: AccountNotFound, AccountFrozen,
│                AccountLocked, IncorrectPin, InsufficientBalance, DailyLimitExceeded, InvalidTransfer;
│                InvalidAmountException, DataAccessException (unchecked)
├── dao          AccountDAO, FileAccountDAO, JdbcAccountDAO, InMemoryAccountDAO,
│                JdbcTransferDAO, JdbcAdminDAO, ConnectionFactory
├── service      WalletService, AuthService, StatementService, ImportService (+ ImportResult), BackupService
├── util         LogConfig, Validator, PinHasher, DBConnection
├── ui           ConsoleApp
├── ui.fx        FxLauncher, PayVaultApp, LoginView, DashboardView, BalanceCard, HistoryView,
│                TransferDialog, RegisterDialog, AdminView, Notification, Styles
├── Main         starts the console
└── DemoChecks   runnable checks for every milestone
```

## 7. Development Phases

| Phase | Deliverable | Syllabus units |
|---|---|---|
| 1. Core logic | Console app: model, exceptions, transfer logic, collections | 1–7 |
| 2. Persistence & logging | Save/load wallet, statements, CSV import, backup, logs | 8, 9, 10 |
| 3. Database | MySQL schema, DAO switch, transactional transfers, stored procedure | 11 |
| 4. GUI | JavaFX screens, listeners, validation, alerts, dialogs, notifications, CSS | 12, 13 |

The full feature-by-feature plan is in [docs/PROJECT_PLAN.md](docs/PROJECT_PLAN.md).
Design decisions (D1–D19), experiments and bugs found along the way are recorded in [docs/DESIGN.md](docs/DESIGN.md).
Course-slide references for every milestone and topic are in [docs/REFERENCES.md](docs/REFERENCES.md).
Milestone task cards (M1–M18) live in [docs/tasks/](docs/tasks/).
Exam-ready concept notes are in [docs/NOTES.md](docs/NOTES.md).

## 8. Syllabus Coverage

| Unit | Topic | Where it appears in PayVault |
|---|---|---|
| 1 | Introduction to Java | Console menu, data types, `BigDecimal`, `String` handling |
| 2 | Project structure, packages, classes | 8-package layout, access modifiers |
| 3 | Method & constructor overloading | Overloaded `deposit()` and constructors, `this(...)` chaining, static members |
| 4 | Nested classes, inheritance, abstract classes, interfaces | Abstract `Account`, `InterestBearing`, `Transaction.Builder`, anonymous `Comparator` and event handlers |
| 5 | Coding conventions & build tools | Maven `pom.xml` and plugins, naming conventions, package layout |
| 6 | Exception handling | Custom checked/unchecked hierarchy, multi-catch, `finally`, exception chaining (`DataAccessException`) |
| 7 | Collection framework | `HashMap`, `ArrayList`, `TreeMap`, `HashSet`, `ArrayDeque`, `Comparator`, `Iterator.remove()`, `Optional` |
| 8 | File handling | Statement export, CSV import, byte-stream backup, data streams |
| 9 | Serialization | Saving the wallet, `transient`, `serialVersionUID`, object graphs |
| 10 | Logging | Audit + security logs, levels, handlers, formatters, filters |
| 11 | JDBC | DAO pattern, `PreparedStatement`, transactions, `CallableStatement`, scrollable `ResultSet` |
| 12 | JavaFX GUI | Lifecycle, Stage/Scene, all five layouts (`HBox`, `VBox`, `GridPane`, `BorderPane`, `StackPane`), modal secondary stages |
| 13 | JavaFX events | Handlers (lambda and anonymous), change listeners, the four validation types, alerts, dialogs, notifications |

## 9. How to Run

### Prerequisites
- JDK 21
- Maven 3.9+ (or the one bundled with IntelliJ IDEA)
- MySQL 8 (optional: without it PayVault uses a file)

### Option A: file storage (no setup)
Without a `db.properties` file, both front ends store everything in `data/wallet.dat`. On the first run they create two demo accounts.

### Option B: MySQL
1. As root, run the scripts in this order:
   ```sql
   SOURCE sql/schema.sql;       -- creates the payvault database and tables (drops existing data!)
   SOURCE sql/procedures.sql;   -- the monthly interest procedure (uses DELIMITER: run it in Workbench or the mysql client)
   SOURCE sql/seed.sql;         -- the two demo accounts
   ```
2. Still as root, create a least-privilege user for the app (D12), with your own password:
   ```sql
   CREATE USER 'payvault'@'localhost' IDENTIFIED BY 'choose-your-own-password';
   GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON payvault.* TO 'payvault'@'localhost';
   ```
3. Copy `db.properties.example` to `db.properties` and put that password in it. `db.properties` is in `.gitignore` and must never be committed.

### Start it

| What | Maven | IntelliJ |
|---|---|---|
| Console | `mvn compile exec:java` | ▶ next to `main` in `Main` |
| GUI | `mvn javafx:run` | ▶ next to `main` in **`FxLauncher`** |
| Checks | — | ▶ next to `main` in `DemoChecks` |

Start the GUI from `FxLauncher`, not `PayVaultApp`: a `main` class that extends `Application` fails with *"JavaFX runtime components are missing"* on a normal classpath (D16).

Don't run the console and the GUI at the same time: each keeps its own copy of the data in memory (D13, D14).

### Demo logins

| Account | Type | PIN | Opening balance |
|---|---|---|---|
| S001 (Aman) | Savings | `1234` | ₹5,000 |
| C001 (Ritesh) | Current | `4321` | ₹2,000 |

### Where PayVault writes

| Folder | Contents |
|---|---|
| `data/` | `wallet.dat` (file storage only) |
| `logs/` | `wallet.log` (everything) and `security.log` (lines starting with `SECURITY`) |
| `exports/` | monthly statements |
| `backup/` | backups of `wallet.dat` |

All four are in `.gitignore`.

### Presentation site (`site/`)
A local website with four themes (City 3D, Ink, Storybook, Pixel). Each one draws the bank's live accounts and transactions, and has a **Run PayVault** menu that starts the console app or the JavaFX app.

1. In IntelliJ, open `com.payvault.web.SiteServer` and click ▶ next to `main` (or run `mvn compile exec:java -Dmain.class=com.payvault.web.SiteServer`).
2. Open http://localhost:8080 and pick a theme.

`SiteServer` uses only the JDK's built-in HTTP server. It reads the same storage as the apps (MySQL or `wallet.dat`) on every request, so a transfer made in the JavaFX app shows up on the page within two seconds. It listens on 127.0.0.1 only and refuses launch requests from any other website. Opened directly as files, the pages run on clearly labelled demo data and can't start the apps.

## 10. Author

Shreesh — built as part of the UCS553 semester evaluation.
