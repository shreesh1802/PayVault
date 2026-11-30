# M14 — JavaFX: Setup, Lifecycle and the Login Screen

**Phase 4 · Week 4 · ~1–2 days · Unit 12 (and 13)**

## Goal
Phase 4 puts a **graphical interface** on PayVault. Everything underneath stays exactly as it is: `WalletService`, `AuthService`, the DAOs, MySQL or the file, the logs. The GUI is just another "front door", next to the console. The architecture from the very first README pays off once more: the UI layer only **calls** the service layer.

M14 builds the foundation:
1. **JavaFX in the project** (done for you in `pom.xml`), and a **launcher** that starts it correctly
2. The **application lifecycle**: constructor → `init()` → `start(Stage)` → `stop()`, and **which thread** each runs on (a classic EST question)
3. **`Stage` and `Scene`**, and switching scenes
4. A **login screen** laid out with a **`GridPane`** (including column spans), with event handlers written as a **lambda** and as an **anonymous class**
5. After a successful login, a simple **welcome screen** with a Logout button. M15 replaces it with the real dashboard.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| What JavaFX is, its architecture layers | U12 JavaFX GUI | 2–4 |
| The lifecycle overview | U12 | 5 |
| `Stage`, `Scene`, scene graph, nodes | U12 | 6, 8–11 |
| The single UI thread | U12 | 7 |
| A first JavaFX program | U12 | 12–13 |
| Application structure (`extends Application`, `launch`) | U12 | 15–18 |
| `init()` | U12 | 19–20 |
| `start()`, building a `Scene` and showing the `Stage` | U12 | 21–24 |
| `stop()` | U12 | 25–26 |
| **`init` vs `start` vs `stop` comparison table** | U12 | 27 |
| Why layout panes | U12 | 34–35 |
| `VBox` (the welcome screen) | U12 | 40–43 |
| **`GridPane`, `add(node, col, row, colSpan, rowSpan)`** | U12 | 44–49 |
| `setOnAction`, `EventHandler<ActionEvent>`, anonymous class vs lambda | U13 JavaFX Events | 6–16 (anonymous: 10–12, lambda: 13–14) |
| Validation (empty fields) | U13 | 23–28 |
| `Consumer<T>` / `Runnable` as callbacks | Not in the slides. A `Consumer<Account>` is "something that accepts an account": the login view calls `onSuccess.accept(account)` without knowing what happens next. `Runnable` is the same with no argument. | — |
| `setDefaultButton(true)` | Not in the slides. Pressing **Enter** anywhere in the window fires that button. | — |

## Step 0: `pom.xml` (already done for you)
I've added JavaFX 21 (`javafx-controls`, which pulls in `javafx-graphics` and `javafx-base` for Windows) and the `javafx-maven-plugin`, configured to start `com.payvault.ui.fx.FxLauncher`. **Reload Maven** (⟳ in the Maven tool window), then commit `pom.xml` with your first M14 commit. Nothing else in `pom.xml` changed; `mvn exec:java` still starts the console.

## Files (new package `com.payvault.ui.fx`)

| File | Kind | Role |
|---|---|---|
| `FxLauncher.java` | class with `main` | starts the JavaFX application (see below) |
| `PayVaultApp.java` | `extends Application` | the lifecycle, the `Stage`, switching scenes |
| `LoginView.java` | class | builds the login screen (`GridPane`) and handles login |
| `WelcomeView.java` | class | a temporary screen after login (`VBox`), replaced in M15 |

`Main` (the console) stays as it is. PayVault now has **two front ends**.

## Requirements

### 1. `FxLauncher`
A plain class whose `main` calls `Application.launch(PayVaultApp.class, args);`. **Why a separate class?** If the class with `main` itself `extends Application`, the Java launcher refuses to start it from a normal classpath with *"Error: JavaFX runtime components are missing"* (the prototype hit exactly this). Starting through a class that doesn't extend `Application` avoids the check. You'll also see a harmless warning on startup, *"Unsupported JavaFX configuration: classes were loaded from 'unnamed module'"*: JavaFX prefers the module system, which PayVault doesn't use. Ignore it.

