# M10 — MySQL & Your First JDBC Connection

**Phase 3 · Week 3 · ~1–2 days · Unit 11 (part 1)**

## Goal
Phase 3 moves PayVault's data from a file into a real **database**. In M10 you lay the foundations; the app itself doesn't change yet:
1. **Install MySQL** and create a `payvault` database with its own (non-root) user.
2. Design the **schema**: an `accounts` table and a `transactions` table, with **constraints** that protect the data even if the Java code had a bug (a negative transaction amount, a transaction for an account that doesn't exist, a Savings balance below zero…).
3. Connect from Java with **JDBC**, following the textbook steps: load the driver → get a connection → create a statement → execute → read the `ResultSet` → close. The password lives in a **`db.properties`** file that is **never committed**.
4. See the database **reject** bad data, and learn to read `SQLException`s: error code, SQLState and message.

In M11, `JdbcAccountDAO` uses all of this, and `Main` switches storage with the one-line change D8 promised.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| JDBC architecture (2-tier / 3-tier) | U11 JDBC | 4–7 |
| JDBC components: `DriverManager`, `Driver`, `Connection`, `Statement`, `ResultSet`, `SQLException` | U11 | 8–15 |
| Connection URLs (`jdbc:mysql://localhost:3306/payvault`) | U11 | 16 |
| `DriverManager.getConnection` | U11 | 17 |
| SQL: `CREATE`, `INSERT`, `SELECT`, `UPDATE`, `DELETE` | U11 | 18–21 |
| **The JDBC steps** | U11 | 22–23 |
| `Statement`, `executeQuery` vs `executeUpdate` (preview of M11) | U11 | 29–31 |
| `ResultSet` basics: `next()`, `getString`, `getBigDecimal` | U11 | 42–44 |
| `Properties`, `load(Reader)` | Not in the slides. A `Properties` object is a `Map` of String keys to String values, read from a `key=value` text file with `load`. | — |
| `CHECK`, `FOREIGN KEY`, `PRIMARY KEY`, `DECIMAL(12,2)` | Not fully in the slides. Constraints are rules the **database** enforces on every insert/update, whatever program sends it. `DECIMAL(12,2)` = up to 12 digits, exactly 2 after the point: the database's `BigDecimal`. | — |
| SQLState and error codes | Not in the slides. `e.getErrorCode()` is the vendor's number (MySQL: 1062, 1452, 3819, 1045…); `e.getSQLState()` is a standard 5-character class (`23000` = integrity constraint violation, `28000` = invalid login, `08S01` = communication failure). | — |

## Step 1: install MySQL (one time)
1. In PowerShell (**as administrator**):
   ```powershell
   winget install Oracle.MySQL
   ```
   (Or download "MySQL Community Server 8.4 LTS" for Windows from dev.mysql.com.)
2. When the **MySQL Configurator** opens after the installation: keep the defaults (port **3306**, run as a **Windows service**), and choose a **root password**. Write it down somewhere safe; it never goes into the project.
3. Check the service is running:
   ```powershell
   Get-Service MySQL*
   ```
   The status should be **Running**.
4. The command-line client is `C:\Program Files\MySQL\MySQL Server 8.4\bin\mysql.exe`. Add that `bin` folder to your **PATH** (Start → "Edit the system environment variables" → Environment Variables → Path → New), then open a **new** terminal and check:
   ```powershell
   mysql --version
   ```
5. Optional: **MySQL Workbench** (`winget install Oracle.MySQLWorkbench`) gives you a graphical view of tables and rows.

## Step 2: the schema (`sql/schema.sql`, committed)
Create a folder `sql` in the project root, and in it a file `schema.sql`:
```sql
-- PayVault database schema (MySQL 8.4)
-- Run as root:  mysql -u root -p   then   SOURCE sql/schema.sql;
-- WARNING: drops and recreates both tables, deleting all data in them.

CREATE DATABASE IF NOT EXISTS payvault CHARACTER SET utf8mb4;
USE payvault;

DROP TABLE IF EXISTS transactions;
DROP TABLE IF EXISTS accounts;

CREATE TABLE accounts (
    account_no          VARCHAR(10)   NOT NULL PRIMARY KEY,
    holder_name         VARCHAR(100)  NOT NULL,
    account_type        VARCHAR(10)   NOT NULL,
    balance             DECIMAL(12,2) NOT NULL,
    pin_hash            CHAR(64)      NOT NULL,
    frozen              BOOLEAN       NOT NULL DEFAULT FALSE,
    locked              BOOLEAN       NOT NULL DEFAULT FALSE,
    failed_pin_attempts INT           NOT NULL DEFAULT 0,
    CONSTRAINT chk_account_type CHECK (account_type IN ('SAVINGS', 'CURRENT')),
    CONSTRAINT chk_balance CHECK ((account_type = 'SAVINGS' AND balance >= 0)
                               OR (account_type = 'CURRENT' AND balance >= -5000.00))
) ENGINE = InnoDB;

CREATE TABLE transactions (
    id           BIGINT        NOT NULL AUTO_INCREMENT PRIMARY KEY,
    account_no   VARCHAR(10)   NOT NULL,
    type         VARCHAR(15)   NOT NULL,
    amount       DECIMAL(12,2) NOT NULL,
    counterparty VARCHAR(10),
    note         VARCHAR(100),
    created_at   DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_tx_account FOREIGN KEY (account_no) REFERENCES accounts (account_no),
    CONSTRAINT chk_tx_amount CHECK (amount > 0),
    CONSTRAINT chk_tx_type CHECK (type IN ('DEPOSIT', 'WITHDRAWAL', 'TRANSFER_IN', 'TRANSFER_OUT', 'INTEREST'))
) ENGINE = InnoDB;

CREATE INDEX idx_tx_account ON transactions (account_no, id);
```
**How it maps to your classes:**
- one `accounts` row = one `Account` object (`account_type` tells `SavingsAccount` from `CurrentAccount`)
- one `transactions` row = one `Transaction` in that account's `history` (so a transfer is **two** rows, `TRANSFER_OUT` and `TRANSFER_IN`, exactly like your Java model)
- `id AUTO_INCREMENT`: the **database** hands out transaction ids, so D9's problem simply disappears

## Step 3: demo data (`sql/seed.sql`, committed)
```sql
-- Demo data: the same two accounts the console app creates on its first run.
-- PIN hashes are SHA-256 of "1234" (S001) and "4321" (C001), exactly what PinHasher produces.
USE payvault;

INSERT INTO accounts (account_no, holder_name, account_type, balance, pin_hash)
VALUES ('S001', 'Aman',   'SAVINGS', 5000.00, '03ac674216f3e15c761ee1a5e255f067953623c8b388b4459e13f978d7c846f4'),
       ('C001', 'Ritesh', 'CURRENT', 2000.00, 'fe2592b42a727e977f055947385b709cc82b16b9a87f88c6abf3900d65d0cdc3');

INSERT INTO transactions (account_no, type, amount, note)
VALUES ('S001', 'DEPOSIT', 5000.00, 'Opening Balance'),
       ('C001', 'DEPOSIT', 2000.00, 'Opening Balance');
```

## Step 4: run them, and create PayVault's own database user
In the project folder (IntelliJ's Terminal tab):
```powershell
mysql -u root -p
```
Type the root password, then at the `mysql>` prompt:
```sql
SOURCE sql/schema.sql;
SOURCE sql/seed.sql;
CREATE USER 'payvault'@'localhost' IDENTIFIED BY 'choose-your-own-password';
GRANT SELECT, INSERT, UPDATE, DELETE, EXECUTE ON payvault.* TO 'payvault'@'localhost';
SELECT account_no, holder_name, balance FROM payvault.accounts;
EXIT;
```
The `SELECT` should show S001 Aman 5000.00 and C001 Ritesh 2000.00. **Use your own password** in `CREATE USER`, and don't put it in any committed file.

## Step 5: the driver (`pom.xml`)
Replace the `<!-- M10: MySQL Connector/J goes here -->` comment with:
```xml
        <!-- M10: MySQL's JDBC driver (needed at runtime to talk to MySQL) -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <version>9.1.0</version>
        </dependency>
```
Then reload Maven (⟳ in the Maven tool window). **While you're in `pom.xml`, remove the `--enable-preview` compiler-plugin block** from M9.

## Step 6: connection settings, kept out of git
- **`db.properties.example`** (project root, **committed**), a template with no real password:
  ```
  db.url=jdbc:mysql://localhost:3306/payvault
  db.user=payvault
  db.password=change-me
  ```
- **`db.properties`** (project root, **never committed**: it's already in `.gitignore`), a copy of the example with your real password.
- Run `git status` after creating it: `db.properties` must **not** appear.

## Step 7: `util/DBConnection`
`public final class DBConnection`, a private constructor, and:
- `private static final Path CONFIG_FILE = Path.of("db.properties");`, plus a `private static Properties config` loaded **on first use**: `new Properties()` → `load(new FileReader(…))` in try-with-resources. An `IOException` → `DataAccessException("Could not read db.properties (copy db.properties.example to db.properties and fill it in)", e)`.
- `public static boolean isConfigured()`: does `db.properties` exist?
- `public static Connection getConnection() throws SQLException`: `DriverManager.getConnection(url, user, password)` with the three properties.
- `public static Connection connect(String url, String user, String password) throws SQLException`: the same with explicit values (the checks use it to try a wrong password).
- `public static String url()`
- **No `Class.forName("com.mysql.cj.jdbc.Driver")` needed.** Since JDBC 4, drivers register themselves through the `ServiceLoader` when they're on the classpath. The slides show the old step; be ready to explain both (viva Q3).

## Rules
- ❌ **No password in any committed file**: not in Java code, not in `db.properties.example`, not in `README`
- ❌ The app never connects as **root**: only as `payvault`, which can read and change rows but **can't** drop tables or create users
- ❌ Money columns are `DECIMAL(12,2)` and are read with **`getBigDecimal`**, never `getDouble` (E1, again)
- ✅ Every `Connection`, `Statement` and `ResultSet` is closed with **try-with-resources**
- ✅ `DemoChecks` must still run on a computer **without** MySQL: `runM10Checks()` prints `skipped: no db.properties` and returns when `isConfigured()` is false

## 🤔 Design decision (D12)
**Why does the schema repeat rules that the Java code already enforces** (a positive amount, the balance limits, the account must exist, valid types)? Discuss **defence in depth**: who else could write to these tables, and what happens when there's a bug. Also explain:
- `DECIMAL(12,2)` vs `DOUBLE`
- one row per transaction **per account** (mirroring `Transaction`), vs one row per transfer with `from_acc` / `to_acc`
- `AUTO_INCREMENT` vs the id counter of D9
- a separate `payvault` user with limited rights, and credentials in an ignored file

## ✅ Done when

### Part A: `runM10Checks()` in `DemoChecks`
Run it after `schema.sql` and `seed.sql` (re-run both whenever you want a fresh database).

| # | Action | Expected |
|---|---|---|
| 0 | Without a `db.properties` (rename it for a moment) | `M10 skipped: no db.properties`, and every other check still runs |
| 1 | `getConnection()` in try-with-resources; print `isValid(2)`, `getMetaData().getDatabaseProductName()` and `…ProductVersion()`, and `url()` | `true`, **`MySQL 8.4.x`**, `jdbc:mysql://localhost:3306/payvault` |
| 2 | `Statement` + `executeQuery("SELECT account_no, holder_name, account_type, balance, frozen FROM accounts ORDER BY account_no")`, loop with `while (rs.next())` | `C001 Ritesh CURRENT 2000.00 frozen=false` and `S001 Aman SAVINGS 5000.00 frozen=false` |
| 3 | For each balance, print `getBigDecimal(...).getClass().getSimpleName()` and `.scale()` | `BigDecimal`, scale **2** |
| 4 | `SELECT account_no, COUNT(*) AS n, SUM(amount) AS total FROM transactions GROUP BY account_no ORDER BY account_no` | `C001 1 2000.00`, `S001 1 5000.00` |
| 5 | `PreparedStatement` `SELECT holder_name, pin_hash FROM accounts WHERE account_no = ?` with `setString(1, "S001")` | `Aman`, and `pin_hash.equals(PinHasher.hash("1234"))` is **true** (Java and the database agree) |
| 6 | The same statement with `X999` | `rs.next()` is **false**: no row, no exception |
| 7 | `executeUpdate` an `INSERT` of a second account `S001` | `SQLIntegrityConstraintViolationException`, error code **1062**, SQLState **23000** (duplicate primary key) |
| 8 | `INSERT` a transaction for account `X999` | `SQLIntegrityConstraintViolationException`, error code **1452**, SQLState **23000** (foreign key) |
| 9 | `INSERT` a transaction with amount `-5` | `SQLException`, error code **3819** (check constraint `chk_tx_amount` is violated) |
| 10 | `UPDATE accounts SET balance = -1 WHERE account_no = 'S001'`, then read S001's balance | error **3819** (`chk_balance`), and the balance is still **5000.00** |
| 11 | `executeUpdate("UPDATE accounts SET frozen = TRUE WHERE account_no = 'Z999'")` | returns **0** (no row matched). That's not an error: the return value is how you notice it (used in M11). |
| 12 | `connect(url, "payvault", "wrong")` | `SQLException`, error code **1045**, SQLState **28000**: `Access denied for user 'payvault'@'localhost' (using password: YES)` |
| 13 | Keep a reference to the `Connection` from check 1 and print `isClosed()` after its try-with-resources block | **true** |
| 14 | Stop the MySQL service (`Stop-Service MySQL84` as admin), run check 1, then start it again | `CommunicationsException`, SQLState **08S01**: `Communications link failure` |
| 15 | All earlier checks | unchanged, 0 `ERROR` lines |

For each rejected statement, print the class name, `getErrorCode()`, `getSQLState()` and the first line of `getMessage()`.

### Part B
- `git status` shows `sql/schema.sql`, `sql/seed.sql`, `db.properties.example` and `DBConnection.java`, but **not** `db.properties`.
- The console app (`Main`) still works exactly as in M9: it still uses the file storage until M11.

## 🎤 Be ready to answer (review + viva)
1. Draw JDBC's 2-tier architecture with PayVault's classes. Where would a 3-tier version put the database calls?
2. Name the four JDBC driver types. Which type is MySQL Connector/J, and why?
3. List the JDBC steps. Why don't we need `Class.forName("com.mysql.cj.jdbc.Driver")` any more?
4. What does each part of `jdbc:mysql://localhost:3306/payvault` mean?
5. `executeQuery` vs `executeUpdate` vs `execute`: what does each return, and when do you use each?
6. Why `getBigDecimal` and not `getDouble`? What would `DOUBLE` columns do to balances?
7. What's the difference between an error code and an SQLState? Which one is portable between databases?
8. Why does the schema have `CHECK` and `FOREIGN KEY` constraints when Java already validates everything?
9. Why a separate `payvault` user instead of `root`? Why is `db.properties` ignored but `db.properties.example` committed?
10. Why does `executeUpdate` returning 0 matter, when there's no exception?
11. What does try-with-resources close, and in which order, when a `Connection`, a `Statement` and a `ResultSet` are opened in one header?

## 📝 EST link
JDBC architecture (2-tier / 3-tier) · the 4 driver types · JDBC steps (write them in order) · connection URL format · `DriverManager.getConnection` · `Statement` and `executeQuery` / `executeUpdate` return types · `ResultSet.next()` and getters · `SQLException` (error code, SQLState) · SQL DDL/DML basics

## Suggested commits
1. `Add MySQL schema and seed data`
2. `Add MySQL driver and DBConnection with db.properties` (with `db.properties.example`, **without** `db.properties`)
3. `Add M10 database checks`, plus D12 in `DESIGN.md`

Then push and say **"review M10"**. In between, you can ask **"check M10.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U11 16–23 for connecting, 42–44 for `ResultSet`. If MySQL won't install or start, ask for **"M10 setup help"**. Otherwise ask for **"M10 hint 1"**.
