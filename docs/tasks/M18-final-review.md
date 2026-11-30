# M18 — Final Review: Docs, Demo, Report and Viva Prep

**Phase 4 · Week 4 · ~1 day · all units**

## Goal
The code is complete: console and GUI, file and MySQL storage, D1–D19, E1–E8 and B1–B4. M18 adds **no features**. It makes the project ready to **hand in, demo and defend**:

1. **The README tells the truth.** It was written on day 1 as a plan, and a few things it promises don't exist (see the list below).
2. **`PROJECT_PLAN.md` is ticked off,** with every change from the plan marked, as M5 did for `Customer`.
3. **A fresh-clone check:** the project builds and runs from a clean checkout, and no secrets or runtime files are in git.
4. **A 5-minute demo** that works, rehearsed twice. The plan's script has one step that the GUI can't do.
5. **The report,** built mostly from what's already in `README.md` and `DESIGN.md`.
6. **Viva and EST prep:** every "Be ready to answer" list from M1–M17, plus the plan's viva questions, answered **in your own words**.

## 📚 Reference slides

| For… | Where |
|---|---|
| Which slides cover which milestone | `docs/REFERENCES.md` → *By milestone* (M0–M17) |
| A topic → slide index for every deck | `docs/REFERENCES.md` → *By deck* |
| What each phase drills for the EST | the **📝 EST prep** list at the end of each phase in `docs/PROJECT_PLAN.md` |
| Concept explanations linked to the code | `docs/NOTES.md` |
| Previous papers | `Desktop\java\Sample Papers` (the `study-quiz` skill can turn them into a mock paper: ask for "a mock EST on Units 11–13") |
| Maven commands, `pom.xml` | U5 Coding Conventions and Build Tools 20–25 |
| Naming and class layout conventions (for the clean-up pass) | U5 3–6, 12 |

## Part 1 — Make the README true

Fix every line below. Each one is in `README.md` today and doesn't match the code.

| Section | Says | Reality | Fix |
|---|---|---|---|
| 4 Customer | "Check balance, deposit, withdraw", "Change PIN" | console only; the GUI has balance and transfer but no deposit, withdraw or PIN change | mark which features are console-only, GUI-only or both (a small table with ✓ columns is clearest) |
| 4 Administrator | "View the security log" | not implemented in either front end | remove it, or say "written to `logs/security.log`" |
| 4 Administrator | "Bulk-import accounts", "restore the data file" | console only (main menu 3 and 5), file storage only | say so |
| 5 Tech stack | "Testing: JUnit 5" | `src/test` is empty; testing is `DemoChecks` + the manual "Done when" tables | write what you actually did |
| 6 Architecture | `Model … Customer` | `Customer` was dropped in M5 | remove it |
| 6 Packages | `TransactionDAO`, `IdGenerator` | don't exist; `InMemoryAccountDAO`, `JdbcTransferDAO`, `JdbcAdminDAO`, `ConnectionFactory`, `PinHasher` do | regenerate the tree from `src/main/java` |
| 6 Packages | `ui  LoginView, DashboardView, TransferDialog, AdminView` | `ui` has `ConsoleApp`; the views are in `ui.fx` with 11 classes | list `ui` and `ui.fx` separately |
| 6 Architecture | "switching … is a one-line change" | true, but now automatic: `DBConnection.isConfigured()` picks MySQL if `db.properties` exists | describe the real switch |
| 8 Unit 5 | "Javadoc" | almost no Javadoc comments | remove it, or write Javadoc for the public service methods first |
| 9 How to Run | "_To be completed once Phase 1 is in place._" | — | write it (Part 1b) |

