# M16 — JavaFX: The Transfer Dialog, Validation, Alerts and Dialogs

**Phase 4 · Week 4 · ~1–2 days · Unit 12 (secondary stages) and Unit 13 (events, validation, alerts, dialogs)**

## Goal
M15's dashboard only **reads** the account. M16 lets the GUI **move money** for the first time, through a **Transfer** window that covers almost all of Unit 13:

1. A **secondary `Stage`** that is **modal** (`Modality.APPLICATION_MODAL`): while it's open, the dashboard can't be clicked
2. **Live validation** with `ChangeListener`s: as you type, the window shows who you're sending to and `Max transferable: ₹X`, and the **Send** button stays **disabled** until the input is valid
3. All **four validation types** from U13: **empty**, **numeric** (`NumberFormatException`), **range** and **format** (regex)
4. **Alerts:** a `CONFIRMATION` before sending (`showAndWait()` → `Optional<ButtonType>`), an `ERROR` showing each custom exception's message, and an `INFORMATION` on success
5. A **`TextInputDialog`** that asks for the PIN again before a **large** transfer (₹10,000 or more)
6. After a successful transfer, the dashboard **refreshes** (new balance, new history row)

The money rules (frozen, daily limit, minimum balance, overdraft, same account) are **not** rewritten in the UI. The dialog calls `WalletService.transfer(...)`, exactly as the console does, and shows the exception's message if it refuses. The live checks only give **early feedback**.

## 📚 Reference slides

| If you're stuck on… | Deck | Slides |
|---|---|---|
| Primary vs secondary `Stage` | U12 JavaFX GUI | 31 |
| **Creating a second window** (`new Stage()`, its own `Scene`) | U12 | 32. ⚠️ It imports `javafx.scene.*`, but `Button` / `Label` are in `javafx.scene.control` (see REFERENCES "Known slide errors") |
| **Modality** (`initModality`, `APPLICATION_MODAL`, `WINDOW_MODAL`, `NONE`) | U12 | 33 |
| `GridPane` for the form | U12 | 44–49 |
| Event source / event object / handler | U13 JavaFX Events | 6–9 |
| Handlers: anonymous class vs lambda | U13 | 10–14 |
| `ChangeListener`, `textProperty()` | U13 | 17–22 |
| **Input validation** and why | U13 | 23 |
| **The four validation types**: empty, numeric, range, format (regex) | U13 | 24–25 |
| A complete validated form (`NumberFormatException`, `matches(regex)`) | U13 | 26–28 |
| User feedback | U13 | 29 |
| **`Alert`**: INFORMATION, ERROR, CONFIRMATION; `setTitle`, `setHeaderText`, `setContentText` | U13 | 30–33 |
| **Alert types table** | U13 | 34 |
| **Dialogs**: `Dialog`, `TextInputDialog` (returns `Optional<String>`), `ChoiceDialog`, custom `Dialog` | U13 | 35–38 |
| `Optional`: `isPresent()`, `get()`, `ifPresent()` | U7 Collections | 134–144 |
| `initOwner(window)` | **Not in the slides.** Tells JavaFX which window the dialog belongs to, so it opens centred over it and stays in front of it. | — |
| `button.setDisable(true)` | **Not in the slides.** A disabled button is greyed out and fires no `ActionEvent`. | — |
| `scene.getWindow()` / `node.getScene()` | **Not in the slides.** How a view finds the window it is in, without being given the `Stage`. | — |

## Files (package `com.payvault.ui.fx`)

| File | Kind | Role |
|---|---|---|
| `TransferDialog.java` | new class | the modal secondary `Stage`: form, listeners, validation, alerts, the PIN dialog, the call to `WalletService.transfer` |
| `DashboardView.java` | change | a **Transfer…** button in the left menu; opens the dialog; refreshes after a transfer; logs out if the account gets locked |
| `PayVaultApp.java` | change | passes `wallet` and `auth` to `DashboardView` |

