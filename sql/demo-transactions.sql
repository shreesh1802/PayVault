-- ============================================================================
-- PayVault: transaction and locking demo for MySQL Workbench (M12)
-- ----------------------------------------------------------------------------
-- Uses payvault_test, NOT your real payvault data.
-- Run DemoChecks first (it rebuilds payvault_test), then follow the steps.
-- Run ONE statement at a time: put the cursor in it and press Ctrl+Enter.
-- ============================================================================

USE payvault_test;

-- Look at the balances (run again after each part)
SELECT account_no, balance FROM accounts ORDER BY account_no;


-- ============================================================================
-- PART 1: rollback (atomicity), in ONE query tab
-- ============================================================================

START TRANSACTION;                                                          -- like setAutoCommit(false)

UPDATE accounts SET balance = balance - 500 WHERE account_no = 'S001';      -- the debit

SELECT account_no, balance FROM accounts ORDER BY account_no;               -- this tab already sees S001 - 500

ROLLBACK;                                                                   -- the "crash": undo everything

SELECT account_no, balance FROM accounts ORDER BY account_no;               -- S001 is back to its old balance


-- ============================================================================
-- PART 2: row locks (isolation), with TWO SEPARATE CONNECTIONS
--   Tab A = this file. Tab B = the connection opened A SECOND TIME from the home screen
--   (a new query tab inside the same connection shares the same session, so it would NOT wait).
-- ============================================================================

-- Tab A, step 1: start a transaction and LOCK S001 (exactly what JdbcTransferDAO does)
START TRANSACTION;
SELECT account_no, balance FROM accounts WHERE account_no = 'S001' FOR UPDATE;

-- Tab B, step 2: paste and run this in the OTHER connection. It WAITS (the spinner keeps going),
-- because tab A holds the lock on S001:
--     UPDATE payvault_test.accounts SET balance = balance + 1 WHERE account_no = 'S001';

-- Tab A, step 3: change the balance, then COMMIT: tab B finishes at that moment
UPDATE accounts SET balance = balance - 100 WHERE account_no = 'S001';
COMMIT;

-- Both changes are there: -100 from tab A, then +1 from tab B (nothing was lost)
SELECT account_no, balance FROM accounts ORDER BY account_no;

-- If tab B ever reports "Lock wait timeout exceeded", tab A held the lock for more than
-- 50 seconds. Just run its UPDATE again.
