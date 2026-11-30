# M17 — JavaFX: Registration, the Admin Screen, Notifications, CSS and a Clean Shutdown

**Phase 4 · Week 4 · ~2 days · Unit 13 (dialogs, notifications, the complete example) and Unit 12 (lifecycle `stop()`)**

## Goal
After M16, a customer can log in, look around and transfer money. M17 finishes the GUI so that it can do everything the console can, and looks like a finished app:

1. **Open an account** from the login screen: a **`ChoiceDialog`** picks Savings or Current, then a modal form collects the name, opening balance and PIN. This form **collects all errors and shows them together** (the "collect all errors" option that `DESIGN.md` set aside early on as "useful in forms").
2. **A bank admin screen**, reached from the login screen:
   - a `TableView` of every account, with **Freeze**, **Unfreeze** and **Unlock** buttons that are enabled according to the selected row (a selection listener)
   - **Apply monthly interest** and **Transaction report** (MySQL only), or **Back up now** (file only)
   - The console has no unlock or freeze menu; this screen is the first front end that has one.
3. **Notifications** (U13 39–40): a short green message such as `Statement exported ✓` that disappears by itself. Unlike an alert, it needs no click.
4. **Export statement** on the dashboard, which uses the notification.
5. **`styles.css`:** colours, the card, hover effects and the error/hint/notification styles move out of `setStyle(...)` calls into one stylesheet.
6. **A clean `stop()`** (Phase 4.1 of the plan): an automatic backup in file mode, the last log line, then the log files closed properly.

