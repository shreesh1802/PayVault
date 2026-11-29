package com.payvault.dao;

import com.payvault.exception.DataAccessException;
import com.payvault.model.Account;
import com.payvault.model.AccountData;
import com.payvault.model.CurrentAccount;
import com.payvault.model.SavingsAccount;
import com.payvault.model.Transaction;
import com.payvault.model.TransactionType;
import com.payvault.util.DBConnection;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;

public class JdbcAccountDAO implements AccountDAO
{
    private static final Logger LOG = Logger.getLogger(JdbcAccountDAO.class.getName());

    private static final String SELECT_ACCOUNTS =
            "SELECT account_no, holder_name, account_type, balance, pin_hash, frozen, locked, failed_pin_attempts "
                    + "FROM accounts ORDER BY account_no";
    private static final String SELECT_TRANSACTIONS =
            "SELECT id, account_no, type, amount, counterparty, note, created_at FROM transactions ORDER BY id";
    private static final String UPDATE_ACCOUNT =
            "UPDATE accounts SET holder_name = ?, balance = ?, pin_hash = ?, frozen = ?, locked = ?, failed_pin_attempts = ? "
                    + "WHERE account_no = ?";
    private static final String INSERT_ACCOUNT =
            "INSERT INTO accounts (account_no, holder_name, account_type, balance, pin_hash, frozen, locked, failed_pin_attempts) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)";
    private static final String INSERT_TRANSACTION =
            "INSERT INTO transactions (id, account_no, type, amount, counterparty, note, created_at) VALUES (?, ?, ?, ?, ?, ?, ?)";
    private static final String DELETE_ACCOUNT = "DELETE FROM accounts WHERE account_no = ?";

    private final ConnectionFactory connections;

    public JdbcAccountDAO()
    {
        this(DBConnection::getConnection);                  // the real database from db.properties
    }

    public JdbcAccountDAO(ConnectionFactory connections)
    {
        this.connections = connections;
    }

    // ---------- load ----------

