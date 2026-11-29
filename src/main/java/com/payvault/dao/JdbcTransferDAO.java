package com.payvault.dao;

import com.payvault.exception.AccountFrozenException;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.DailyLimitExceededException;
import com.payvault.exception.DataAccessException;
import com.payvault.exception.InsufficientBalanceException;
import com.payvault.exception.InvalidTransferException;
import com.payvault.exception.WalletException;
import com.payvault.model.Account;
import com.payvault.util.DBConnection;
import com.payvault.util.Validator;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.logging.Logger;

public class JdbcTransferDAO
{
    private static final Logger LOG = Logger.getLogger(JdbcTransferDAO.class.getName());

    private static final String LOCK_ACCOUNTS =
            "SELECT account_no, holder_name, account_type, balance, pin_hash, frozen, locked, failed_pin_attempts "
                    + "FROM accounts WHERE account_no IN (?, ?) ORDER BY account_no FOR UPDATE";
    private static final String SENT_TODAY =
            "SELECT COALESCE(SUM(amount), 0) FROM transactions "
                    + "WHERE account_no = ? AND type = 'TRANSFER_OUT' AND created_at >= CURRENT_DATE";
    private static final String CHANGE_BALANCE =
            "UPDATE accounts SET balance = balance + ? WHERE account_no = ?";
    private static final String INSERT_TRANSACTION =
            "INSERT INTO transactions (account_no, type, amount, counterparty) VALUES (?, ?, ?, ?)";
    private static final String READ_BALANCE =
            "SELECT balance FROM accounts WHERE account_no = ?";
    private static final String SET_BALANCE =
            "UPDATE accounts SET balance = ? WHERE account_no = ?";

    private final ConnectionFactory connections;
    private boolean failMidTransfer = false;              // demo switch: crash between debit and credit

    public JdbcTransferDAO()
    {
        this(DBConnection::getConnection);
    }

    public JdbcTransferDAO(ConnectionFactory connections)
    {
        this.connections = connections;
    }

    public void setFailMidTransfer(boolean failMidTransfer)
    {
        this.failMidTransfer = failMidTransfer;
    }

    // ---------- the safe transfer: one transaction, rows locked ----------

    public void transfer(String fromNo, String toNo, BigDecimal amount) throws WalletException
    {
        amount = Validator.validateAmount(amount);
        if (fromNo.equals(toNo))
        {
            throw new InvalidTransferException("Cannot transfer to the same account: " + fromNo);
        }

        try (Connection con = connections.open())
        {
            con.setAutoCommit(false);                       // start a transaction
            try
            {
                Map<String, Account> locked = lockAccounts(con, fromNo, toNo);
                Account from = locked.get(fromNo);
                Account to = locked.get(toNo);
                if (from == null)
                {
                    throw new AccountNotFoundException(fromNo);
                }
                if (to == null)
                {
                    throw new AccountNotFoundException(toNo);
                }
                if (from.isFrozen())
                {
                    throw new AccountFrozenException(fromNo);
                }
                if (to.isFrozen())
                {
                    throw new AccountFrozenException(toNo);
                }
                BigDecimal sentToday = sentToday(con, fromNo);
                if (sentToday.add(amount).compareTo(Account.DAILY_TRANSFER_LIMIT) > 0)
                {
                    throw new DailyLimitExceededException("Daily transfer limit ₹" + Account.DAILY_TRANSFER_LIMIT
                            + " exceeded for " + fromNo + ": already sent ₹" + sentToday + " today, tried ₹" + amount);
                }
                BigDecimal available = from.withdrawableAmount();   // the model's own rule (Savings / Current)
                if (amount.compareTo(available) > 0)
                {
                    throw new InsufficientBalanceException(fromNo, amount.subtract(available));
                }

                changeBalance(con, fromNo, amount.negate());        // 1. debit
                if (failMidTransfer)
                {
                    throw new IllegalStateException("Simulated crash after the debit of " + fromNo);
                }
                changeBalance(con, toNo, amount);                   // 2. credit
                insertTransaction(con, fromNo, "TRANSFER_OUT", amount, toNo);
                insertTransaction(con, toNo, "TRANSFER_IN", amount, fromNo);

                con.commit();                                       // 3. make all four changes permanent together
                LOG.info("Transfer " + amount + " from " + fromNo + " to " + toNo + " (database transaction)");
            }
            catch (WalletException | SQLException | RuntimeException e)
            {
                con.rollback();                                     // undo the debit (and anything else) as if nothing happened
                throw e;
            }
        }
        catch (SQLException e)
        {
            throw new DataAccessException("Transfer " + fromNo + " -> " + toNo + " failed in the database", e);
        }
    }

    private Map<String, Account> lockAccounts(Connection con, String a, String b) throws SQLException
    {
        Map<String, Account> found = new HashMap<>();
        try (PreparedStatement ps = con.prepareStatement(LOCK_ACCOUNTS))
        {
            ps.setString(1, a);
            ps.setString(2, b);
            try (ResultSet rs = ps.executeQuery())
            {
                while (rs.next())
                {
                    found.put(rs.getString("account_no"), JdbcAccountDAO.toAccount(rs, new ArrayList<>()));
                }
            }
        }
        return found;
    }

    private BigDecimal sentToday(Connection con, String accountNo) throws SQLException
    {
        try (PreparedStatement ps = con.prepareStatement(SENT_TODAY))
        {
            ps.setString(1, accountNo);
            try (ResultSet rs = ps.executeQuery())
            {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    private void changeBalance(Connection con, String accountNo, BigDecimal delta) throws SQLException
    {
        try (PreparedStatement ps = con.prepareStatement(CHANGE_BALANCE))
        {
            ps.setBigDecimal(1, delta);
            ps.setString(2, accountNo);
            ps.executeUpdate();
        }
    }

    private void insertTransaction(Connection con, String accountNo, String type, BigDecimal amount, String counterparty)
            throws SQLException
    {
        try (PreparedStatement ps = con.prepareStatement(INSERT_TRANSACTION))
        {
            ps.setString(1, accountNo);
            ps.setString(2, type);
            ps.setBigDecimal(3, amount);
            ps.setString(4, counterparty);
            ps.executeUpdate();
        }
    }

    // ---------- the UNSAFE transfer, for the race-condition demo only ----------

    public void unsafeTransfer(String fromNo, String toNo, BigDecimal amount)
    {
        try (Connection con = connections.open())           // auto-commit ON, no locks
        {
            BigDecimal fromBalance = readBalance(con, fromNo);  // 1. read
            BigDecimal toBalance = readBalance(con, toNo);
            setBalance(con, fromNo, fromBalance.subtract(amount));   // 2. write the value computed in Java
            setBalance(con, toNo, toBalance.add(amount));
        }
        catch (SQLException e)
        {
            throw new DataAccessException("Unsafe transfer failed", e);
        }
    }

    private BigDecimal readBalance(Connection con, String accountNo) throws SQLException
    {
        try (PreparedStatement ps = con.prepareStatement(READ_BALANCE))
        {
            ps.setString(1, accountNo);
            try (ResultSet rs = ps.executeQuery())
            {
                rs.next();
                return rs.getBigDecimal(1);
            }
        }
    }

    private void setBalance(Connection con, String accountNo, BigDecimal balance) throws SQLException
    {
        try (PreparedStatement ps = con.prepareStatement(SET_BALANCE))
        {
            ps.setBigDecimal(1, balance);
            ps.setString(2, accountNo);
            ps.executeUpdate();
        }
    }
}