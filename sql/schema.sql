-- PayVault database schema (MySQL 8.4)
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