    @Override
    public List<Account> loadAll()
    {
        try (Connection con = connections.open())
        {
            Map<String, List<Transaction>> histories = loadHistories(con);
            List<Account> accounts = new ArrayList<>();
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(SELECT_ACCOUNTS))
            {
                while (rs.next())
                {
                    accounts.add(toAccount(rs, histories));
                }
            }
            LOG.fine("Loaded " + accounts.size() + " account(s) from the database");
            return accounts;
        }
        catch (SQLException e)
        {
            LOG.log(Level.SEVERE, "Could not load accounts from the database", e);
            throw new DataAccessException("Could not load accounts from the database", e);
        }
    }

    private Map<String, List<Transaction>> loadHistories(Connection con) throws SQLException
    {
        Map<String, List<Transaction>> histories = new HashMap<>();
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(SELECT_TRANSACTIONS))
        {
            while (rs.next())
            {
                Transaction t = Transaction.restore(
                        rs.getLong("id"),
                        TransactionType.valueOf(rs.getString("type")),
                        rs.getBigDecimal("amount"),
                        rs.getString("counterparty"),
                        rs.getString("note"),
                        rs.getObject("created_at", LocalDateTime.class));
                histories.computeIfAbsent(rs.getString("account_no"), k -> new ArrayList<>()).add(t);
            }
        }
        return histories;
    }

    private Account toAccount(ResultSet rs, Map<String, List<Transaction>> histories) throws SQLException
    {
        String accountNo = rs.getString("account_no");
        AccountData data = new AccountData(
                accountNo,
                rs.getString("holder_name"),
                rs.getBigDecimal("balance"),
                rs.getString("pin_hash"),
                rs.getBoolean("frozen"),
                rs.getBoolean("locked"),
                rs.getInt("failed_pin_attempts"),
                histories.getOrDefault(accountNo, new ArrayList<>()));

        String type = rs.getString("account_type");
        if (type.equals("SAVINGS"))
        {
            return new SavingsAccount(data);
        }
        if (type.equals("CURRENT"))
        {
            return new CurrentAccount(data);
        }
        throw new SQLException("Unknown account_type '" + type + "' for " + accountNo);
    }

    // ---------- save ----------

    @Override
    public void saveAll(Collection<Account> accounts)
    {
        try (Connection con = connections.open())
        {
            con.setAutoCommit(false);                       // everything below succeeds together, or not at all
            try
            {
                long highestSavedId = highestSavedTransactionId(con);
                Set<String> keep = new HashSet<>();
                for (Account account : accounts)
                {
                    upsertAccount(con, account);
                    insertNewTransactions(con, account, highestSavedId);
                    keep.add(account.getAccountNo());
                }
                deleteMissingAccounts(con, keep);
                con.commit();
                LOG.fine("Saved " + accounts.size() + " account(s) to the database");
            }
            catch (SQLException | RuntimeException e)
            {
                con.rollback();                             // undo every change made in this save
                throw e;
            }
        }
        catch (SQLException e)
        {
            LOG.log(Level.SEVERE, "Could not save accounts to the database", e);
            throw new DataAccessException("Could not save accounts to the database", e);
        }
    }

    private long highestSavedTransactionId(Connection con) throws SQLException
    {
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(id), 0) FROM transactions"))
        {
            rs.next();
            return rs.getLong(1);
        }
    }

    private void upsertAccount(Connection con, Account a) throws SQLException
    {
        try (PreparedStatement update = con.prepareStatement(UPDATE_ACCOUNT))
        {
            update.setString(1, a.getHolderName());
            update.setBigDecimal(2, a.getBalance());
            update.setString(3, a.getPinHash());
            update.setBoolean(4, a.isFrozen());
            update.setBoolean(5, a.isLocked());
            update.setInt(6, a.getFailedPinAttempts());
            update.setString(7, a.getAccountNo());
            if (update.executeUpdate() > 0)
            {
                return;                                     // the row existed and is now up to date
            }
        }
        try (PreparedStatement insert = con.prepareStatement(INSERT_ACCOUNT))   // 0 rows updated: a new account
        {
            insert.setString(1, a.getAccountNo());
            insert.setString(2, a.getHolderName());
            insert.setString(3, a instanceof SavingsAccount ? "SAVINGS" : "CURRENT");
            insert.setBigDecimal(4, a.getBalance());
            insert.setString(5, a.getPinHash());
            insert.setBoolean(6, a.isFrozen());
            insert.setBoolean(7, a.isLocked());
            insert.setInt(8, a.getFailedPinAttempts());
            insert.executeUpdate();
        }
    }

    private void insertNewTransactions(Connection con, Account a, long highestSavedId) throws SQLException
    {
        try (PreparedStatement insert = con.prepareStatement(INSERT_TRANSACTION))
        {
            for (Transaction t : a.getHistory())
            {
                if (t.getId() > highestSavedId)             // only the ones the database doesn't have yet
                {
                    insert.setLong(1, t.getId());
                    insert.setString(2, a.getAccountNo());
                    insert.setString(3, t.getType().name());
                    insert.setBigDecimal(4, t.getAmount());
                    insert.setString(5, t.getCounterparty());
                    insert.setString(6, t.getNote());
                    insert.setObject(7, t.getTimeStamp());
                    insert.addBatch();
                }
            }
            insert.executeBatch();                          // send them all in one go
        }
    }

    private void deleteMissingAccounts(Connection con, Set<String> keep) throws SQLException
    {
        List<String> missing = new ArrayList<>();
        try (Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT account_no FROM accounts"))
        {
            while (rs.next())
            {
                if (!keep.contains(rs.getString(1)))
                {
                    missing.add(rs.getString(1));
                }
            }
        }
        try (PreparedStatement delete = con.prepareStatement(DELETE_ACCOUNT))
        {
            for (String accountNo : missing)
            {
                delete.setString(1, accountNo);
                delete.executeUpdate();
            }
        }
    }
}