### 1b. "How to Run" (section 9)
Cover, with exact commands:
- **Prerequisites:** JDK 21, Maven (or IntelliJ's bundled one), MySQL 8 (optional).
- **File storage (no setup):** without `db.properties`, both front ends use `data/wallet.dat` and seed S001 / C001.
- **MySQL:**
  1. run `sql/schema.sql`, `sql/procedures.sql`, `sql/seed.sql` (in that order; check the order in your own M10/M13 cards)
  2. copy `db.properties.example` to `db.properties` and fill it in
- **Run:** console `mvn exec:java`; GUI `mvn javafx:run`, or IntelliJ ▶ on **`FxLauncher`** (not `PayVaultApp`, and explain why in one line); checks `DemoChecks` ▶.
- **Demo logins:** S001 / `1234`, C001 / `4321`.
- **Where things are written:** `logs/`, `exports/`, `backup/`.

### 1c. Screenshots
Add a `docs/screenshots/` folder with 6–8 PNGs and show them in the README:
- login
- dashboard Overview
- History filtered by `transfer`
- the transfer window with a red hint
- the confirmation alert
- the admin screen with a `Frozen` row and the green notification
- the console menu

The report needs the same pictures.

## Part 2 — Close the plan
In `docs/PROJECT_PLAN.md` (47 boxes, none ticked yet):
- `[x]` everything that's done.
- Strike through what changed and say why, in one line, like the M5 `Customer` line. Likely candidates (check each one against the code):
  - **4.1** "`init()`: … open the DB connection": PayVault opens a connection per operation (D13), not one in `init()`.
  - **4.1** "`stop()`: close the DB connection": nothing to close, for the same reason.
  - **Phase 3** "demo flag `failMidTransfer`": it exists in `JdbcTransferDAO` and runs in `DemoChecks` M12, but the GUI's transfer goes through `WalletService` → `JdbcAccountDAO.saveAll` in one transaction (D13), not through `JdbcTransferDAO`.
  - **4.3** "`ChangeListener` on the amount field: shows 'Max transferable'": done (D18).
- Leave anything genuinely not done unticked and list it under **Known limits** in the report.

## Part 3 — Fresh-clone check
Do this in a **new folder**, not your working copy:

| # | Do | Expected |
|---|---|---|
| 1 | `git status` in your working copy | clean, everything pushed |
| 2 | `git ls-files \| findstr /i "db.properties wallet.dat .log backup exports"` | only `db.properties.example`. No real password, data or logs in git. |
| 3 | `git clone <your repo> C:\temp\pv-check` → `cd` there → `mvn clean compile` | `BUILD SUCCESS`, no errors. Note any warnings. |
| 4 | `mvn exec:java` (no `db.properties` in the clone) | the console starts on **file** storage and seeds S001 / C001 |
| 5 | `mvn javafx:run` | the GUI starts, `Storage: file`; log in as S001 |
| 6 | In your working copy (with `db.properties`): run `DemoChecks` | every M10–M13 check passes, none skipped unexpectedly |
| 7 | `grep -rn "System.out" src/main/java/com/payvault/ui/fx` | only the four lifecycle lines in `PayVaultApp` |
| 8 | `grep -rn "setStyle(" src/main/java/com/payvault/ui/fx` | nothing (M17) |
| 9 | Search for leftovers: `TODO`, commented-out code, unused imports (IntelliJ: **Code → Optimize Imports** on the whole project), unused methods (`PayVaultApp.getWallet()`, is anything calling it?) | removed or justified |
| 10 | IntelliJ **Code → Inspect Code** on `src/main` | no errors; read the warnings and fix the real ones |

## Part 4 — The 5-minute demo
The plan's script (`PROJECT_PLAN.md` → *5-minute demo script*) needs one change: step 3 ("turn on `failMidTransfer` → error alert") **can't be done in the GUI** (see Part 2). Show it with `DemoChecks` M12 instead, or with `sql/demo-transactions.sql`.

A script that works (rewrite `PROJECT_PLAN.md`'s with it):

| Time | Show | Say (one sentence) |
|---|---|---|
| 0:00 | GUI login → wrong PIN twice → right PIN | PINs are hashed; 3 wrong attempts lock the account; `security.log` records it (open it) |
| 0:45 | Dashboard → History → type `transfer` | `BorderPane` + `StackPane` card; a `ChangeListener` filters the `TableView` |
| 1:30 | Transfer… → `C0` / `abc` → valid → confirm | the four validation types live, a modal stage, CONFIRMATION → `Optional<ButtonType>` |
| 2:15 | Transfer to a frozen account (freeze it first in Admin) | the GUI has no money rules: `WalletService` refuses, the alert shows the custom exception's message |
| 2:45 | `DemoChecks` M12 (or the SQL script): crash mid-transfer | `setAutoCommit(false)` + `rollback()`: both balances unchanged (ACID) |
| 3:30 | Admin → Apply monthly interest → again | a `CallableStatement` runs the stored procedure; the second run is refused by `SIGNAL` |
| 4:00 | Rename `db.properties` → restart → same GUI on file storage | the DAO interface: the service doesn't know where data lives |
| 4:30 | Close the window → show the new backup and the log's last lines | lifecycle: `stop()` backs up and closes the log handlers |

**Rehearse it twice with a timer.** Before the real demo, reset the data (`sql/seed.sql`, or delete `data/wallet.dat`), so S001 / C001 have known balances and aren't locked.

## Part 5 — The report
Most of the text already exists; the report **selects and shapes** it. Suggested outline (adapt to your department's template):

| # | Section | Take it from |
|---|---|---|
| 1 | Title page, certificate, acknowledgement | your department's format |
| 2 | Abstract (150–200 words) | README §1–2, rewritten as one paragraph: what, for whom, which technologies, the result |
| 3 | Introduction, problem statement, objectives | README §1–3 |
| 4 | Technology stack | README §5 (the corrected one) |
| 5 | System architecture | README §6 diagram + one paragraph on layers and the DAO interface (D8) |
| 6 | Module description | one subsection per phase: model + exceptions + collections; files + serialization + logging; JDBC; JavaFX. Each with 1 screenshot or code excerpt and the slides it applies. |
| 7 | Database design | `sql/schema.sql` as a table (columns, keys, constraints), the stored procedure (D12, D15) |
| 8 | Key design decisions | 5–6 of D1–D19, one short paragraph each. Good picks: **D5** (transfer checks first), **D7** (PIN hash, locked ≠ frozen), **D8** (DAO), **D14** (SQL transfer, row locks), **D16** (GUI structure), **D18** (UI validates, service decides) |
| 9 | Testing | `DemoChecks` (what it checks per milestone) + the manual "Done when" tables (pick 10 representative rows) + E1–E8 as "experiments" |
| 10 | Results / screenshots | Part 1c |
| 11 | Challenges and bugs fixed | B1–B4, E4 (repeating ids), E7 (duplicate logs) |
| 12 | Syllabus mapping | README §8 table |
| 13 | Limitations and future work | collect the **Known limits** of D13–D19: the two in-memory copies (console + GUI), no admin password, work on the JavaFX thread, the PIN shown as plain text in `TextInputDialog`, the Amount column sorting as text, the business rule in two languages (interest) |
| 14 | Conclusion | 1 paragraph: what you learned |
| 15 | References | the 13 course decks, Java 21 / JavaFX 21 / MySQL docs |

Keep the code in the report to **short excerpts** (a method, not a class), each with a sentence on why it matters. The full code is in the repository.

## Part 6 — Viva and EST prep
- Answer the plan's **9 viva questions** (`PROJECT_PLAN.md` → *Viva questions to prepare*) in `docs/NOTES.md`, **in your own words**, each with a pointer to the code (`Account.java`, D-number).
- Go through **every "Be ready to answer" list** in `docs/tasks/M1…M17`. Mark each question ✅ (can answer without looking), 🟡 (need to look) or ❌. Revise the ❌ ones from the slides in `REFERENCES.md`.
- **Know your own code.** Parts of M15–M17 were written with help. For each class in `ui/fx`, be able to explain every line, why it's there, and what would break without it. Practise by explaining `TransferDialog.send()` and `AdminView.updateButtons()` out loud without looking.
- EST: run through all four **📝 EST prep** lists in `PROJECT_PLAN.md`, and try one mock paper from `Sample Papers` under exam timing.

## Rules
- ❌ No new features in M18. If you find a bug, fix it in its own commit and record it as B5, B6, … in `DESIGN.md`.
- ❌ Nothing secret in git: `db.properties`, real passwords, `data/`, `logs/`
- ✅ The README describes **what exists**, not what was planned
- ✅ Every claim in the report can be shown in the code or the running app

## ✅ Done when

| # | Check |
|---|---|
| 1 | Every row of the Part 1 table is fixed; README §9 has working commands; screenshots show in the README on GitHub |
| 2 | `PROJECT_PLAN.md`: every box ticked or struck through with a reason; the demo script rewritten |
| 3 | All 10 fresh-clone checks pass |
| 4 | The demo runs in under 5 minutes, twice, from freshly reset data |
| 5 | The report is complete with screenshots, and every section is in your own words |
| 6 | The 9 viva questions are answered in `NOTES.md`; no ❌ left on the M1–M17 lists |
| 7 | Final tag: `git tag -a v1.0 -m "PayVault 1.0: UCS553 submission"` → `git push --tags` |

## 🎤 Be ready to answer (the "big picture" viva)
1. Walk through what happens, layer by layer, when a user clicks **Send** in the transfer window: UI → service → model → DAO → database, and back.
2. Which design decision would you change if you started again, and why?
3. Where is the same rule checked in more than one place (UI hint, service, SQL constraint)? Why is that acceptable?
4. What would break if the console and the GUI ran at the same time on MySQL? On the file?
5. How did you test PayVault without JUnit? What would you unit-test first if you added JUnit?
6. Which part was hardest, and what bug taught you the most?

## Suggested commits
1. `Update README to match the finished project` (+ screenshots)
2. `Tick off the project plan and rewrite the demo script`
3. `Clean up unused code and imports` (only if Part 3 found any)
4. `Add viva answers to NOTES.md`

Then tag `v1.0` and say **"review M18"** for a last look at everything.

## Stuck?
For the README and the report, start from the Part 1 table and the Part 5 outline. For any concept, use `REFERENCES.md` → the slides. Then ask for **"M18 hint 1"**.