### 2. `PayVaultApp extends Application`
Fields: `WalletService wallet`, `AuthService auth`, `String storage`, `String startupError`, `Stage stage`, and a `Logger`.
- **Constructor:** print `1. constructor on thread: ` + `Thread.currentThread().getName()`
- **`init()`**: print `2. init() on thread: …`, then do the same setup as the console's `Main`: `LogConfig.setup(Path.of("logs"), Level.INFO)`, choose the DAO (`DBConnection.isConfigured() ? new JdbcAccountDAO() : new FileAccountDAO(…)`), create the `WalletService` (seed the two demo accounts if it's empty) and the `AuthService`, and log INFO. If loading throws `DataAccessException`, store the message in `startupError` instead.
  - **No UI code in `init()`:** it runs on the **JavaFX-Launcher** thread, not the JavaFX Application Thread. Creating controls or windows here isn't allowed.
- **`start(Stage primaryStage)`**: print `3. start() on thread: …`, keep the stage in the field, and set the title `PayVault`.
  - If `startupError != null`: show an `Alert` (`AlertType.ERROR`, header *"PayVault could not load its data"*, the error as content), wait for it (`showAndWait()`), then `Platform.exit()` and return.
  - Otherwise: `showLogin()` and `stage.show()`.
- **`stop()`**: print `4. stop() on thread: …`, and log INFO *"PayVault GUI closed"*. It runs when the last window closes (or on `Platform.exit()`).
- **`showLogin()`**: `new LoginView(auth, storage, this::showWelcome)` → `stage.setScene(new Scene(login.getRoot(), 420, 300))`
- **`showWelcome(Account account)`**: `new WelcomeView(account, this::showLogin)` → a new `Scene` on the same `Stage`

### 3. `LoginView`
- Constructor `LoginView(AuthService auth, String storage, Consumer<Account> onSuccess)`.
- Fields: a `GridPane root`, a `TextField` for the account number (prompt text `e.g. S001`), a `PasswordField` for the PIN (prompt `4 digits`), and a `Label message` (red: `setStyle("-fx-text-fill: #c0392b;")`, wrapping).
- A title `Label` "PayVault" (bold, size 24), a **Log in** button that is the **default button** (Enter) and as wide as the grid, and a grey `Storage: MySQL` / `Storage: file` label.
- **`GridPane` layout** (padding 24, gaps 10 / 12, centred):

  | Row | Column 0 | Column 1 |
  |---|---|---|
  | 0 | title, **spanning 2 columns** | |
  | 1 | "Account number" | account field |
  | 2 | "PIN" | PIN field |
  | 3 | Log in button, **spanning 2 columns** | |
  | 4 | message, **spanning 2 columns** | |
  | 5 | storage info, **spanning 2 columns** | |

  Use `root.add(node, col, row)` and `root.add(node, col, row, colSpan, rowSpan)`.
- The button's handler is a **lambda**: `loginButton.setOnAction(event -> login());`
- **`login()`**:
  1. clear the message
  2. read the account number (trim, upper-case) and the PIN
  3. **empty** → `Please enter your account number and PIN.`
  4. `auth.login(…)` → on success `onSuccess.accept(account)`
  5. `IncorrectPinException` → `Incorrect PIN: 2 attempt(s) left.` and clear the PIN field · `AccountLockedException` → its message, and clear the PIN · `AccountNotFoundException` → `No account X999.`

### 4. `WelcomeView`
A `VBox` (spacing 14, padding 24, centred) with:
- `Welcome, Aman!` (bold, 20)
- `SavingsAccount S001`
- `Balance: ₹5000.00`
- a **Log out** button whose handler is written as an **anonymous class**: `new EventHandler<ActionEvent>() { @Override public void handle(ActionEvent event) { onLogout.run(); } }`

## How to run it
- **IntelliJ:** open `FxLauncher` → click the green ▶ next to `main` → **Run 'FxLauncher.main()'**. (Not `PayVaultApp`: that gives "runtime components are missing".)
- **Maven:** `mvn javafx:run` in the Terminal tab.
- The four lifecycle lines print in IntelliJ's Run window; the INFO lines go to `logs/wallet.log`.

## Rules
- ❌ No business logic in the views: they **call** `AuthService` / `WalletService` and show the result or the exception's message
- ❌ No UI code in `init()`
- ❌ The views never print to `System.out`: messages go in a `Label` (or, from M16, an `Alert`)
- ✅ One handler as a lambda (Log in), one as an anonymous `EventHandler<ActionEvent>` (Log out), so you can compare them in the viva
- ✅ The console app (`Main`) keeps working unchanged

