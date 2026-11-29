package com.payvault;

import com.payvault.exception.AccountFrozenException;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.DailyLimitExceededException;
import com.payvault.exception.InsufficientBalanceException;
import com.payvault.exception.InvalidAmountException;
import com.payvault.exception.InvalidTransferException;
import com.payvault.exception.WalletException;
import com.payvault.model.Account;
import com.payvault.model.CurrentAccount;
import com.payvault.model.SavingsAccount;
import com.payvault.model.Transaction;
import com.payvault.model.TransactionType;
import com.payvault.service.StatementService;
import com.payvault.service.WalletService;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.ConcurrentModificationException;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.service.AuthService;
import com.payvault.util.LogConfig;
import com.payvault.util.PinHasher;

import com.payvault.dao.FileAccountDAO;
import com.payvault.exception.DataAccessException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.FileInputStream;
import java.io.FileOutputStream;

import java.io.File;
import java.io.FileNotFoundException;
import java.util.logging.Level;

import com.payvault.service.BackupService;
import com.payvault.service.ImportResult;
import com.payvault.service.ImportService;

import com.payvault.util.DBConnection;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import com.payvault.dao.JdbcAccountDAO;

import com.payvault.dao.JdbcTransferDAO;

import com.payvault.dao.JdbcAdminDAO;
import com.payvault.model.InterestBearing;
import java.util.regex.Pattern;


public class DemoChecks
{
    public static void main(String[] args) throws WalletException, IOException
    {
        LogConfig.setup(Path.of("target", "logs"), Level.INFO);
        runM5Checks();
        System.out.println();
        runM6Checks();
        System.out.println();
        runM7Checks();
        System.out.println();
        runM8Checks();
        System.out.println();
        runM9Checks();
        System.out.println();
        runM10Checks();
        System.out.println();
        runM11Checks();
        System.out.println();
        runM12Checks();
        System.out.println();
        runM13Checks();
    }

