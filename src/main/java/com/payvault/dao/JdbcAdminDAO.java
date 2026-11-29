package com.payvault.dao;

import com.payvault.exception.DataAccessException;
import com.payvault.exception.WalletException;
import com.payvault.util.DBConnection;

import java.math.BigDecimal;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

public class JdbcAdminDAO
{
    private static final Logger LOG = Logger.getLogger(JdbcAdminDAO.class.getName());

    private static final String CALL_INTEREST = "{call apply_monthly_interest(?, ?)}";
    private static final String ALL_TRANSACTIONS =
            "SELECT id, account_no, type, amount, created_at FROM transactions ORDER BY id";

    private final ConnectionFactory connections;

    public JdbcAdminDAO()
    {
        this(DBConnection::getConnection);
    }

    public JdbcAdminDAO(ConnectionFactory connections)
    {
        this.connections = connections;
    }

    // ---------- CallableStatement: the stored procedure ----------

    public int applyMonthlyInterest(BigDecimal annualRate) throws WalletException
    {
        try (Connection con = connections.open();
             CallableStatement call = con.prepareCall(CALL_INTEREST))
        {
            call.setBigDecimal(1, annualRate);                  // IN parameter
            call.registerOutParameter(2, Types.INTEGER);        // OUT parameter: must be registered before execute
            call.execute();
            int credited = call.getInt(2);                      // read the OUT value after execute
            LOG.info("Monthly interest at " + annualRate + " credited to " + credited + " account(s)");
            return credited;
        }
        catch (SQLException e)
        {
            if ("45000".equals(e.getSQLState()))                // raised by SIGNAL in the procedure
            {
                LOG.warning("Monthly interest refused: " + e.getMessage());
                throw new WalletException(e.getMessage(), e);   // a business rule, so a checked WalletException
            }
            throw new DataAccessException("Could not apply monthly interest", e);
        }
    }

    // ---------- scrollable ResultSet: a report ----------

    public List<String> transactionReport(int n)
    {
        List<String> lines = new ArrayList<>();
        try (Connection con = connections.open();
             Statement st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
             ResultSet rs = st.executeQuery(ALL_TRANSACTIONS))
        {
            int total = rs.last() ? rs.getRow() : 0;            // jump to the last row: its number = the row count
            lines.add("Total transactions: " + total);
            if (total == 0)
            {
                return lines;
            }

            lines.add("First " + Math.min(n, total) + ":");
            rs.beforeFirst();                                   // back before row 1
            while (rs.next() && rs.getRow() <= n)
            {
                lines.add("  " + describe(rs));
            }

            lines.add("Last " + Math.min(n, total) + " (newest first):");
            rs.afterLast();                                     // past the last row...
            while (rs.previous() && rs.getRow() > total - n)    // ...then walk backwards
            {
                lines.add("  " + describe(rs));
            }
        }
        catch (SQLException e)
        {
            throw new DataAccessException("Could not build the transaction report", e);
        }
        return lines;
    }

    private static String describe(ResultSet rs) throws SQLException
    {
        return "row " + rs.getRow() + ": #" + rs.getLong("id") + " " + rs.getString("account_no") + " "
                + rs.getString("type") + " " + rs.getBigDecimal("amount");
    }
}