## 🤔 Design decision (D16)
**How is the GUI organised?** You implement one `Application` class that owns the `Stage` and switches **scenes**, with one small class per screen (`LoginView`, `WelcomeView`) that builds its own layout and receives callbacks (`Consumer<Account>`, `Runnable`) for "what happens next". Discuss:
- why the views don't know about each other or about `PayVaultApp` (the callbacks)
- one `Stage` with changing `Scene`s, vs a new window per screen
- why `init()` loads the data but builds no UI
- why the same `WalletService` serves both the console and the GUI
- why the login screen shows errors in a `Label` rather than a pop-up

(FXML and Scene Builder are the other common way to build JavaFX screens; mention why building them in Java code fits this project and the syllabus.)

## ✅ Done when (manual, in the running app)
Use the real data (MySQL if `db.properties` exists, otherwise the file). If S001's PIN state isn't fresh, unlock it first in the GUI's **Bank admin** screen (M17), or use C001 / `4321`.

| # | Do | Expected |
|---|---|---|
| 1 | Start `FxLauncher` | a 420 × 300 window titled **PayVault**: title, the two fields with prompt text, a wide **Log in** button, `Storage: MySQL` (or `file`). The Run window shows `1. constructor on thread: JavaFX Application Thread`, `2. init() on thread: JavaFX-Launcher`, `3. start() on thread: JavaFX Application Thread`. |
| 2 | Click **Log in** with both fields empty | red: `Please enter your account number and PIN.` |
| 3 | `x999` / `1234` | `No account X999.` |
| 4 | `s001` (lowercase) / `0000`, then press **Enter** (not the button) | `Incorrect PIN: 2 attempt(s) left.`, and the PIN field is cleared |
| 5 | `S001` / `1234` | the **welcome screen**: `Welcome, Aman!`, `SavingsAccount S001`, `Balance: ₹…` (the real balance) |
| 6 | **Log out** | back to an empty login screen |
| 7 | Three wrong PINs for C001 | 2 left → 1 left → `Account C001 is locked after 3 wrong PINs…`; then even `4321` is refused. `logs/security.log` shows the attempts. (Unlock C001 afterwards in the GUI's **Bank admin** screen from M17, or re-seed.) |
| 8 | Close the window | the Run window prints `4. stop() on thread: JavaFX Application Thread`; `wallet.log` ends with `PayVault GUI closed` |
| 9 | Rename `db.properties`, and put the word `garbage` in `data/wallet.dat` (after backing it up) | an **error alert**: *PayVault could not load its data*, then the app closes. Restore both afterwards. |
| 10 | Run the console `Main` | still works exactly as before |

## 🎤 Be ready to answer (review + viva)
1. List the lifecycle methods in order. Which thread runs each? Why may `init()` not create UI?
2. What are `Stage`, `Scene` and the scene graph? How does PayVault move from the login screen to the welcome screen?
3. Explain `root.add(title, 0, 0, 2, 1)`. What would happen to the layout without the span?
4. Compare the Log in handler (lambda) with the Log out handler (anonymous class). What does the compiler turn the lambda into?
5. Why is there a separate `FxLauncher` class?
6. Why does a `PasswordField` exist? What does `getText()` return from it?
7. What happens if you try to update a `Label` from a thread other than the JavaFX Application Thread? (U12 slide 7)
8. When exactly does `stop()` run? Name two ways to trigger it.
9. How does `LoginView` tell `PayVaultApp` that login succeeded, without knowing `PayVaultApp` exists?
10. The console and the GUI both use `AuthService.login`. What does that tell you about the design?

## 📝 EST link
JavaFX architecture layers · the lifecycle order + threads (the init/start/stop table, slide 27) · `Application.launch` · `Stage` vs `Scene` vs scene graph · `GridPane` methods and spanning (draw the grid for given `add(...)` calls) · `VBox` · event source / event object / handler · `EventHandler.handle()` · anonymous class vs lambda handlers

## Suggested commits
1. `Add JavaFX to pom.xml`
2. `Add JavaFX launcher and application lifecycle`
3. `Add login screen with GridPane and welcome screen`, plus D16

Then push and say **"review M14"**. In between, you can ask **"check M14.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U12 19–27 for the lifecycle and 44–49 for `GridPane`. Then ask for **"M14 hint 1"**.
