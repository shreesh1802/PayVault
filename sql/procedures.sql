-- PayVault stored procedures (MySQL 8.4)
-- Run as root in Workbench AFTER schema.sql:  File -> Open SQL Script -> this file -> Execute.
-- DELIMITER changes the statement end to $$, because the procedure body itself contains ';'.

USE payvault;

DELIMITER $$

DROP PROCEDURE IF EXISTS apply_monthly_interest $$

CREATE PROCEDURE apply_monthly_interest(IN annual_rate DECIMAL(6,4), OUT credited INT)
BEGIN
    -- If anything below fails, undo it all and pass the error on to the caller (Java)
    DECLARE EXIT HANDLER FOR SQLEXCEPTION
BEGIN
ROLLBACK;
RESIGNAL;
END;

    -- Interest may be applied only once per calendar month
    IF EXISTS (SELECT 1 FROM transactions
               WHERE type = 'INTEREST' AND created_at >= DATE_FORMAT(CURRENT_DATE, '%Y-%m-01')) THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Interest has already been applied this month';
END IF;

START TRANSACTION;

-- 1. one INTEREST row per eligible Savings account (interest > 0, not frozen)
INSERT INTO transactions (account_no, type, amount, note)
SELECT account_no, 'INTEREST', ROUND(balance * annual_rate / 12, 2), 'Monthly interest'
FROM accounts
WHERE account_type = 'SAVINGS' AND frozen = FALSE AND ROUND(balance * annual_rate / 12, 2) > 0;

SET credited = ROW_COUNT();             -- how many rows the INSERT just added

    -- 2. add the same amount to the same accounts
UPDATE accounts
SET balance = balance + ROUND(balance * annual_rate / 12, 2)
WHERE account_type = 'SAVINGS' AND frozen = FALSE AND ROUND(balance * annual_rate / 12, 2) > 0;

COMMIT;
END $$

DELIMITER ;