No changes below `ui`. In particular, **don't add a `note` to transfers**: `WalletService.transfer(from, to, amount)` has no note parameter, and changing the service, the model and both DAOs is out of scope (say so in D18).

## Requirements

### 1. `PayVaultApp` and `DashboardView`
- `DashboardView(Account account, String storage, WalletService wallet, AuthService auth, Runnable onLogout)`.
- Add a third menu button **Transfer…** (full width, lambda handler) under History.
- Its handler creates a `TransferDialog` and calls its `show()` method. Pass it:
  - the **owner window**: `root.getScene().getWindow()`
  - `wallet`, `auth`, the logged-in `account`
  - `onSuccess`: a `Runnable` that calls `showOverview()` (rebuilt, so it shows the new balance; D17 pays off here)
  - `onLocked`: `onLogout` (if the PIN check locks the account, the user is thrown out)

### 2. `TransferDialog` — the window
- Constructor `TransferDialog(Window owner, Account from, WalletService wallet, AuthService auth, Runnable onSuccess, Runnable onLocked)`.
- A **new `Stage`**:
  - `initOwner(owner)` and **`initModality(Modality.APPLICATION_MODAL)`**
  - title `Transfer from S001`, not resizable
  - a `Scene` (about 400 × 260) whose root is a `GridPane` (padding 20, gaps 10 / 10)
- `show()` calls **`stage.showAndWait()`**: the code after it waits until the window closes.
- **Layout:**

  | Row | Column 0 | Column 1 |
  |---|---|---|
  | 0 | "To account" | `toField` (prompt `e.g. C001`) |
  | 1 | | `recipientLabel` (grey): who you're sending to |
  | 2 | "Amount (₹)" | `amountField` (prompt `e.g. 500`) |
  | 3 | | `hintLabel` (grey): `Max transferable: ₹4000.00` |
  | 4 | an `HBox` (right-aligned): **Cancel** · **Send** (the default button), spanning 2 columns | |

- **Cancel** closes the window (`stage.close()`). **Send** calls `send()`.