    private static void runM2Checks() throws WalletException
    {
        WalletService service = new WalletService();
        service.addAccount(new SavingsAccount("S001", "Aman", new BigDecimal("5000")));
        service.addAccount(new CurrentAccount("C001", "Ritesh", new BigDecimal("2000")));

        System.out.println("=== M2: Exceptions & WalletService ===");

        try
        {
            service.deposit("S001", new BigDecimal("0"), null);
            System.out.println("1. ERROR: deposit of 0 was accepted");
        }
        catch (InvalidAmountException e)
        {
            System.out.println("1. Deposit 0: " + e.getMessage());
        }

        try
        {
            service.deposit("S001", new BigDecimal("-500"), null);
            System.out.println("2. ERROR: deposit of -500 was accepted");
        }
        catch (InvalidAmountException e)
        {
            System.out.println("2. Deposit -500: " + e.getMessage());
        }


        try
        {
            service.deposit("S001", new BigDecimal("10.555"), null);
            System.out.println("3. ERROR: deposit of 10.555 was accepted");
        }
        catch (InvalidAmountException e)
        {
            System.out.println("3. Deposit 10.555: " + e.getMessage());
        }


        service.deposit("S001", new BigDecimal("10.500"), "small deposit");
        System.out.println("4. Deposit 10.500 accepted | S001 balance: " + service.findAccount("S001").getBalance());


        try
        {
            service.withdraw("S001", new BigDecimal("4500"));
            System.out.println("5. ERROR: withdrawal of 4500 was allowed");
        }
        catch (InsufficientBalanceException e)
        {
            System.out.println("5. " + e.getMessage() + " | shortfall: " + e.getShortfall());
        }


        try
        {
            service.withdraw("C001", new BigDecimal("7000.01"));
            System.out.println("6. ERROR: withdrawal of 7000.01 was allowed");
        }
        catch (InsufficientBalanceException e)
        {
            System.out.println("6. " + e.getMessage() + " | shortfall: " + e.getShortfall());
        }

        service.withdraw("C001", new BigDecimal("7000"));
        System.out.println("7. Withdraw 7000 allowed | C001 balance: " + service.findAccount("C001").getBalance());

        try
        {
            service.deposit("X999", new BigDecimal("100"), null);
            System.out.println("8. ERROR: deposit into X999 succeeded");
        }
        catch (AccountNotFoundException | AccountFrozenException e)
        {
            System.out.println("8. " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }

        service.freeze("S001");
        try
        {
            service.deposit("S001", new BigDecimal("100"), null);
            System.out.println("9. ERROR: deposit into a frozen account succeeded");
        }
        catch (AccountNotFoundException | AccountFrozenException e)
        {
            System.out.println("9. " + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + " | balance still: " + service.findAccount("S001").getBalance());
        }


        service.unfreeze("S001");
        service.deposit("S001", new BigDecimal("100"), "after unfreeze");
        System.out.println("10. Unfrozen, deposited 100 | S001 balance: " + service.findAccount("S001").getBalance());


        System.out.println("12. S001 history (" + service.findAccount("S001").getHistory().size() + " entries):");
        for (Transaction t : service.findAccount("S001").getHistory())
        {
            System.out.println("      " + t);
        }


        try
        {
            service.withdraw("C001", new BigDecimal("1"));
            System.out.println("13. Withdraw 1 from C001 succeeded");
        }
        catch (InsufficientBalanceException e)
        {
            System.out.println("13. Withdraw 1 from C001 failed: " + e.getMessage());
        }
        finally
        {
            System.out.println("13. (finally) C001 balance: " + service.findAccount("C001").getBalance());
        }

        // 14. Compile-time check: remove "throws WalletException" from main, then uncomment
        //     the line below. javac says: "unreported exception ... must be caught or declared
        //     to be thrown". Put both back afterwards.
        // service.withdraw("S001", new BigDecimal("1"));
    }

    // ==================== M3: transfers & the daily limit ====================
    private static void runM3Checks() throws WalletException
    {
        WalletService service = new WalletService();
        service.addAccount(new SavingsAccount("S001", "Aman", new BigDecimal("60000")));
        service.addAccount(new CurrentAccount("C001", "Ritesh", new BigDecimal("2000")));
        service.addAccount(new SavingsAccount("S002", "Priya", new BigDecimal("5000")));

        Account s001 = service.findAccount("S001");
        Account c001 = service.findAccount("C001");
        Account s002 = service.findAccount("S002");
        BigDecimal totalBefore = s001.getBalance().add(c001.getBalance()).add(s002.getBalance());

        System.out.println("=== M3: Transfers & the daily limit ===");

        // 1. A normal transfer
        service.transfer("S001", "C001", new BigDecimal("10000"));
        System.out.println("1. Transfer 10000 S001 -> C001 | S001: " + s001.getBalance()
                + " | C001: " + c001.getBalance() + " | S001 sent today: " + s001.getTransferredToday());

        // 2. Invalid amount
        try
        {
            service.transfer("S001", "C001", new BigDecimal("-5"));
            System.out.println("2. ERROR: transfer of -5 succeeded");
        }
        catch (InvalidAmountException e)
        {
            System.out.println("2. Transfer -5: " + e.getMessage());
        }

        // 3. Unknown destination
        try
        {
            service.transfer("S001", "X999", new BigDecimal("100"));
            System.out.println("3. ERROR: transfer to X999 succeeded");
        }
        catch (AccountNotFoundException e)
        {
            System.out.println("3. " + e.getMessage() + " | S001 still: " + s001.getBalance());
        }

        // 4. Same account
        try
        {
            service.transfer("S001", "S001", new BigDecimal("100"));
            System.out.println("4. ERROR: transfer to the same account succeeded");
        }
        catch (InvalidTransferException e)
        {
            System.out.println("4. " + e.getMessage());
        }

        // 5. Frozen destination: no money may be lost
        service.freeze("S002");
        try
        {
            service.transfer("S001", "S002", new BigDecimal("100"));
            System.out.println("5. ERROR: transfer into a frozen account succeeded");
        }
        catch (AccountFrozenException e)
        {
            System.out.println("5. " + e.getMessage() + " | S001 still: " + s001.getBalance() + " (no money lost)");
        }
        finally
        {
            service.unfreeze("S002");
        }

        // 6. Over the daily limit by 0.01
        try
        {
            service.transfer("S001", "C001", new BigDecimal("40000.01"));
            System.out.println("6. ERROR: transfer over the daily limit succeeded");
        }
        catch (DailyLimitExceededException e)
        {
            System.out.println("6. " + e.getMessage());
        }

        // 7. Exactly at the limit: allowed
        service.transfer("S001", "C001", new BigDecimal("40000"));
        System.out.println("7. Transfer 40000 S001 -> C001 | S001: " + s001.getBalance()
                + " | C001: " + c001.getBalance() + " | S001 sent today: " + s001.getTransferredToday());

        // 8. Limit reached, even though there is money left
        try
        {
            service.transfer("S001", "C001", new BigDecimal("1"));
            System.out.println("8. ERROR: transfer after reaching the limit succeeded");
        }
        catch (DailyLimitExceededException e)
        {
            System.out.println("8. " + e.getMessage() + " | S001 withdrawable: " + s001.withdrawableAmount());
        }

        // 9. Not enough funds
        try
        {
            service.transfer("S002", "C001", new BigDecimal("4000.01"));
            System.out.println("9. ERROR: transfer without enough funds succeeded");
        }
        catch (InsufficientBalanceException e)
        {
            System.out.println("9. " + e.getMessage() + " | shortfall: " + e.getShortfall());
        }

        // 10. Exactly the withdrawable amount: allowed
        service.transfer("S002", "C001", new BigDecimal("4000"));
        System.out.println("10. Transfer 4000 S002 -> C001 | S002: " + s002.getBalance() + " | C001: " + c001.getBalance());

        // 11. Money is conserved
        BigDecimal totalAfter = s001.getBalance().add(c001.getBalance()).add(s002.getBalance());
        System.out.println("11. Total before: " + totalBefore + " | total after: " + totalAfter
                + " | conserved: " + (totalBefore.compareTo(totalAfter) == 0));

        // 12. Histories: only successful transfers were recorded
        System.out.println("12. Histories:");
        for (Account acc : new Account[] { s001, c001, s002 })
        {
            System.out.println("    " + acc.getAccountNo() + " (" + acc.getHistory().size() + " entries)");
            for (Transaction t : acc.getHistory())
            {
                System.out.println("      " + t);
            }
        }

        // 13. Withdrawals and incoming transfers don't count towards the limit
        service.withdraw("C001", new BigDecimal("100"));
        System.out.println("13. C001 withdrew 100 | C001 sent today: " + c001.getTransferredToday());

        // 14. Opening balances are validated
        try
        {
            new SavingsAccount("S003", "X", new BigDecimal("100.555"));
            System.out.println("14. ERROR: opening balance 100.555 accepted");
        }
        catch (InvalidAmountException e)
        {
            System.out.println("14. Opening balance 100.555: " + e.getMessage());
        }

        // 15. runM2Checks() above still prints exactly what it did at the end of M2
    }

    // ==================== M4: collections ====================
    private static void runM4Checks() throws WalletException
    {
        WalletService service = new WalletService();
        service.addAccount(new SavingsAccount("S001", "Aman", new BigDecimal("10000")));
        service.addAccount(new CurrentAccount("C001", "Ritesh", new BigDecimal("5000")));
        service.addAccount(new SavingsAccount("S002", "Priya", new BigDecimal("3000")));

        service.deposit("S001", new BigDecimal("500"), "salary");
        service.withdraw("S001", new BigDecimal("300"));
        service.transfer("S001", "C001", new BigDecimal("1500"));
        service.transfer("S001", "S002", new BigDecimal("700"));
        service.deposit("S001", new BigDecimal("2500"), "bonus");
        service.transfer("S001", "C001", new BigDecimal("300"));

        Account s001 = service.findAccount("S001");

        System.out.println("=== M4: Collections ===");

        // 1. Balance and history size
        System.out.println("1. " + s001 + " | history entries: " + s001.getHistory().size());

        // 2. Last 3 transactions, newest first (ArrayDeque)
        System.out.println("2. Last 3 transactions:");
        printTransactions(s001.getRecentTransaction(3));

        // 3. Asking for more than exist
        System.out.println("3. getRecentTransactions(10) returned " + s001.getRecentTransaction(10).size() + " entries");

        // 4. Sorted by amount, largest first; equal amounts older first (Comparator chain)
        System.out.println("4. History by amount:");
        printTransactions(s001.getHistoryByAmount());

        // 5. The original history is untouched by the sort
        System.out.println("5. getHistory() still starts with: " + s001.getHistory().get(0));

        // 6. Newest first (anonymous Comparator class)
        System.out.println("6. Newest transaction: " + s001.getHistoryNewestFirst().get(0));

        // 7. Unique counterparties (HashSet)
        Set<String> counterparties = s001.getCounterParties();
        System.out.println("7. Counterparties: " + counterparties + " | size: " + counterparties.size()
                + " | contains C001: " + counterparties.contains("C001")
                + " | contains X999: " + counterparties.contains("X999"));

        // 8. Monthly statement (TreeMap): months come out sorted although added out of order
        List<Transaction> backdated = List.of(
                backdatedTransaction(TransactionType.DEPOSIT, "1000", LocalDateTime.of(2026, 11, 5, 10, 0)),
                backdatedTransaction(TransactionType.WITHDRAWAL, "200", LocalDateTime.of(2026, 9, 12, 10, 0)),
                backdatedTransaction(TransactionType.DEPOSIT, "300", LocalDateTime.of(2026, 11, 20, 10, 0)),
                backdatedTransaction(TransactionType.DEPOSIT, "50", LocalDateTime.of(2026, 10, 1, 10, 0)),
                backdatedTransaction(TransactionType.TRANSFER_OUT, "100", LocalDateTime.of(2026, 9, 30, 10, 0)));

        TreeMap<YearMonth, List<Transaction>> statement = new TreeMap<>(StatementService.groupByMonth(backdated));
        System.out.println("8. Monthly statement:");
        for (Map.Entry<YearMonth, List<Transaction>> entry : statement.entrySet())
        {
            System.out.println("      " + entry.getKey() + " -> " + entry.getValue().size() + " transaction(s)");
        }

        // 9. First and last month
        System.out.println("9. First month: " + statement.firstKey() + " | last month: " + statement.lastKey());

        // 10. All accounts by balance, largest first (Comparator passed as a parameter)
        System.out.println("10. Accounts by balance:");
        for (Account acc : service.getAllAccounts(Comparator.comparing(Account::getBalance).reversed()))
        {
            System.out.println("      " + acc);
        }

        // 11. All accounts by account number
        System.out.println("11. Accounts by number:");
        for (Account acc : service.getAllAccounts(Comparator.comparing(Account::getAccountNo)))
        {
            System.out.println("      " + acc);
        }

        // 12. Remove never-used accounts (Iterator.remove)
        service.addAccount(new SavingsAccount("E001", "Empty One"));
        service.addAccount(new CurrentAccount("E002", "Empty Two"));
        int removed = service.removeEmptyAccounts();
        int left = service.getAllAccounts(Comparator.comparing(Account::getAccountNo)).size();
        System.out.println("12. Removed " + removed + " empty account(s) | accounts left: " + left);
        try
        {
            service.findAccount("E001");
            System.out.println("12. ERROR: E001 still exists");
        }
        catch (AccountNotFoundException e)
        {
            System.out.println("12. " + e.getMessage());
        }

        // 13. equals / hashCode: same account number = same account
        Account first = new SavingsAccount("S001", "Aman", new BigDecimal("5000"));
        Account second = new SavingsAccount("S001", "Someone Else", new BigDecimal("100"));
        Set<Account> set = new HashSet<>();
        set.add(first);
        set.add(second);
        System.out.println("13. equals: " + first.equals(second) + " | ==: " + (first == second)
                + " | HashSet size: " + set.size());

        // 14. Removing inside a for-each loop -> ConcurrentModificationException
        List<String> ids = new ArrayList<>(List.of("S001", "E001", "S002", "E002"));
        try
        {
            for (String id : ids)
            {
                if (id.startsWith("E"))
                {
                    ids.remove(id);
                }
            }
            System.out.println("14. ERROR: no exception, list is " + ids);
        }
        catch (ConcurrentModificationException e)
        {
            System.out.println("14. ConcurrentModificationException caught | list is now: " + ids);
        }

        // 15. The safe way: Iterator.remove()
        ids = new ArrayList<>(List.of("S001", "E001", "S002", "E002"));
        Iterator<String> it = ids.iterator();
        while (it.hasNext())
        {
            if (it.next().startsWith("E"))
            {
                it.remove();
            }
        }
        System.out.println("15. Iterator.remove() | list is now: " + ids);

        // 16. runM2Checks() and runM3Checks() above still print what they did before
    }

    // ==================== helpers ====================
    private static void printTransactions(List<Transaction> transactions)
    {
        for (Transaction t : transactions)
        {
            System.out.println("      " + t);
        }
    }

    private static Transaction backdatedTransaction(TransactionType type, String amount, LocalDateTime when)
    {
        return new Transaction.Builder()
                .type(type)
                .amount(new BigDecimal(amount))
                .timeStamp(when)
                .build();
    }

    // ==================== M5: PIN lock, login, Optional ====================
    private static void runM5Checks() throws WalletException
    {
        WalletService wallet = new WalletService();
        AuthService auth = new AuthService(wallet);
        Account aman = wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        Account ritesh = wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
        Account priya = wallet.openSavingsAccount("Priya", new BigDecimal("3000"), "5678");

        System.out.println("=== M5: PIN lock, login, Optional ===");

        // 1. Generated account numbers
        System.out.println("1. Account numbers: " + aman.getAccountNo() + ", " + ritesh.getAccountNo() + ", " + priya.getAccountNo());

        // 2. Only a hash is stored
        String hash = aman.getPinHash();
        System.out.println("2. Stored hash: " + hash);
        System.out.println("   length: " + hash.length() + " | equals \"1234\": " + hash.equals("1234")
                + " | same input, same hash: " + PinHasher.hash("1234").equals(PinHasher.hash("1234"))
                + " | 1234 vs 1235 differ: " + !PinHasher.hash("1234").equals(PinHasher.hash("1235")));

        // 3. Correct PIN
        System.out.println("3. Login S001/1234: welcome " + auth.login("S001", "1234").getHolderName());

        // 4. Wrong PIN
        tryLogin(auth, "4. Login S001/0000", "S001", "0000");

        // 5. Correct PIN resets the counter
        tryLogin(auth, "5. Login S001/1234", "S001", "1234");

        // 6. Three wrong PINs in a row lock the account
        tryLogin(auth, "6. Login S001/1111", "S001", "1111");
        tryLogin(auth, "   Login S001/2222", "S001", "2222");
        tryLogin(auth, "   Login S001/3333", "S001", "3333");

        // 7. Even the correct PIN is refused while locked
        tryLogin(auth, "7. Login S001/1234 (locked)", "S001", "1234");

        // 8. A locked account can still receive money (locked is not frozen)
        wallet.transfer("C001", "S001", new BigDecimal("100"));
        System.out.println("8. Transfer 100 C001 -> S001 while locked | S001: " + aman.getBalance() + " | locked: " + aman.isLocked());

        // 9. The bank unlocks it
        wallet.unlock("S001");
        tryLogin(auth, "9. After unlock, login S001/1234", "S001", "1234");

        // 10. Unknown account
        tryLogin(auth, "10. Login X999/1234", "X999", "1234");

        // 11. A bad PIN creates no account
        try
        {
            wallet.openSavingsAccount("Bad", new BigDecimal("100"), "12a4");
            System.out.println("11. ERROR: account created with PIN 12a4");
        }
        catch (IllegalArgumentException e)
        {
            int count = wallet.getAllAccounts(Comparator.comparing(Account::getAccountNo)).size();
            System.out.println("11. Open with PIN 12a4: " + e.getMessage() + " | accounts: " + count);
        }

        // 12. Change the PIN
        aman.changePin("1234", "9999");
        tryLogin(auth, "12. After changePin, login S001/9999", "S001", "9999");
        tryLogin(auth, "    Login S001/1234 (old PIN)", "S001", "1234");
        tryLogin(auth, "    Login S001/9999 (reset counter)", "S001", "9999");

        // 13. A bad NEW PIN doesn't use up an attempt
        try
        {
            aman.changePin("9999", "12");
            System.out.println("13. ERROR: new PIN 12 accepted");
        }
        catch (IllegalArgumentException e)
        {
            System.out.println("13. changePin to 12: " + e.getMessage());
        }
        tryLogin(auth, "    Login S001/0000", "S001", "0000");

        // 14. Optional lookup
        System.out.println("14. lookup S001 present: " + wallet.lookup("S001").isPresent()
                + " | lookup X999 empty: " + wallet.lookup("X999").isEmpty()
                + " | X999 name: " + wallet.lookup("X999").map(Account::getHolderName).orElse("unknown")
                + " | C001 name: " + wallet.lookup("C001").map(Account::getHolderName).orElse("unknown"));

        // 15. setPin only works once
        try
        {
            aman.setPin("1111");
            System.out.println("15. ERROR: setPin worked twice");
        }
        catch (IllegalStateException e)
        {
            System.out.println("15. setPin again: " + e.getMessage());
        }

        // 16. The new PIN must be different
        try
        {
            priya.changePin("5678", "5678");
            System.out.println("16. ERROR: same PIN accepted");
        }
        catch (IllegalArgumentException e)
        {
            System.out.println("16. changePin to the same PIN: " + e.getMessage());
        }

        // 17. runM2Checks() to runM4Checks() above still print what they did before
    }

    private static void tryLogin(AuthService auth, String label, String accountNo, String pin)
    {
        try
        {
            Account account = auth.login(accountNo, pin);
            System.out.println(label + ": welcome " + account.getHolderName());
        }
        catch (IncorrectPinException e)
        {
            System.out.println(label + ": " + e.getMessage() + " (attemptsLeft = " + e.getAttemptsLeft() + ")");
        }
        catch (AccountLockedException | AccountNotFoundException e)
        {
            System.out.println(label + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
    }

    // ==================== M6: saving and loading ====================
    private static void runM6Checks() throws WalletException, IOException
    {
        Path file = Path.of("target", "m6-check.dat");
        Files.deleteIfExists(file);

        System.out.println("=== M6: Saving and loading ===");

        // 1. First run: no file yet
        System.out.println("1. loadAll() before the file exists: " + new FileAccountDAO(file).loadAll().size() + " account(s)");

        // 2. Build a wallet that saves to the file
        WalletService wallet1 = new WalletService(new FileAccountDAO(file));
        AuthService auth1 = new AuthService(wallet1);
        wallet1.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        wallet1.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
        wallet1.deposit("S001", new BigDecimal("500"), "salary");
        wallet1.transfer("S001", "C001", new BigDecimal("1000"));
        wallet1.freeze("C001");
        System.out.println("2. Two wrong PINs for S001:");
        tryLogin(auth1, "     S001/0000", "S001", "0000");
        tryLogin(auth1, "     S001/1111", "S001", "1111");

        // 3. The file
        Path temp = Path.of("target", "m6-check.dat.tmp");
        System.out.println("3. File exists: " + Files.exists(file) + " | size: " + Files.size(file)
                + " bytes | .tmp left over: " + Files.exists(temp));

        // 4. "Restart": a brand-new WalletService reading the same file
        WalletService wallet2 = new WalletService(new FileAccountDAO(file));
        Account loadedS001 = wallet2.findAccount("S001");
        Account loadedC001 = wallet2.findAccount("C001");
        System.out.println("4. After reload: " + wallet2.accountCount() + " accounts | S001: " + loadedS001.getBalance()
                + " | C001: " + loadedC001.getBalance() + " | C001 frozen: " + loadedC001.isFrozen());
        System.out.println("   S001 history (" + loadedS001.getHistory().size() + " entries):");
        printTransactions(loadedS001.getHistory());

        // 5. New objects, but equal ones
        Account originalS001 = wallet1.findAccount("S001");
        System.out.println("5. original == loaded: " + (originalS001 == loadedS001)
                + " | equals: " + originalS001.equals(loadedS001)
                + " | same PIN hash: " + originalS001.getPinHash().equals(loadedS001.getPinHash()));

        // 6. The 2 wrong PINs were saved: one more locks the account
        AuthService auth2 = new AuthService(wallet2);
        tryLogin(auth2, "6. After reload, S001/2222", "S001", "2222");

        // 7. The PIN hash survived
        tryLogin(auth2, "7. After reload, C001/4321", "C001", "4321");

        // 8. The lock was saved too
        System.out.println("8. Third load, S001 locked: " + new WalletService(new FileAccountDAO(file)).findAccount("S001").isLocked());

        // 9. A corrupt file is reported, and left alone
        Files.writeString(file, "this is not a wallet");
        try
        {
            new WalletService(new FileAccountDAO(file));
            System.out.println("9. ERROR: a corrupt file was loaded");
        }
        catch (DataAccessException e)
        {
            System.out.println("9. " + e.getMessage() + " | cause: " + e.getCause().getClass().getSimpleName());
            System.out.println("   File still contains: " + Files.readString(file));
        }

        // 10. The in-memory DAO writes nothing
        WalletService memory = new WalletService();
        memory.openSavingsAccount("Test", new BigDecimal("100"), "1111");
        System.out.println("10. In-memory wallet works: " + memory.accountCount() + " account");

        // 11. runM2Checks() to runM5Checks() above still print what they did before
    }

    // ==================== M7: ids, statements, data streams ====================
    private static void runM7Checks() throws WalletException, IOException
    {
        System.out.println("=== M7: Ids, statements, data streams ===");

        // 1. Each transaction type knows if it's money in or out
        System.out.print("1. ");
        for (TransactionType type : TransactionType.values())
        {
            System.out.print(type + "=" + type.isCredit() + " ");
        }
        System.out.println();

        // 2. Move the id counter forward
        Transaction.continueIdsAfter(1000);
        System.out.println("2. After continueIdsAfter(1000), new id: " + backdatedTransaction(TransactionType.DEPOSIT, "1", LocalDateTime.now()).getId());

        // 3. It never moves backwards
        Transaction.continueIdsAfter(5);
        System.out.println("3. After continueIdsAfter(5), new id: " + backdatedTransaction(TransactionType.DEPOSIT, "1", LocalDateTime.now()).getId());

        // 4. Export a statement for this month
        WalletService wallet = new WalletService();
        wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
        wallet.deposit("S001", new BigDecimal("500"), "salary");
        wallet.withdraw("S001", new BigDecimal("200"));
        wallet.transfer("S001", "C001", new BigDecimal("1000"));
        wallet.transfer("C001", "S001", new BigDecimal("300"));
        Path exports = Path.of("target", "exports");
        Path statement = StatementService.exportMonthlyStatement(wallet.findAccount("S001"), YearMonth.now(), exports);
        List<String> lines = Files.readAllLines(statement);
        System.out.println("4. Wrote " + statement + " | lines: " + lines.size());

        // 5. Read it back
        System.out.println("5. File contents:");
        for (String line : lines)
        {
            System.out.println("      " + line);
        }

        // 6. A month with no transactions
        Path empty = StatementService.exportMonthlyStatement(wallet.findAccount("S001"), YearMonth.of(2020, 1), exports);
        System.out.println("6. Wrote " + empty + " | lines: " + Files.readAllLines(empty).size());

        // 7. Data streams: write primitives as raw bytes
        Path record = Path.of("target", "record.bin");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new FileOutputStream(record.toFile()))))
        {
            out.writeLong(42);           // 8 bytes
            out.writeUTF("S001");        // 2 (length) + 4 = 6 bytes
            out.writeInt(3);             // 4 bytes
            out.writeBoolean(true);      // 1 byte
        }
        System.out.println("7. record.bin size: " + Files.size(record) + " bytes");

        // 8. Read them back, in the same order
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new FileInputStream(record.toFile()))))
        {
            System.out.println("8. Read back: " + in.readLong() + " " + in.readUTF() + " " + in.readInt() + " " + in.readBoolean());

            // 9. Reading past the end
            try
            {
                in.readInt();
                System.out.println("9. ERROR: read past the end");
            }
            catch (EOFException e)
            {
                System.out.println("9. One more readInt(): EOFException");
            }
        }

        // 10. runM2Checks() to runM6Checks() above still print what they did before
    }

    // ==================== M8: CSV import, backup, restore ====================
    private static void runM8Checks() throws WalletException, IOException
    {
        Path folder = Path.of("target", "m8");
        deleteFolder(folder);

        System.out.println("=== M8: CSV import, backup, restore ===");

        // 1-3. Import the sample CSV into a wallet that already has S001 and C001
        WalletService wallet = new WalletService();
        wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
        ImportResult result = new ImportService(wallet).importAccounts(Path.of("samples", "accounts.csv"));
        System.out.println("1. Created: " + result.createdAccounts());
        System.out.println("2. Errors (" + result.errors().size() + "):");
        for (String error : result.errors())
        {
            System.out.println("      " + error);
        }
        System.out.println("3. Accounts: " + wallet.accountCount()
                + " | C002 balance: " + wallet.findAccount("C002").getBalance()
                + " | S003 name: '" + wallet.findAccount("S003").getHolderName() + "'"
                + " | C003 history: " + wallet.findAccount("C003").getHistory().size());

        // 4. A missing file is an IOException, not a row error
        try
        {
            new ImportService(wallet).importAccounts(Path.of("samples", "nope.csv"));
            System.out.println("4. ERROR: imported a missing file");
        }
        catch (IOException e)
        {
            System.out.println("4. Missing file: " + e.getClass().getSimpleName());
        }

        // 5. A file-backed wallet and a backup service
        Path data = folder.resolve("wallet.dat");
        Path backupFolder = folder.resolve("backup");
        WalletService fileWallet = new WalletService(new FileAccountDAO(data));
        fileWallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        BackupService backups = new BackupService(data, backupFolder);
        System.out.println("5. Backup folder exists before the first backup: " + backupFolder.toFile().exists());

        // 6. First backup
        Path first = backups.backup();
        System.out.println("6. " + first.getFileName() + " | folder exists now: " + backupFolder.toFile().exists()
                + " | sizes: " + Files.size(first) + " / " + Files.size(data)
                + " | mismatch: " + Files.mismatch(first, data));

        // 7. A second backup in the same second
        Path second = backups.backup();
        System.out.println("7. " + second.getFileName() + " | backups listed: " + backups.listBackups().size()
                + " | newest first: " + backups.listBackups().get(0).getFileName());

        // 8. The two copy methods give identical files
        Path copy1 = folder.resolve("copy-finally.dat");
        Path copy2 = folder.resolve("copy-resources.dat");
        long bytes1 = BackupService.copyWithFinally(data.toFile(), copy1.toFile());
        long bytes2 = BackupService.copyWithResources(data.toFile(), copy2.toFile());
        System.out.println("8. Copied " + bytes1 + " and " + bytes2 + " bytes | identical: " + (Files.mismatch(copy1, copy2) == -1));

        // 9. Restore the first backup
        fileWallet.deposit("S001", new BigDecimal("1000"), "after backup");
        System.out.println("9. Before restore, file says S001: " + new WalletService(new FileAccountDAO(data)).findAccount("S001").getBalance());
        backups.restore(first);
        System.out.println("   After restore, file says S001: " + new WalletService(new FileAccountDAO(data)).findAccount("S001").getBalance()
                + " | backups now: " + backups.listBackups().size());

        // 10. A broken backup is refused, and the data is untouched
        Path broken = backupFolder.resolve("wallet_broken.dat");
        Files.writeString(broken, "broken");
        long sizeBefore = Files.size(data);
        try
        {
            backups.restore(broken);
            System.out.println("10. ERROR: restored a broken backup");
        }
        catch (DataAccessException e)
        {
            System.out.println("10. " + e.getMessage() + " | data unchanged: " + (Files.size(data) == sizeBefore));
        }

        // 11. Copying a file that doesn't exist
        try
        {
            BackupService.copyWithResources(folder.resolve("none.dat").toFile(), folder.resolve("x.dat").toFile());
            System.out.println("11. ERROR: copied a missing file");
        }
        catch (FileNotFoundException e)
        {
            System.out.println("11. Copy of a missing file: FileNotFoundException");
        }

        // 12. runM2Checks() to runM7Checks() above still print what they did before
    }

    private static void deleteFolder(Path folder)
    {
        File[] files = folder.toFile().listFiles();
        if (files != null)
        {
            for (File f : files)
            {
                if (f.isDirectory())
                {
                    deleteFolder(f.toPath());
                }
                f.delete();
            }
        }
        folder.toFile().delete();
    }

    // ==================== M9: logging ====================
    private static void runM9Checks() throws WalletException, IOException
    {
        Path logs = Path.of("target", "m9-logs");
        Path dataFolder = Path.of("target", "m9");
        deleteFolder(logs);
        deleteFolder(dataFolder);
        LogConfig.setup(logs, Level.INFO);

        System.out.println("=== M9: Logging ===");

        // 1. The app logger: two file handlers, nothing passed up to the console
        System.out.println("1. Handlers: " + LogConfig.appLogger().getHandlers().length
                + " | use parent handlers: " + LogConfig.appLogger().getUseParentHandlers());

        // 2. A session full of normal and security events
        Path data = dataFolder.resolve("wallet.dat");
        WalletService wallet = new WalletService(new FileAccountDAO(data));
        AuthService auth = new AuthService(wallet);
        wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
        wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
        wallet.deposit("S001", new BigDecimal("500"), "salary");
        wallet.transfer("S001", "C001", new BigDecimal("1000"));
        auth.login("S001", "1234");
        for (String pin : new String[] { "0000", "1111", "2222", "1234" })
        {
            try
            {
                auth.login("S001", pin);
            }
            catch (WalletException e)
            {
                // expected: wrong PINs, then the lock
            }
        }
        try
        {
            auth.login("X999", "1234");
        }
        catch (WalletException e)
        {
            // expected: unknown account
        }
        wallet.freeze("C001");
        try
        {
            wallet.deposit("C001", new BigDecimal("100"), null);
        }
        catch (WalletException e)
        {
            // expected: frozen
        }
        try
        {
            wallet.transfer("S001", "C001", new BigDecimal("100"));
        }
        catch (WalletException e)
        {
            // expected: frozen
        }
        wallet.unfreeze("C001");
        wallet.unlock("S001");
        System.out.println("2. Session done (nothing above or below this line came from the logger)");

        // 3. The audit trail
        List<String> walletLines = Files.readAllLines(logs.resolve("wallet.log"));
        System.out.println("3. wallet.log (" + walletLines.size() + " lines):");
        for (String line : walletLines)
        {
            System.out.println("      " + line.substring(20));          // skip the date and time
        }

        // 4. The security log: only SECURITY lines
        List<String> securityLines = Files.readAllLines(logs.resolve("security.log"));
        System.out.println("4. security.log (" + securityLines.size() + " lines):");
        for (String line : securityLines)
        {
            System.out.println("      " + line.substring(20));
        }

        // 5. An error is logged with its stack trace
        Path garbage = dataFolder.resolve("garbage.dat");
        Files.writeString(garbage, "garbage");
        try
        {
            new FileAccountDAO(garbage).loadAll();
        }
        catch (DataAccessException e)
        {
            // expected
        }
        List<String> afterError = Files.readAllLines(logs.resolve("wallet.log"));
        System.out.println("5. After a corrupt load, wallet.log ends with:");
        for (String line : afterError.subList(walletLines.size(), Math.min(afterError.size(), walletLines.size() + 3)))
        {
            System.out.println("      " + line);
        }

        // 6. No PIN and no PIN hash anywhere
        String everything = Files.readString(logs.resolve("wallet.log")) + Files.readString(logs.resolve("security.log"));
        System.out.println("6. Logs contain \"1234\": " + everything.contains("1234")
                + " | contain the PIN hash: " + everything.contains(PinHasher.hash("1234")));

        // 7. FINE messages appear only when the level allows them
        Path fineLogs = Path.of("target", "m9-fine");
        deleteFolder(fineLogs);
        LogConfig.setup(fineLogs, Level.FINE);
        new WalletService(new FileAccountDAO(data)).save();
        System.out.println("7. With level FINE:");
        for (String line : Files.readAllLines(fineLogs.resolve("wallet.log")))
        {
            System.out.println("      " + line.substring(20));
        }

        // 8. With level INFO (check 3) there were no FINE lines
        boolean anyFine = false;
        for (String line : walletLines)
        {
            if (line.contains(" FINE "))
            {
                anyFine = true;
            }
        }
        System.out.println("8. FINE lines in the INFO log: " + anyFine);

        // back to the normal DemoChecks log folder
        LogConfig.setup(Path.of("target", "logs"), Level.INFO);

        // 9. runM2Checks() to runM8Checks() above still print what they did before, with no log lines on the console
    }
    // ==================== M10: MySQL and JDBC ====================
    private static void runM10Checks()
    {
        System.out.println("=== M10: MySQL and JDBC ===");

        // 0. No database configured: skip, so DemoChecks still runs on any computer
        if (!DBConnection.isConfigured())
        {
            System.out.println("M10 skipped: no db.properties");
            return;
        }

        Connection kept = null;
        try (Connection con = DBConnection.getConnection())
        {
            kept = con;

            // 1. Connected?
            DatabaseMetaData meta = con.getMetaData();
            System.out.println("1. Valid: " + con.isValid(2) + " | " + meta.getDatabaseProductName() + " "
                    + meta.getDatabaseProductVersion() + " | " + DBConnection.url());


            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT account_no, holder_name, account_type, balance, frozen FROM accounts ORDER BY account_no"))
            {
                while (rs.next())
                {
                    BigDecimal balance = rs.getBigDecimal("balance");
                    System.out.println("2. " + rs.getString("account_no") + " " + rs.getString("holder_name") + " "
                            + rs.getString("account_type") + " " + balance + " frozen=" + rs.getBoolean("frozen")
                            + " | 3. " + balance.getClass().getSimpleName() + " scale " + balance.scale());
                }
            }

            // 4. Group and count
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery(
                         "SELECT account_no, COUNT(*) AS n, SUM(amount) AS total FROM transactions GROUP BY account_no ORDER BY account_no"))
            {
                while (rs.next())
                {
                    System.out.println("4. " + rs.getString("account_no") + " " + rs.getInt("n") + " " + rs.getBigDecimal("total"));
                }
            }

            // 5-6. A PreparedStatement with a ? parameter
            try (PreparedStatement ps = con.prepareStatement("SELECT holder_name, pin_hash FROM accounts WHERE account_no = ?"))
            {
                ps.setString(1, "S001");
                try (ResultSet rs = ps.executeQuery())
                {
                    if (rs.next())
                    {
                        System.out.println("5. S001 belongs to " + rs.getString("holder_name")
                                + " | hash matches PinHasher: " + rs.getString("pin_hash").equals(PinHasher.hash("1234")));
                    }
                }
                ps.setString(1, "X999");
                try (ResultSet rs = ps.executeQuery())
                {
                    System.out.println("6. X999 found: " + rs.next());
                }
            }

            // 7-10. The database rejects bad data on its own
            tryUpdate(con, "7. Duplicate account S001",
                    "INSERT INTO accounts (account_no, holder_name, account_type, balance, pin_hash) VALUES ('S001', 'Copy', 'SAVINGS', 1.00, 'x')");
            tryUpdate(con, "8. Transaction for X999",
                    "INSERT INTO transactions (account_no, type, amount) VALUES ('X999', 'DEPOSIT', 10.00)");
            tryUpdate(con, "9. Negative amount",
                    "INSERT INTO transactions (account_no, type, amount) VALUES ('S001', 'DEPOSIT', -5.00)");
            tryUpdate(con, "10. Savings balance -1",
                    "UPDATE accounts SET balance = -1 WHERE account_no = 'S001'");
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT balance FROM accounts WHERE account_no = 'S001'"))
            {
                rs.next();
                System.out.println("    S001 balance is still " + rs.getBigDecimal("balance"));
            }

            // 11. Zero rows changed is not an error, but you must notice it
            try (Statement st = con.createStatement())
            {
                int rows = st.executeUpdate("UPDATE accounts SET frozen = TRUE WHERE account_no = 'Z999'");
                System.out.println("11. UPDATE for Z999 changed " + rows + " row(s)");
            }
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: database check failed: " + describe(e));
            return;
        }

        // 12. A wrong password
        try (Connection con = DBConnection.connect(DBConnection.url(), "payvault", "wrong"))
        {
            System.out.println("12. ERROR: connected with a wrong password");
        }
        catch (SQLException e)
        {
            System.out.println("12. Wrong password: " + describe(e));
        }

        // 13. try-with-resources closed the connection
        try
        {
            System.out.println("13. Connection closed after the try block: " + kept.isClosed());
        }
        catch (SQLException e)
        {
            System.out.println("13. ERROR: " + e.getMessage());
        }

        // 14. Stop the MySQL84 service and run again to see a CommunicationsException (manual check)
        // 15. The earlier checks above still print what they did before
    }

    private static void tryUpdate(Connection con, String label, String sql)
    {
        try (Statement st = con.createStatement())
        {
            st.executeUpdate(sql);
            System.out.println(label + ": ERROR, the database accepted it");
        }
        catch (SQLException e)
        {
            System.out.println(label + ": rejected | " + describe(e));
        }
    }

    private static String describe(SQLException e)
    {
        return e.getClass().getSimpleName() + " | code " + e.getErrorCode() + " | SQLState " + e.getSQLState()
                + " | " + e.getMessage().lines().findFirst().orElse("");
    }
    // ==================== M11: JdbcAccountDAO ====================
    private static void runM11Checks() throws WalletException, IOException
    {
        System.out.println("=== M11: JdbcAccountDAO ===");

        if (!DBConnection.hasTestDatabase())
        {
            System.out.println("M11 skipped: no db.test.url");
            return;
        }

        try
        {
            resetTestDatabase();
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: could not rebuild payvault_test: " + describe(e));
            return;
        }

        // 1. Load the seed data through the DAO
        JdbcAccountDAO dao = new JdbcAccountDAO(DBConnection::getTestConnection);
        for (Account account : dao.loadAll())
        {
            System.out.println("1. " + account + " | " + account.getClass().getSimpleName() + " | history " + account.getHistory());
        }

        // 2. Use it like the real app does
        WalletService wallet1 = new WalletService(dao);
        AuthService auth1 = new AuthService(wallet1);
        wallet1.deposit("S001", new BigDecimal("500"), "salary");
        wallet1.transfer("S001", "C001", new BigDecimal("1000"));
        wallet1.openCurrentAccount("Priya", new BigDecimal("300"), "5678");
        for (String pin : new String[] { "0000", "1111" })
        {
            try
            {
                auth1.login("S001", pin);
            }
            catch (WalletException e)
            {
                // expected: wrong PIN
            }
        }
        wallet1.freeze("C001");
        System.out.println("2. Rows: accounts " + countRows("accounts") + " | transactions " + countRows("transactions"));

        // 3-4. "Restart": a brand-new wallet loaded from the database
        WalletService wallet2 = new WalletService(new JdbcAccountDAO(DBConnection::getTestConnection));
        for (Account account : wallet2.getAllAccounts(Comparator.comparing(Account::getAccountNo)))
        {
            System.out.println("3. " + account.getAccountNo() + " " + account.getBalance() + " frozen=" + account.isFrozen()
                    + " attempts=" + account.getFailedPinAttempts() + " history=" + account.getHistory().size());
        }
        System.out.println("4. S001 history after reload:");
        printTransactions(wallet2.findAccount("S001").getHistory());

        // 5. The two wrong PINs were saved: one more locks it
        AuthService auth2 = new AuthService(wallet2);
        try
        {
            auth2.login("S001", "2222");
            System.out.println("5. ERROR: logged in with a wrong PIN");
        }
        catch (AccountLockedException e)
        {
            System.out.println("5. " + e.getMessage());
        }

        // 6. The new account's PIN hash was saved
        System.out.println("6. Login C002/5678: welcome " + auth2.login("C002", "5678").getHolderName());

        // 7. Removed accounts are deleted from the table
        wallet2.openSavingsAccount("Empty", BigDecimal.ZERO, "1111");
        System.out.println("7. Accounts after opening 'Empty': " + countRows("accounts"));
        int removed = wallet2.removeEmptyAccounts();
        System.out.println("   removeEmptyAccounts(): " + removed + " | accounts now: " + countRows("accounts"));

        // 8. A failed save is rolled back completely
        int before = countRows("accounts");
        try
        {
            wallet2.openSavingsAccount("X".repeat(150), new BigDecimal("10"), "1234");
            System.out.println("8. ERROR: a 150-character name was saved");
        }
        catch (DataAccessException e)
        {
            System.out.println("8. " + e.getMessage() + " | cause: " + e.getCause().getClass().getSimpleName()
                    + " | accounts: " + before + " -> " + countRows("accounts"));
        }

        // 9-10. SQL injection: Statement vs PreparedStatement
        String input = "' OR '1'='1";
        try (Connection con = DBConnection.getTestConnection())
        {
            try (Statement st = con.createStatement();
                 ResultSet rs = st.executeQuery("SELECT account_no FROM accounts WHERE account_no = '" + input + "'"))
            {
                int rows = 0;
                while (rs.next())
                {
                    rows++;
                }
                System.out.println("9. Statement with \"" + input + "\" glued in: " + rows + " row(s)");
            }
            try (PreparedStatement ps = con.prepareStatement("SELECT account_no FROM accounts WHERE account_no = ?"))
            {
                ps.setString(1, input);
                try (ResultSet rs = ps.executeQuery())
                {
                    int rows = 0;
                    while (rs.next())
                    {
                        rows++;
                    }
                    System.out.println("10. PreparedStatement with the same input: " + rows + " row(s)");
                }
            }
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: " + describe(e));
        }

        // 11. The earlier checks above still print what they did before; the real payvault database is untouched
    }

    private static void resetTestDatabase() throws SQLException, IOException
    {
        runScript("sql/schema.sql", ";");
        runScript("sql/seed.sql", ";");
        runScript("sql/procedures.sql", "$$");          // the procedure body contains ';', so it ends with $$
    }

    private static void runScript(String file, String separator) throws SQLException, IOException
    {
        String script = Files.readString(Path.of(file))
                .replaceAll("(?m)^--.*$", "")                               // comment lines
                .replaceAll("(?m)^DELIMITER.*$", "")                        // only Workbench understands DELIMITER
                .replaceAll("(?m)^(USE |CREATE DATABASE).*$", "");          // stay in payvault_test
        try (Connection con = DBConnection.getTestConnection();
             Statement st = con.createStatement())
        {
            for (String part : script.split(Pattern.quote(separator)))
            {
                String sql = part.trim();
                if (!sql.isEmpty())
                {
                    st.execute(sql);
                }
            }
        }
    }

    private static int countRows(String table)
    {
        try (Connection con = DBConnection.getTestConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM " + table))      // table name is ours, not user input
        {
            rs.next();
            return rs.getInt(1);
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: " + describe(e));
            return -1;
        }
    }
    // ==================== M12: transactions and the race condition ====================
    private static void runM12Checks() throws IOException
    {
        System.out.println("=== M12: Transactions and the race condition ===");

        if (!DBConnection.hasTestDatabase())
        {
            System.out.println("M12 skipped: no db.test.url");
            return;
        }

        try
        {
            resetTestDatabase();
            System.out.println("0. After the rebuild: " + bankState());

            JdbcTransferDAO transfers = new JdbcTransferDAO(DBConnection::getTestConnection);

            // 1. A normal transfer, in one database transaction
            tryTransfer(transfers, "1. Transfer 1000 S001 -> C001", "S001", "C001", "1000");
            printTransactionRows();

            // 2. A crash right after the debit: rollback puts the money back
            transfers.setFailMidTransfer(true);
            tryTransfer(transfers, "2. Transfer 500 with a crash after the debit", "S001", "C001", "500");
            transfers.setFailMidTransfer(false);

            // 3-6. Every rule is still checked, and a refused transfer changes nothing
            tryTransfer(transfers, "3. Transfer 3000.01 (S001 can send 3000.00)", "S001", "C001", "3000.01");
            runSql("UPDATE accounts SET frozen = TRUE WHERE account_no = 'C001'");
            tryTransfer(transfers, "4. Transfer 10 into a frozen C001", "S001", "C001", "10");
            runSql("UPDATE accounts SET frozen = FALSE WHERE account_no = 'C001'");
            tryTransfer(transfers, "5. Transfer 10 to X999", "S001", "X999", "10");
            tryTransfer(transfers, "6. Transfer 10 to the same account", "S001", "S001", "10");
            tryTransfer(transfers, "6. Transfer -5", "S001", "C001", "-5");

            // 7. The race condition: two threads, unsafe read-compute-write
            resetTestDatabase();
            race("7. Unsafe: 2 threads x 50 transfers of 1.00", () -> transfers.unsafeTransfer("S001", "C001", new BigDecimal("1.00")));

            // 8. The same race with the transactional, locked transfer
            resetTestDatabase();
            race("8. Safe:   2 threads x 50 transfers of 1.00", () ->
            {
                try
                {
                    transfers.transfer("S001", "C001", new BigDecimal("1.00"));
                }
                catch (WalletException e)
                {
                    System.out.println("   ERROR: " + e.getMessage());
                }
            });
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: " + describe(e));
        }
        catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            System.out.println("ERROR: interrupted");
        }

        // 9. The earlier checks above still print what they did before
    }

    private static void tryTransfer(JdbcTransferDAO transfers, String label, String from, String to, String amount)
            throws SQLException
    {
        try
        {
            transfers.transfer(from, to, new BigDecimal(amount));
            System.out.println(label + ": done");
        }
        catch (WalletException | RuntimeException e)
        {
            System.out.println(label + ": " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        System.out.println("   " + bankState());
    }

    private static void race(String label, Runnable oneTransfer) throws SQLException, InterruptedException
    {
        Runnable fiftyTransfers = () ->
        {
            for (int i = 0; i < 50; i++)
            {
                oneTransfer.run();
            }
        };
        Thread first = new Thread(fiftyTransfers);
        Thread second = new Thread(fiftyTransfers);
        first.start();                                  // both threads now run at the same time
        second.start();
        first.join();                                   // wait until both have finished
        second.join();
        System.out.println(label + " -> " + bankState() + "   (correct: C001=2100.00, S001=4900.00, total 7000.00)");
    }

    private static String bankState() throws SQLException
    {
        String sql = "SELECT (SELECT GROUP_CONCAT(CONCAT(account_no, '=', balance) ORDER BY account_no SEPARATOR ', ') FROM accounts), "
                + "(SELECT SUM(balance) FROM accounts), (SELECT COUNT(*) FROM transactions)";
        try (Connection con = DBConnection.getTestConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery(sql))
        {
            rs.next();
            return rs.getString(1) + " | total " + rs.getBigDecimal(2) + " | " + rs.getInt(3) + " transaction rows";
        }
    }

    private static void printTransactionRows() throws SQLException
    {
        try (Connection con = DBConnection.getTestConnection();
             Statement st = con.createStatement();
             ResultSet rs = st.executeQuery("SELECT id, account_no, type, amount, counterparty FROM transactions ORDER BY id"))
        {
            while (rs.next())
            {
                System.out.println("      row " + rs.getLong("id") + " " + rs.getString("account_no") + " " + rs.getString("type")
                        + " " + rs.getBigDecimal("amount") + " " + rs.getString("counterparty"));
            }
        }
    }

    private static void runSql(String sql) throws SQLException
    {
        try (Connection con = DBConnection.getTestConnection();
             Statement st = con.createStatement())
        {
            st.executeUpdate(sql);
        }
    }
    // ==================== M13: stored procedure and scrollable report ====================
    private static void runM13Checks() throws WalletException, IOException
    {
        System.out.println("=== M13: Stored procedure and scrollable report ===");

        if (!DBConnection.hasTestDatabase())
        {
            System.out.println("M13 skipped: no db.test.url");
            return;
        }
        try
        {
            resetTestDatabase();
        }
        catch (SQLException e)
        {
            System.out.println("ERROR: could not rebuild payvault_test: " + describe(e));
            return;
        }

        WalletService wallet = new WalletService(new JdbcAccountDAO(DBConnection::getTestConnection));
        wallet.openSavingsAccount("Priya", new BigDecimal("3000"), "5678");     // S002
        wallet.openSavingsAccount("Zero", BigDecimal.ZERO, "1111");             // S003
        wallet.openSavingsAccount("Frozen", new BigDecimal("1200"), "2222");    // S004
        wallet.freeze("S004");

        // 1. What Java expects
        System.out.println("1. Before:");
        for (Account account : wallet.getAllAccounts(Comparator.comparing(Account::getAccountNo)))
        {
            String interest = "";
            if (account instanceof InterestBearing ib)
            {
                interest = " | Java's calculateInterest(): " + ib.calculateInterest();
            }
            System.out.println("      " + account.getAccountNo() + " " + account.getBalance() + interest);
        }

        // 2. The stored procedure, through a CallableStatement
        JdbcAdminDAO admin = new JdbcAdminDAO(DBConnection::getTestConnection);
        int credited = admin.applyMonthlyInterest(SavingsAccount.ANNUAL_RATE);
        System.out.println("2. applyMonthlyInterest -> credited " + credited + " account(s)");

        // 3. Reload: the database changed the balances, not Java
        wallet.reload();
        System.out.println("3. After reload():");
        for (Account account : wallet.getAllAccounts(Comparator.comparing(Account::getAccountNo)))
        {
            List<Transaction> history = account.getHistory();
            String last = history.isEmpty() ? "(no transactions)" : "last: " + history.get(history.size() - 1);
            System.out.println("      " + account.getAccountNo() + " " + account.getBalance() + " | " + last);
        }

        // 4. Once per month: the procedure's SIGNAL reaches Java
        try
        {
            admin.applyMonthlyInterest(SavingsAccount.ANNUAL_RATE);
            System.out.println("4. ERROR: interest applied twice in one month");
        }
        catch (WalletException e)
        {
            SQLException cause = (SQLException) e.getCause();
            System.out.println("4. Again: " + e.getMessage() + " | SQLState " + cause.getSQLState());
        }

        // 5. The scrollable report
        System.out.println("5. transactionReport(3):");
        for (String line : admin.transactionReport(3))
        {
            System.out.println("      " + line);
        }

        // 6. The wallet keeps working after the reload, with no id clash
        wallet.deposit("S001", new BigDecimal("100"), "after reload");
        List<Transaction> s001 = wallet.findAccount("S001").getHistory();
        System.out.println("6. Deposit after reload: S001 " + wallet.findAccount("S001").getBalance()
                + " | new transaction id #" + s001.get(s001.size() - 1).getId());

        // 7. The earlier checks above still print what they did before
    }
}