As always, nothing below `ui` changes: every action calls a method that already exists (`openSavingsAccount`, `freeze`, `unlock`, `applyMonthlyInterest`, `exportMonthlyStatement`, `backup`, …).

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| **Dialogs**, `ChoiceDialog` (returns `Optional<T>`) | U13 JavaFX Events | 35, **37** |
| `TextInputDialog`, custom `Dialog` (for comparison) | U13 | 36, 38 |
| **Dialog vs notification** table | U13 | **39** |
| **A notification as a `Label`** (`setStyle` with a green background) | U13 | **40** |
| A complete login app combining validation + alerts | U13 | 41–43 |
| **Summary**: handling vs listening vs validation vs alerts vs dialogs vs notifications | U13 | **44** |
| Validation types (empty, numeric, range, format) | U13 | 24–28 |
| Alerts (CONFIRMATION before freezing, ERROR, INFORMATION) | U13 | 30–34 |
| `ChangeListener` (selection → which buttons are enabled) | U13 | 17–22 |
| Secondary stage + modality (the registration form) | U12 JavaFX GUI | 31–33 |
| **`stop()`** and what belongs in it | U12 | 25–27 |
| Static members (`SavingsAccount.ANNUAL_RATE`) | U3 | 26–28 |
| `CallableStatement` (what Apply interest runs underneath) | U11 JDBC | 35–37 |
| Logging handlers (why close them) | U10 Logging | 18–21 |
| **JavaFX CSS**: `scene.getStylesheets().add(...)`, `getStyleClass().add(...)`, `-fx-` properties, `:hover` | **Not in the slides** (slide 40 only shows inline `setStyle`). [JavaFX CSS reference](https://openjfx.io/javadoc/21/javafx.graphics/javafx/scene/doc-files/cssref.html) | — |
| `PauseTransition` (hide the notification after 3 seconds) | **Not in the slides.** `javafx.animation.PauseTransition`: waits a `Duration`, then runs `setOnFinished(...)` **on the JavaFX Application Thread**, so it's safe to change the UI there (unlike `Thread.sleep`, which would freeze the window). | — |
| `getClass().getResource("/styles.css")` | **Not in the slides.** Finds a file in `src/main/resources` on the classpath. | — |
| `Hyperlink` | **Not in the slides.** A button that looks like a link; same `setOnAction`. | — |

## Files

| File | Kind | Role |
|---|---|---|
| `src/main/resources/styles.css` | new | every colour and style in one place |
| `ui/fx/Notification.java` | new class | a `Label` that shows a message and hides itself after 3 seconds |
| `ui/fx/RegisterDialog.java` | new class | the `ChoiceDialog` + the modal "open account" form |
| `ui/fx/AdminView.java` | new class | the admin screen (`BorderPane` + `TableView<Account>`) |
| `ui/fx/PayVaultApp.java` | change | creates `BackupService` / `JdbcAdminDAO`; `showAdmin()`, `openAccount()`; applies the stylesheet to every scene; the new `stop()` |
| `ui/fx/LoginView.java` | change | two links: **Open an account…** and **Bank admin** |
| `ui/fx/DashboardView.java` | change | **Export statement** button + notification |
| `LoginView`, `TransferDialog`, `BalanceCard`, `HistoryView` | change | inline `setStyle(...)` replaced by style classes |

## Requirements

### 1. `styles.css` (in `src/main/resources`)
- `PayVaultApp` gets one helper, `private Scene styled(Parent root, double w, double h)`, which creates the `Scene` and adds `getClass().getResource("/styles.css").toExternalForm()` to `scene.getStylesheets()`. Every scene uses it. `TransferDialog` and `RegisterDialog` add the same stylesheet to their own scenes.
- At least these classes, used everywhere instead of inline `setStyle`:

  | Class | Used for | Look |
  |---|---|---|
  | `.title` | the big "PayVault" heading, "Bank admin" | bold, 24px |
  | `.error` | red messages | `#c0392b` |
  | `.hint` | grey helper text | `#7f8c8d` |
  | `.ok` | green "→ Ritesh" | `#27ae60` |
  | `.notification` | the notification label | slide 40's look: light green background, dark green text, padding 8, rounded |
  | `.top-bar` | the dashboard / admin top bar | dark background `#2c3e50`, white text |
  | `.menu .button` | the left menu buttons | flat; **`:hover`** changes the background |
  | `.card` | the balance card's `Rectangle` | `-fx-fill: #2c3e50;` (the `Rectangle` loses its `setFill`) |
- Switching between `.hint`, `.error` and `.ok` on one label: `label.getStyleClass().removeAll("hint", "error", "ok")`, then `add(...)` the new one.

### 2. `Notification`
- Wraps a `Label` (style class `notification`), hidden at first (`setVisible(false)`, and `setManaged(false)` so it takes no space).
- `show(String text)`: set the text, make it visible and managed, then start a `PauseTransition(Duration.seconds(3))` whose `setOnFinished` hides it again. A second `show` while one is visible restarts the timer (keep **one** `PauseTransition` in a field and call `playFromStart()`).
- `getNode()` returns the `Label`.

### 3. Open an account (`RegisterDialog`)
- `LoginView` gets two `Hyperlink`s under the storage label: **Open an account…** and **Bank admin**. It doesn't open anything itself: its constructor takes two more `Runnable`s, `onOpenAccount` and `onAdmin` (callbacks, D16).
- `PayVaultApp.openAccount()`:
  1. a **`ChoiceDialog<String>`** with `Savings` (default) and `Current`, header `Which kind of account?`, owner = the main stage. `showAndWait()` returns `Optional<String>`; empty → stop.
  2. `new RegisterDialog(stage, type, wallet).show()`
- `RegisterDialog`: a modal secondary `Stage` (owner, `APPLICATION_MODAL`, title `Open a Savings account`), a `GridPane` with:
  - Name (`TextField`)
  - Opening balance ₹ (`TextField`, prompt `0 or more`)
  - PIN and Confirm PIN (`PasswordField`s)
  - a red `.error` label spanning both columns
  - Cancel · **Create** (default button)
- **Create** validates **every field and collects all the problems in a `List<String>`**, then shows them **together**, one per line, in the error label:

  | Field | Check | Type | Message |
  |---|---|---|---|
  | Name | not blank | empty | `Enter your name` |
  | Name | matches `^[A-Za-z][A-Za-z .'-]{1,39}$` | format | `Name: letters, spaces, . ' - (2–40 characters)` |
  | Opening | `new BigDecimal(...)` (blank counts as 0) | numeric | `Opening balance must be a number` |
  | Opening | ≥ 0 and at most 2 decimals | range | `Opening balance: 0 or more, at most 2 decimals` |
  | PIN | matches `\d{4}` | format | `PIN must be exactly 4 digits` |
  | Confirm | equals PIN | — | `The two PINs don't match` |

- No problems → `wallet.openSavingsAccount(name, opening, pin)` (or `openCurrentAccount`). Catch `IllegalArgumentException | InvalidAmountException` → show its message in the error label (the service has the last word, D18).
- Success → **INFORMATION** alert: header `Account created`, content `Your account number is S003. Log in with it and your PIN.` Then close the dialog.

### 4. The admin screen (`AdminView`)
- `PayVaultApp.showAdmin()` → `new AdminView(wallet, admin, backups, storage, this::showLogin)` → `styled(view.getRoot(), 820, 520)`.
  - `admin` is a `JdbcAdminDAO` (MySQL) or `null`; `backups` is a `BackupService` (file) or `null`. Create them in `init()`, the same way `Main` does.
- **No admin password**, the same as the console's Admin menu. Write it down as a known limit in D19.
- A `BorderPane`:
  - **top:** a `.top-bar` `HBox` with `Bank admin · storage: MySQL`, a spacer, and **Back to login**
  - **center:** a `VBox` with the `TableView<Account>` (columns `Account`, `Holder`, `Type`, `Balance`, `Status`) and the notification under it
  - **right:** a `VBox` of action buttons, all as wide as the column
- **Status** column: `Locked` if `isLocked()`, else `Frozen` if `isFrozen()`, else `Active` (a lambda cell value factory, like M15's Date column). **Type** = `getClass().getSimpleName()`. **Balance** with 2 decimals.
- Rows: `wallet.getAllAccounts(Comparator.comparing(Account::getAccountNo))` in an `ObservableList`. A `refresh()` method reloads it after every action.
- **Selection listener** (lambda on `selectedItemProperty()`): enables only the buttons that make sense for the selected row:

  | Button | Enabled when |
  |---|---|
  | Freeze | a row is selected and it's **not** frozen |
  | Unfreeze | a row is selected and it **is** frozen |
  | Unlock | a row is selected and it **is** locked |

  With no selection, all three are disabled. Call the same `updateButtons()` method after `refresh()`, because the selected account's state has changed.
- **Freeze:** a **CONFIRMATION** alert (`Freeze C001 (Ritesh)? They won't be able to send or receive money.`) → `wallet.freeze(no)` → `refresh()` → notification `C001 frozen ✓`. **Unfreeze** and **Unlock** need no confirmation (they make things less strict) → `C001 unfrozen ✓` / `S001 unlocked ✓`.
- **Apply monthly interest** (enabled only when `admin != null`):
  1. CONFIRMATION alert
  2. `admin.applyMonthlyInterest(SavingsAccount.ANNUAL_RATE)`
  3. `wallet.reload()`, because the database changed the balances (D15)
  4. `refresh()`
  5. notification `Interest credited to 2 account(s) ✓`
  - On `WalletException` (already applied this month) → an **ERROR** alert with its message.
- **Transaction report** (MySQL only): `admin.transactionReport(5)` joined with `\n` into an **INFORMATION** alert (header `Transaction report`).
- **Back up now** (enabled only when `backups != null`): `backups.backup()` → notification `Backup saved: backup/wallet-….dat ✓`; `IOException` → ERROR alert.
- `AccountNotFoundException` can't really happen here (the rows come from the wallet), but it's checked: catch it and show an ERROR alert rather than ignoring it.

### 5. Export statement (`DashboardView`)
- A fourth menu button, **Export statement**.
- `StatementService.exportMonthlyStatement(account, YearMonth.now(), Path.of("exports"))` → notification `Statement exported ✓ exports/…`.
- `IOException` → ERROR alert, header `Could not export the statement`.
- The `Notification` goes in the **bottom** region, next to the status label (put both in an `HBox`).

### 6. A clean `stop()`
In this order:
1. print `4. stop() on thread: …` (as before)
2. file storage only (`backups != null`): `backups.backup()` and log INFO `Automatic backup saved to …`; on `IOException`, log WARNING. **No UI here**: the window is already gone.
3. `LOG.info("PayVault GUI closed")`
4. close every handler of `LogConfig.appLogger()` (`handler.close()` flushes and releases the `wallet.log.lck` / `security.log.lck` files)

## Rules
- ❌ Nothing below `ui` changes. If you think you need a new service method, check the existing ones first.
- ❌ No inline `setStyle(...)` left in `ui/fx`: every style comes from `styles.css`
- ❌ No `Thread.sleep` to hide the notification: it would freeze the whole window (U12 slide 7)
- ❌ No UI code in `stop()`
- ✅ A **notification** for routine successes (exported, frozen, backed up); an **alert** only when the user must decide something (confirmation) or must not miss it (errors). Be ready to justify every choice with U13 slide 39.
- ✅ Freezing always asks for confirmation; unfreezing and unlocking don't
- ✅ The console still works unchanged

## 🤔 Design decision (D19)
**How do the last GUI pieces fit together?** Discuss:
- notification vs alert vs dialog (U13 39, 44): which PayVault action uses which, and why
- the registration form **collects all errors** while the transfer window (D18) shows problems **live** and the login (D16) shows **one** message. Why do different forms deserve different styles?
- `ChoiceDialog` before the form vs a `ComboBox` / `RadioButton`s inside it (both work; why did the plan pick the dialog?)
- enabling buttons from the **selection listener** vs leaving them enabled and showing an error after the click
- a stylesheet vs inline `setStyle` (slide 40's way): what changes when the bank wants a new colour?
- `PauseTransition` vs `Thread.sleep` vs a background thread for the 3-second notification
- what `stop()` should and shouldn't do, and why the auto-backup is file-only (MySQL keeps its own data safe; how would you back it up? `mysqldump`)
- known limits: **no admin password** (anyone at the login screen can freeze accounts; a real bank would have admin users with their own hashed passwords and roles); the admin and a customer can't be logged in at the same time in one window; the report's `n` is fixed at 5

## ✅ Done when (manual, in the running app)
MySQL storage unless the row says file. Close the console before starting the GUI.

| # | Do | Expected |
|---|---|---|
| 1 | Start the app | the same login screen, now styled from `styles.css`, with **Open an account…** and **Bank admin** links |
| 2 | **Open an account…** → **Cancel** in the ChoiceDialog | nothing happens |
| 3 | **Open an account…** → `Current` → click **Create** with everything empty | the red label lists **two** problems at once: `Enter your name` and `PIN must be exactly 4 digits`. (An empty opening balance counts as 0, and two empty PINs do match.) |
| 4 | Name `R2D2`, opening `abc`, PIN `12a4`, confirm `1234` | four lines: name format, `Opening balance must be a number`, PIN format, `The two PINs don't match` |
| 5 | Name `Priya Sharma`, opening `1500`, PIN `2468` twice | `Account created`: `Your account number is C002…` (the next free C number). Log in with it: the dashboard shows ₹1500.00. |
| 6 | **Bank admin** | the admin screen: every account, `Active` / `Frozen` / `Locked` status, the three account buttons disabled |
| 7 | Select C001 | **Freeze** enabled; Unfreeze and Unlock disabled |
| 8 | **Freeze** → Cancel, then **Freeze** → OK | first nothing; then the row shows `Frozen`, Freeze is disabled and Unfreeze enabled; green `C001 frozen ✓` appears under the table and **disappears after 3 seconds**; `security.log` has the line |
| 9 | Back to login, log in as S001, transfer ₹100 to C001 | `Transfer refused`: `Account C001 is frozen` |
| 10 | Admin: **Unfreeze** C001 | `Active`, `C001 unfrozen ✓` |
| 11 | Lock an account with 3 wrong PINs at login, then Admin | it shows `Locked`; selecting it enables **Unlock**; Unlock → `Active`, and you can log in again |
| 12 | **Apply monthly interest** → OK | `Interest credited to N account(s) ✓`; the Savings balances in the table went up. Again → ERROR alert `Interest has already been applied this month` |
| 13 | **Transaction report** | an information alert: the total and the first 5 lines, as in the console |
| 14 | Dashboard → **Export statement** | `Statement exported ✓ exports/…`, gone after 3 s; the file exists. Click it twice quickly: the message stays the full 3 seconds after the second click. |
| 15 | Hover over the menu buttons | the background changes (CSS `:hover`) |
| 16 | **File storage** (rename `db.properties`): Admin | Apply interest and Report disabled; **Back up now** → `Backup saved: …` and the file is in `backup/` |
| 17 | File storage: close the window | the Run window prints `4. stop()…`; `wallet.log` ends with `Automatic backup saved to …` then `PayVault GUI closed`; a new file in `backup/`; no `.lck` files left in `logs/` |
| 18 | `grep -rn "setStyle" src/main/java/com/payvault/ui/fx` | no results |
| 19 | Run the console `Main` | still works, and sees the new account, the freeze/unfreeze and the interest |

## 🎤 Be ready to answer (review + viva)
1. Dialog vs notification (U13 39). Name three PayVault notifications and two dialogs, and say why each is the right kind.
2. What does `ChoiceDialog<String>.showAndWait()` return? What if the user presses Esc?
3. Why does the registration form show all its errors at once, while the login form shows only one?
4. How does the admin screen decide which buttons are enabled? Is that a handler or a listener?
5. Why does Freeze ask for confirmation but Unlock doesn't?
6. Why must the admin screen call `wallet.reload()` after applying interest? (D15)
7. Why not `Thread.sleep(3000)` to hide the notification? Which thread would sleep?
8. How does a `Scene` find `styles.css`? What happens if the file is missing?
9. What is the order of rules when a node has both a style class and an inline `setStyle`?
10. List what `stop()` does, in order. Why no `Alert` in `stop()`? Why close the log handlers?
11. Anyone can open the admin screen. How would a real bank protect it?
12. U13 slide 44: fill in the six rows (handling, listening, validation, alerts, dialogs, notifications) with a PayVault example each.

## 📝 EST link
Dialog vs notification table · `ChoiceDialog` / `TextInputDialog` / custom `Dialog` and their `Optional` results · alert types · the U13 summary table (slide 44) · the complete login example (41–43) · validation types · the lifecycle and what belongs in `stop()` · logging handlers and `close()`

## Suggested commits
1. `Add styles.css and notifications`
2. `Add account registration with ChoiceDialog`
3. `Add admin screen with freeze, unlock, interest and backup`
4. `Add statement export and clean shutdown`, plus D19

Then push and say **"review M17"**. In between, you can ask **"check M17.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U13 37 for `ChoiceDialog`, 39–40 for notifications, 44 for the summary; U12 25–27 for `stop()`. Then ask for **"M17 hint 1"**.
