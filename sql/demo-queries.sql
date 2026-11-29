-- ============================================================================
-- PayVault: demo queries for MySQL Workbench
-- ----------------------------------------------------------------------------
-- How to use:
--   File -> Open SQL Script... -> this file.
--   Put the cursor in ONE query and press Ctrl+Enter to run just that query
--   (Ctrl+Shift+Enter runs the whole file).
--   Result grids don't refresh by themselves: re-run the query after using the app.
--
-- Make sure the app says "Storage: MySQL (...payvault)" when it starts,
-- and look at the `payvault` database, NOT `payvault_test` (DemoChecks wipes that one).
-- ============================================================================

USE payvault;


-- ----------------------------------------------------------------------------
-- 1. Every account (new registrations appear here as soon as they're created)
-- ----------------------------------------------------------------------------
SELECT account_no, holder_name, account_type, balance, frozen, locked, failed_pin_attempts
FROM accounts
ORDER BY account_no;


-- ----------------------------------------------------------------------------
-- 2. Every account with its number of transactions and its last activity
--    (LEFT JOIN keeps accounts with no transactions, e.g. opened with 0.00)
-- ----------------------------------------------------------------------------
SELECT a.account_no, a.holder_name, a.balance,
       COUNT(t.id)       AS transactions,
       MAX(t.created_at) AS last_activity
FROM accounts a
LEFT JOIN transactions t ON t.account_no = a.account_no
GROUP BY a.account_no, a.holder_name, a.balance
ORDER BY a.account_no;


-- ----------------------------------------------------------------------------
-- 3. One account's history (change 'S001' to the account you want)
-- ----------------------------------------------------------------------------
SELECT id, type, amount, counterparty, note, created_at
FROM transactions
WHERE account_no = 'S001'
ORDER BY id;


-- ----------------------------------------------------------------------------
-- 4. The latest 10 transactions across all accounts
--    (a transfer shows as two rows: TRANSFER_OUT and TRANSFER_IN)
-- ----------------------------------------------------------------------------
SELECT id, account_no, type, amount, counterparty, note, created_at
FROM transactions
ORDER BY id DESC
LIMIT 10;


-- ----------------------------------------------------------------------------
-- 5. Total money in the bank, per account type
-- ----------------------------------------------------------------------------
SELECT account_type, COUNT(*) AS accounts, SUM(balance) AS total_balance
FROM accounts
GROUP BY account_type;


-- ----------------------------------------------------------------------------
-- 6. Security view: accounts that are frozen, locked, or have wrong PIN attempts
-- ----------------------------------------------------------------------------
SELECT account_no, holder_name, frozen, locked, failed_pin_attempts
FROM accounts
WHERE frozen = TRUE OR locked = TRUE OR failed_pin_attempts > 0;


-- ----------------------------------------------------------------------------
-- 7. The PIN is never stored: only its SHA-256 hash (64 hex characters, D7)
-- ----------------------------------------------------------------------------
SELECT account_no, pin_hash, LENGTH(pin_hash) AS hash_length
FROM accounts;


-- ============================================================================
-- 8. "The database protects itself" (D12): each of these is REJECTED.
--    Run them one at a time with Ctrl+Enter and read the Output panel.
--    Nothing is changed, because every statement fails.
-- ============================================================================

-- 8a. A Savings balance below zero  ->  Error 3819: Check constraint 'chk_balance' is violated
UPDATE accounts SET balance = -100 WHERE account_no = 'S001';

-- 8b. A negative transaction amount  ->  Error 3819: Check constraint 'chk_tx_amount' is violated
INSERT INTO transactions (account_no, type, amount) VALUES ('S001', 'DEPOSIT', -5.00);

-- 8c. A transaction for an account that doesn't exist  ->  Error 1452: a foreign key constraint fails
INSERT INTO transactions (account_no, type, amount) VALUES ('X999', 'DEPOSIT', 10.00);

-- 8d. A second account with an existing number  ->  Error 1062: Duplicate entry 'S001' for key 'accounts.PRIMARY'
INSERT INTO accounts (account_no, holder_name, account_type, balance, pin_hash)
VALUES ('S001', 'Copy', 'SAVINGS', 1.00, 'x');


-- ============================================================================
-- 9. Least privilege (D12): ONLY in a connection logged in as the `payvault` user.
--    !!! Never run this as root: root WOULD drop the table. !!!
--    As `payvault` it fails with: DROP command denied to user 'payvault'@'localhost'
-- ============================================================================
-- DROP TABLE accounts;
