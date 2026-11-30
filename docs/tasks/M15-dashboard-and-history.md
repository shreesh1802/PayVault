# M15 — JavaFX: Dashboard, Balance Card and Live-Search History

**Phase 4 · Week 4 · ~1–2 days · Unit 12 (layouts) and Unit 13 (listeners)**

## Goal
M14 gave PayVault a window, a lifecycle and a login screen. After logging in you reach a placeholder `WelcomeView`. M15 replaces it with the real **dashboard**, which is a full desktop-app layout:

1. A **`BorderPane`** dashboard: a top bar (`HBox`: who's logged in + Log out), a left menu (`VBox`), a centre that **changes** when you pick a menu item, and a status bar at the bottom
2. An **Overview** page with a **balance card** built with a **`StackPane`** (a rounded rectangle with text layered on top), plus the five most recent transactions
3. A **History** page: a **`TableView`** of every transaction, newest first, with a **search box** that filters the table **as you type**, using a **`ChangeListener`**
4. A second listener on the table's **selection**, which shows the selected transaction in the status bar

This milestone is where **handlers vs listeners** stops being theory. A button click is an *event* (handler). Text changing or a row being selected is a *property change* (listener).

Still no business logic in the UI. The dashboard only **reads** the logged-in `Account` (`getBalance()`, `withdrawableAmount()`, `getRecentTransaction(5)`, `getHistoryNewestFirst()`). Changing money comes in M16 (the transfer dialog).

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| Why layout containers exist | U12 JavaFX GUI | 34–35 |
| **`HBox`**: the top bar, `setSpacing`, `setAlignment`, `setPadding` | U12 | 36–39 (methods table 39) |
| **`VBox`**: the left menu, the Overview page | U12 | 40–43 (methods table 43) |
| **`BorderPane`**: the five regions, one child per region, centre takes the rest | U12 | 50–54 (methods table 54). ⚠️ Slide 52's *title* says "GridPane", but the code is a `BorderPane` example. |
| **`StackPane`**: layering, overlays, alignment | U12 | 55–59 (methods table 59) |
| Scene graph (a layout inside a layout inside a layout) | U12 | 8–11 |
| `setOnAction` for the menu buttons | U13 JavaFX Events | 6–16 |
| **Event listener**, the Observer pattern | U13 | 17 |
| **Handler vs listener** comparison table | U13 | 18 |
| **`ChangeListener`**, `changed(observable, oldValue, newValue)` | U13 | 19 |
| Listening to a `TextField` as the user types | U13 | 20–21 |
| Other properties you can observe (`textProperty`, `selectedProperty`, …) | U13 | 22 |
| `TableView`, `TableColumn`, `setCellValueFactory`, `PropertyValueFactory` | **Not in the slides.** [JavaFX TableView docs](https://openjfx.io/javadoc/21/javafx.controls/javafx/scene/control/TableView.html). The docs' class description has a complete `Person` table example. | — |
| `ObservableList`, `FXCollections.observableArrayList()` | **Not in the slides.** A `List` that tells whoever is watching it (the `TableView`) when it changes, the same Observer idea as slide 17. | — |
| `ReadOnlyStringWrapper` / `SimpleStringProperty` | **Not in the slides.** Wraps a plain `String` as a property, for columns whose value you compute (a formatted date, a signed amount). | — |
| `Rectangle` with `setArcWidth` / `setArcHeight` | **Not in the slides** (`javafx.scene.shape`). The arcs round the corners. | — |
| `HBox.setHgrow(node, Priority.ALWAYS)` | **Not in the slides.** Lets one child (an empty `Region`) take all spare width, which pushes Log out to the right edge. | — |
| `DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")` | Not in the slides. [DateTimeFormatter (Java 21 API)](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/time/format/DateTimeFormatter.html) | — |

## Files (package `com.payvault.ui.fx`)

| File | Kind | Role |
|---|---|---|
| `DashboardView.java` | new class | the `BorderPane`: top bar, left menu, status bar; swaps the centre between Overview and History |
| `BalanceCard.java` | new class | the `StackPane` balance card |
| `HistoryView.java` | new class | the search box + `TableView` + the two listeners |
| `PayVaultApp.java` | change | `showWelcome` becomes `showDashboard` |
| `WelcomeView.java` | **delete** | replaced by the dashboard (move its anonymous Log out handler to `DashboardView`) |

## Requirements

### 1. `PayVaultApp`
- Replace `showWelcome(Account)` with **`showDashboard(Account account)`**: `new DashboardView(account, storage, this::showLogin)` → `stage.setScene(new Scene(dashboard.getRoot(), 820, 520))`.
- `showLogin()` now passes `this::showDashboard`. Going back to the login screen still uses the 420 × 300 scene.
- Call `stage.centerOnScreen()` after each scene change, because the window changes size.

### 2. `DashboardView` (a `BorderPane`)
Constructor `DashboardView(Account account, String storage, Runnable onLogout)`. Fields: the `BorderPane root`, the `Account`, and a `Label status`.

| Region | Contents |
|---|---|
| **top** | an `HBox` (spacing 12, padding 12, centred vertically): `Aman · SavingsAccount S001` (bold) · an empty `Region` that grows (`HBox.setHgrow(spacer, Priority.ALWAYS)`) · a **Log out** button |
| **left** | a `VBox` (spacing 8, padding 12) with two buttons, **Overview** and **History**, each as wide as the menu (`setMaxWidth(Double.MAX_VALUE)`) |
| **center** | the Overview page at first; swapped by the menu buttons |
| **bottom** | the `status` label (padding 6 12), default text `Storage: MySQL · logged in as S001` |
| right | nothing |

- **Log out** keeps the **anonymous `EventHandler<ActionEvent>`** from `WelcomeView`: it calls `onLogout.run()`.
- **Overview** / **History** use **lambdas**: `overviewButton.setOnAction(e -> showOverview());`
- `showOverview()` and `showHistory()` each **build a new page** and call `root.setCenter(...)`. Each also resets the status bar text.
- `showHistory()` gives `HistoryView` the status label (or a `Consumer<String>` that sets it), so the history page can report counts and selections **without knowing about `DashboardView`**. This is the same callback idea as D16.

### 3. The Overview page (built in `DashboardView.showOverview()`)
A `VBox` (spacing 14, padding 20) containing:
1. a `BalanceCard`
2. `Withdrawable now: ₹5000.00` (from `withdrawableAmount()`; for a current account it includes the overdraft)
3. a bold `Recent activity` heading
4. one `Label` per transaction from `getRecentTransaction(5)` (its `toString()` is fine), or `No transactions yet.` when the list is empty

### 4. `BalanceCard` (a `StackPane`)
- Constructor `BalanceCard(Account account)`, `getRoot()` returns the `StackPane`.
- **Bottom layer:** a `Rectangle` 300 × 130, arcs 24 × 24, fill `Color.web("#2c3e50")`.
- **Top layer:** a `VBox` (centred) with `Available balance` (white, size 13) and `₹5000.00` (white, bold, size 28). Format the amount with `setScale(2, RoundingMode.HALF_UP)`, the same as the console.
- The **order you add the children decides what is on top**: rectangle first, text second. Try it the other way round once and see what happens (it's a viva question).

### 5. `HistoryView`
- Constructor `HistoryView(Account account, Consumer<String> onStatus)` (or take the `Label`; your choice, defend it in D17). `getRoot()` returns a `VBox` (spacing 10, padding 16).
- **Search box:** a `TextField`, prompt text `Search type, note or account…`.
- **Table:** `TableView<Transaction>` with these columns:

  | Header | Value | How |
  |---|---|---|
  | `#` | `getId()` | `new PropertyValueFactory<>("id")` |
  | `Date` | `30-11-2026 14:05` | a **lambda** cell value factory + `DateTimeFormatter` |
  | `Type` | `TRANSFER_OUT` | `PropertyValueFactory<>("type")` |
  | `Amount` | `+500.00` for credits, `-500.00` for debits | a **lambda**, using `getType().isCredit()` |
  | `Account` | the counterparty, or blank | `PropertyValueFactory<>("counterparty")` |
  | `Note` | the note, or blank | `PropertyValueFactory<>("note")` |

  - Placeholder when nothing matches: `table.setPlaceholder(new Label("No matching transactions"))`
  - `table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY)` so the columns fill the width (it's deprecated in newer JavaFX but works in 21; the newer name is `CONSTRAINED_RESIZE_POLICY_FLAT_SUBTREE_COLUMNS`)
  - `VBox.setVgrow(table, Priority.ALWAYS)` so the table takes the remaining height
- **Data:** keep the full list (`all = account.getHistoryNewestFirst()`) and an `ObservableList<Transaction> shown` that the table displays (`table.setItems(shown)`). At the start, `shown` contains everything.
- **Listener 1, search (an anonymous `ChangeListener<String>`):**
  ```
  searchField.textProperty().addListener(new ChangeListener<String>() { ... changed(observable, oldValue, newValue) ... });
  ```
  Write it as an **anonymous class**, so the three parameters are visible exactly as on U13 slide 19. In `changed`, call a method `filter(newValue)`.
- **`filter(String text)`**:
  1. trim and lower-case the text
  2. rebuild `shown` from `all`: a transaction matches if the text is **empty**, or is contained (ignoring case) in its **type name**, **note**, **counterparty** or **amount** (`toPlainString()`). Watch out for `null` notes and counterparties.
  3. report `Showing 3 of 12 transactions` through `onStatus`
- **Listener 2, selection (a lambda):**
  ```
  table.getSelectionModel().selectedItemProperty().addListener((obs, oldTx, newTx) -> ...);
  ```
  When `newTx` isn't `null`, report `Selected #12 TRANSFER_OUT ₹500.00 · C001 · rent` (skip the parts that are `null`). `newTx` **is** `null` when the filter removes the selected row, so handle it.

## Rules
- ❌ No business logic and no money changes in the views. M15 only **reads** the account.
- ❌ No `System.out` in the views: everything the user needs to see goes to a `Label` or the status bar
- ❌ `HistoryView` doesn't know `DashboardView` exists, and neither knows `PayVaultApp`. Use callbacks, like M14.
- ✅ Exactly one anonymous **handler** (Log out) and one anonymous **listener** (search); everything else as lambdas
- ✅ The search must not modify `all`, and must not touch the account's history list
- ✅ The console (`Main`) still works unchanged

## 🤔 Design decision (D17)
**How does the dashboard switch pages, and how does the history search work?** You implement: a `BorderPane` whose **centre is replaced** (`setCenter`) by a **freshly built page** on every menu click, and a search that **rebuilds an `ObservableList`** from the full list on every keystroke. Discuss:
- swapping the centre of one `BorderPane` vs a new `Scene` per page (D16 used scenes for login ↔ dashboard; why not here too?)
- rebuilding a page on every click (always fresh, e.g. after an M16 transfer) vs building each page once and keeping it (keeps the search text, but can show a stale balance)
- the manual filter loop vs JavaFX's `FilteredList` + `setPredicate` (look it up; it isn't in the slides). Which would you pick in a real app, and why did you write the loop here?
- why the search is a **listener** on `textProperty()` and not a handler on a **Search** button (U13 slide 18)
- callback (`Consumer<String>`) vs passing the `Label` itself into `HistoryView`
- known limit: filtering 12 rows is instant, but what happens with 100,000 rows on every keystroke? (one idea: a short delay before filtering)

## 🧪 Experiment (E?, add it to DESIGN.md)
Open History and click the **Amount** column header to sort. Is the order right? Try amounts like `500.00`, `2000.00` and `90.00`. Write down what you expected, what happened, and **why**. (Hint: what type does your Amount cell value factory return?) You don't have to fix it, but say how you would.

## ✅ Done when (manual, in the running app)
Use the real data. Log in as S001 / `1234` (if it's locked, unlock it in the GUI's **Bank admin** screen from M17, or re-seed). If S001 has only its opening deposit, make a few deposits, a withdrawal and a transfer to C001 in the **console** first (and close the console before starting the GUI, as D16 says), so the table has something to filter.

| # | Do | Expected |
|---|---|---|
| 1 | Log in as S001 | an 820 × 520 window, centred: top bar `Aman · SavingsAccount S001` on the left and **Log out** at the far right; menu on the left; status bar `Storage: MySQL · logged in as S001` |
| 2 | Look at Overview | the dark rounded card with `Available balance` and the real balance (2 decimals) **on top of** the rectangle; `Withdrawable now: ₹…`; up to five recent transactions, newest first |
| 3 | Resize the window wider and taller | the top bar stretches (Log out stays at the right edge); the centre grows; the left menu keeps its width; the card stays centred in its column |
| 4 | Click **History** | the table, newest first, every transaction; `+` amounts for DEPOSIT / TRANSFER_IN / INTEREST, `-` for WITHDRAWAL / TRANSFER_OUT; dates like `30-11-2026 14:05`; status `Showing N of N transactions` |
| 5 | Type `transfer` (one letter at a time) | the table shrinks **as you type**, ending with only TRANSFER_IN / TRANSFER_OUT rows; the status count updates on every key |
| 6 | Type `OPENING` (capitals) | one row: the `Opening Balance` deposit (the search ignores case) |
| 7 | Type `c001` | only the transfers with C001 |
| 8 | Type `zzz` | an empty table showing `No matching transactions`; status `Showing 0 of N transactions` |
| 9 | Clear the search box | all N rows again |
| 10 | Click a row | the status bar shows `Selected #… TYPE ₹… · …` for that row. Now type a search that hides it: no exception in the Run window. |
| 11 | Click **Overview**, then **History** again | the search box is empty again (the page was rebuilt) |
| 12 | Log out | back to the 420 × 300 login screen, centred and empty |
| 13 | Log in as C001 / `4321` | `Ritesh · CurrentAccount C001`; `Withdrawable now` is higher than the balance (the overdraft) |
| 14 | Run the console `Main` | still works exactly as before |

## 🎤 Be ready to answer (review + viva)
1. Name the five regions of a `BorderPane`. Which region gets the leftover space when the window grows? What happens if you call `setLeft` twice?
2. Draw the dashboard's scene graph: `Scene` → `BorderPane` → … down to the balance amount `Label`.
3. In the `StackPane`, which child is on top, and why? What would you see if the `Rectangle` were added last?
4. `HBox` vs `VBox` vs `GridPane`: which one would you use for the top bar, the menu and the login form, and why?
5. **Event handler vs event listener** (U13 slide 18): give one of each from PayVault.
6. What are the three parameters of `ChangeListener.changed`? In your search listener, what are `oldValue` and `newValue` when the box holds `tra` and you type `n`?
7. Why does the selection listener receive `null` sometimes?
8. Why does the table update by itself when you change `shown`, without any `table.refresh()` call? (Observer pattern again)
9. `PropertyValueFactory<>("note")`: how does JavaFX find the value? What happens if you misspell it as `"notes"`?
10. Why was the dashboard put in the centre of one `BorderPane` instead of being a new `Scene` per page?
11. Your Amount column sort experiment: what went wrong, and why?

## 📝 EST link
Layout containers and their methods (HBox 39, VBox 43, GridPane 48, BorderPane 54, StackPane 59): be ready to sketch the window a given piece of layout code produces · BorderPane regions and "one child per region" · StackPane z-order · nesting layouts (scene graph) · event handler vs listener table · `ChangeListener` interface and `changed()` parameters · `textProperty()` / `selectedProperty()` · Observer pattern

## Suggested commits
1. `Add dashboard with BorderPane layout and balance card` (removes `WelcomeView`)
2. `Add transaction history table with live search`
3. `Add D17 and the amount-sorting experiment`

Then push and say **"review M15"**. In between, you can ask **"check M15.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U12 50–54 for `BorderPane`, 55–59 for `StackPane`, and U13 19–21 for `ChangeListener`. For `TableView`, read the class description in the JavaFX docs linked above. Then ask for **"M15 hint 1"**.