### 3. Live validation (two lambda `ChangeListener`s)
- **Max transferable** = the smaller of `from.withdrawableAmount()` and `Account.DAILY_TRANSFER_LIMIT − from.getTransferredToday()` (never below 0). Work it out once when the dialog opens.
- A listener on **`toField.textProperty()`**: upper-case the text, then show one of these in `recipientLabel`:
  - empty → nothing
  - **format** wrong (doesn't match `^[SC]\d{3}$`) → `Format: S or C followed by 3 digits`
  - your own number → `You can't transfer to your own account`
  - no such account (`wallet.lookup(...)` is empty) → `No account C999`
  - otherwise → `→ Ritesh (CurrentAccount)`
- A listener on **`amountField.textProperty()`**: show one of these in `hintLabel`:
  - empty → `Max transferable: ₹4000.00`
  - **numeric** wrong (`new BigDecimal(text)` throws `NumberFormatException`) → `Not a number`
  - more than 2 decimal places → `At most 2 decimal places`
  - **range** wrong: ≤ 0 → `Must be more than ₹0`; above max → `Max transferable: ₹4000.00` (in red)
  - otherwise → `Max transferable: ₹4000.00` (grey)
- After **either** listener runs, call `updateSendButton()`: Send is **enabled only if both fields are valid** (`sendButton.setDisable(!valid)`).
- Put the checks in two small methods, `recipientProblem(String)` and `amountProblem(String)`, that return the problem text or `null`. The listeners **and** `send()` both use them.

### 4. `send()`
1. **Validate again** (empty, format, numeric, range) with the same two methods. Normally the button is disabled anyway, but a disabled button is only UI state: a later change or a missed listener case could enable it, so `send()` never relies on it alone to keep bad input out.
2. **CONFIRMATION alert** (owner: the dialog stage). Title `Confirm transfer`, header `Send ₹500.00 to Ritesh (C001)?`, content `Your balance after: ₹4500.00`. Then:
   ```
   Optional<ButtonType> answer = confirm.showAndWait();
   ```
   Anything but `ButtonType.OK` (Cancel, or closing the alert with ✕) → return, leaving the dialog open.
3. **Large transfer (≥ ₹10,000):** a **`TextInputDialog`**, header `Large transfer: enter your PIN again`. `showAndWait()` returns `Optional<String>`; if it's empty (cancelled) → return. Otherwise check the PIN with **`auth.login(from.getAccountNo(), pin)`**, so the wrong-PIN count, the lock and `security.log` all work exactly as at login.
4. `wallet.transfer(from.getAccountNo(), to, amount)`.
5. **INFORMATION alert**: header `Transfer complete`, content `Sent ₹500.00 to C001. New balance: ₹4500.00`. Then close the dialog and run `onSuccess`.
6. **Errors**, each in an **ERROR alert** whose content is `e.getMessage()` (the dialog stays open so the user can fix the input):
   - `IncorrectPinException` → header `Wrong PIN`
   - `AccountLockedException` → header `Account locked`; after the alert, close the dialog and run **`onLocked`**
   - any other `WalletException` (insufficient balance, daily limit, frozen, not found, same account) → header `Transfer refused`
   - `InvalidAmountException` (unchecked, from `Validator`) → header `Invalid amount`

   Order the `catch` blocks from most specific to least specific (U6 slides 7–9). The compiler refuses the wrong order; that's a viva question.

## Rules
- ❌ No money rules in the UI: the live checks are for feedback only, and `WalletService.transfer` makes the final decision
- ❌ No `System.out`: every message goes to a label or an alert
- ❌ `TransferDialog` doesn't know `DashboardView` or `PayVaultApp`: it receives the owner `Window` and two `Runnable` callbacks
- ✅ Every alert and dialog gets `initOwner(stage)`, so it appears over the transfer window
- ✅ The PIN re-check goes through `AuthService`, never `account.verifyPin` directly, so it is logged
- ✅ The console still works unchanged

## 🤔 Design decision (D18)
**How does the GUI make a transfer safely and clearly?** You implement a **modal secondary `Stage`** with live `ChangeListener` validation, a disabled-until-valid Send button, re-validation in `send()`, a confirmation alert, a PIN re-check for large amounts through `AuthService`, and errors shown as alerts with the exception's own message. Discuss:
- a modal secondary `Stage` vs a page in the dashboard's centre vs a custom `Dialog<T>` (U13 38). Why `APPLICATION_MODAL` and not `WINDOW_MODAL` or `NONE` (U12 33)?
- why validate **twice** (live in listeners, and again in `send()`), and why the service checks a **third** time anyway
- why the UI's "max transferable" is only a hint (what if another transfer happened in between? the console on the same data?)
- why login errors were a red `Label` (D16) but transfer errors are `Alert`s
- why the PIN re-check uses `auth.login` and not `account.verifyPin`
- known limits: `TextInputDialog` shows the PIN as **plain text** (a custom `Dialog` with a `PasswordField` would fix it); no note on transfers; the ₹10,000 threshold is a constant in the UI, not a bank rule in the service; the transfer runs on the JavaFX Application Thread (a slow database freezes the window, D16)

## ✅ Done when (manual, in the running app)
Start from fresh demo data if you can: S001 (Savings, ₹5000, minimum balance ₹1000) and C001 (Current, ₹2000, overdraft ₹5000). With other balances, work the expected numbers out the same way. Close the console before starting the GUI.

| # | Do | Expected |
|---|---|---|
| 1 | Log in as S001, click **Transfer…** | a small window titled `Transfer from S001`, centred over the dashboard. Clicking the dashboard does **nothing** (modal). `Max transferable: ₹4000.00`. **Send** is greyed out. |
| 2 | Type `c0` | `Format: S or C followed by 3 digits` |
| 3 | Make it `c001` | `→ Ritesh (CurrentAccount)` |
| 4 | Make it `C999`, then `S001` | `No account C999`, then `You can't transfer to your own account` |
| 5 | `C001`, amount `abc` | `Not a number`; Send stays disabled |
| 6 | Amount `-5`, then `0`, then `10.555` | `Must be more than ₹0` (twice), then `At most 2 decimal places` |
| 7 | Amount `4500` | red `Max transferable: ₹4000.00`; Send disabled |
| 8 | Amount `500` | Send **enabled**. Press **Enter**: confirmation `Send ₹500.00 to Ritesh (C001)?`, `Your balance after: ₹4500.00` |
| 9 | Click **Cancel** in the confirmation | back in the transfer window, nothing sent |
| 10 | Send again, **OK** | information `Sent ₹500.00 to C001. New balance: ₹4500.00`; the window closes; Overview shows `₹4500.00`; History's first row is `TRANSFER_OUT -500.00 C001` |
| 11 | Log in as C001 / `4321`, open Transfer | `Max transferable: ₹7000.00` (₹2000 + ₹5000 overdraft). Send `6000` to S001: a confirmation, but **no** PIN dialog (below ₹10,000). |
| 12 | In the console, deposit `20000` into S001 and close it. In the GUI, as S001, send `12000` to C001 | after the confirmation, a `TextInputDialog` asks for the PIN. **Cancel** → nothing sent. Wrong PIN → `Wrong PIN` alert with `… 2 attempts(s) left`. Right PIN → sent. |
| 13 | Wrong PIN three times in that dialog | `Account locked` alert, the dialog closes, and you're back at the **login** screen. `security.log` shows the attempts. Unlock it afterwards in the **Bank admin** screen (M17) or re-seed. |
| 14 | *(Needs M17's **Bank admin** screen: the console can't freeze accounts.)* Freeze C001 there, then send to it from S001 | `Transfer refused`: `Account C001 is frozen`. Unfreeze afterwards. |
| 15 | **Cancel** in the transfer window, and the window's ✕ | the window closes, nothing sent, the dashboard is usable again |
| 16 | Run the console `Main` | still works exactly as before, and shows the GUI's transfers in the history |

## 🎤 Be ready to answer (review + viva)
1. Primary vs secondary stage. How did you create the second one, and what does `initOwner` add?
2. The three `Modality` values. What would change in PayVault with `NONE`?
3. `show()` vs `showAndWait()` on a `Stage`: where does your code continue in each case?
4. Name the four validation types and point to each one in `TransferDialog`.
5. Why is `new BigDecimal("abc")` caught as `NumberFormatException`? Is that checked or unchecked?
6. What does `confirm.showAndWait()` return? What's in the `Optional` if the user closes the alert with ✕?
7. `TextInputDialog.showAndWait()` returns `Optional<String>`. When is it empty?
8. The Send button is disabled while the input is invalid. Why does `send()` still validate?
9. Your catch order: why must `IncorrectPinException` come before `WalletException`? What does the compiler say if you swap them?
10. Alert vs dialog vs notification (U13 34–35, 39): give a PayVault example of each.
11. Handler vs listener: which ones does `TransferDialog` use, and for what?
12. Why can't the UI's `Max transferable` be the final check?

## 📝 EST link
Primary vs secondary stage · modality types · `initModality` · event source / object / handler · the four validation types with code · `NumberFormatException` · regex `matches` · alert types and their use · `showAndWait()` return values (`Optional<ButtonType>`, `Optional<String>`) · `TextInputDialog` / `ChoiceDialog` / custom `Dialog` · dialog vs notification · catch ordering for an exception hierarchy

## Suggested commits
1. `Add modal transfer dialog with live validation`
2. `Add confirmation, PIN re-check and error alerts to transfers`
3. `Add D18`

Then push and say **"review M16"**. In between, you can ask **"check M16.1"** … after each commit.

## Stuck?
Check the 📚 slides first: U12 31–33 for the second window and modality, U13 24–28 for validation, 30–33 for alerts and 36 for `TextInputDialog`. Then ask for **"M16 hint 1"**.
