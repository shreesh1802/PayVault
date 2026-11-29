package com.payvault.ui;

import com.payvault.exception.InvalidAmountException;
import com.payvault.exception.WalletException;
import com.payvault.model.Account;
import com.payvault.model.Transaction;
import com.payvault.service.AuthService;
import com.payvault.service.StatementService;
import com.payvault.service.WalletService;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.Scanner;

import com.payvault.exception.DataAccessException;

import com.payvault.service.BackupService;
import com.payvault.service.ImportResult;
import com.payvault.service.ImportService;

import com.payvault.dao.JdbcAdminDAO;
import com.payvault.model.SavingsAccount;

public class ConsoleApp
{
    private final WalletService wallet;
    private final AuthService auth;
    private final Scanner in;
    private final BackupService backups;
    private final JdbcAdminDAO admin = new JdbcAdminDAO();
    // null when the data is in MySQL

    private static final String NO_BACKUPS =
            "Backups are only for file storage. For MySQL, use mysqldump or MySQL Workbench (Server -> Data Export).";

    public ConsoleApp(WalletService wallet, BackupService backups)
    {
        this.wallet = wallet;
        this.backups = backups;
        this.auth = new AuthService(wallet);
        this.in = new Scanner(System.in);
    }

    public void run()
    {
        try
        {
            System.out.println("=== Welcome to PayVault ===");
            boolean running = true;
            while (running)
            {
                System.out.println();
                System.out.println("1. Register   2. Login   3. Import accounts (CSV)   4. Backup   5. Restore   6. Admin   7. Exit");
                int choice = readInt("Choose: ");
                switch (choice)
                {
                    case 1 -> register();
                    case 2 -> login();
                    case 3 -> importAccounts();
                    case 4 -> makeBackup();
                    case 5 -> running = !restoreBackup();      // after a restore, the app must restart
                    case 6 -> adminMenu();
                    case 7 -> running = false;
                    default -> System.out.println("Please choose 1 to 7.");

                }
            }
            System.out.println("Goodbye!");
        }
        catch (NoSuchElementException e)
        {
            System.out.println();
            System.out.println("Input ended. Goodbye!");
        }
        finally
        {
            in.close();
        }
    }

    private void importAccounts()
    {
        Path csv = Path.of(readLine("CSV file to import: "));
        if (!csv.toFile().exists())
        {
            System.out.println("❌ No such file: " + csv);
            return;
        }
        try
        {
            if (backups != null)
            {
                Path safety = backups.backup();
                System.out.println("Backup made first: " + safety);
            }
            ImportResult result = new ImportService(wallet).importAccounts(csv);
            System.out.println("✅ Imported " + result.createdAccounts().size() + " account(s):");
            for (String created : result.createdAccounts())
            {
                System.out.println("   " + created);
            }
            if (!result.errors().isEmpty())
            {
                System.out.println("⚠️ Skipped " + result.errors().size() + " line(s):");
                for (String error : result.errors())
                {
                    System.out.println("   " + error);
                }
            }
        }
        catch (IOException e)
        {
            System.out.println("❌ Could not read " + csv + ": " + e.getMessage());
        }
    }

    private void adminMenu()
    {
        if (backups != null)                        // file storage: there is no database to run the procedure in
        {
            System.out.println("The admin tools need MySQL storage.");
            return;
        }
        while (true)
        {
            System.out.println();
            System.out.println("[Admin] 1. Apply monthly interest   2. Transaction report   3. Back");
            int choice = readInt("Choose: ");
            switch (choice)
            {
                case 1 -> applyInterest();
                case 2 -> {
                    for (String line : admin.transactionReport(5))
                    {
                        System.out.println(line);
                    }
                }
                case 3 -> {
                    return;
                }
                default -> System.out.println("Please choose 1, 2 or 3.");
            }
        }
    }

    private void applyInterest()
    {
        try
        {
            int credited = admin.applyMonthlyInterest(SavingsAccount.ANNUAL_RATE);
            wallet.reload();                        // the database changed the balances: re-read them
            System.out.println("✅ Interest credited to " + credited + " account(s)");
        }
        catch (WalletException | DataAccessException e)
        {
            System.out.println("❌ " + e.getMessage());
        }
    }

    private void makeBackup()
    {
        if (backups == null)
        {
            System.out.println(NO_BACKUPS);
            return;
        }
        try
        {
            System.out.println("✅ Backup saved to " + backups.backup());
        }
        catch (IOException e)
        {
            System.out.println("❌ Backup failed: " + e.getMessage());
        }
    }

    private boolean restoreBackup()
    {
        if (backups == null)
        {
            System.out.println(NO_BACKUPS);
            return false;
        }
        List<Path> available = backups.listBackups();
        if (available.isEmpty())
        {
            System.out.println("No backups yet.");
            return false;
        }
        for (int i = 0; i < available.size(); i++)
        {
            System.out.println((i + 1) + ". " + available.get(i).getFileName());
        }
        int pick = readInt("Restore which one? (0 = cancel): ");
        if (pick < 1 || pick > available.size())
        {
            System.out.println("Restore cancelled.");
            return false;
        }
        try
        {
            backups.restore(available.get(pick - 1));
            System.out.println("✅ Restored " + available.get(pick - 1).getFileName() + ". Start PayVault again to load it.");
            return true;
        }
        catch (IOException | DataAccessException e)
        {
            System.out.println("❌ Restore failed: " + e.getMessage() + " (your data was not changed)");
            return false;
        }
    }

    private void register()
    {
        String type = readLine("Account type (S = Savings, C = Current): ").toUpperCase();
        if (!type.equals("S") && !type.equals("C"))
        {
            System.out.println("❌ Type must be S or C.");
            return;
        }
        String name = readLine("Your name: ");
        BigDecimal opening = readAmount("Opening balance: ");
        String pin = readLine("Choose a 4-digit PIN: ");
        try
        {
            Account account = type.equals("S")
                    ? wallet.openSavingsAccount(name, opening, pin)
                    : wallet.openCurrentAccount(name, opening, pin);
            System.out.println("✅ Account created: " + account.getAccountNo());
        }
        catch (IllegalArgumentException | InvalidAmountException e)
        {
            System.out.println("❌ " + e.getMessage());
        }
    }

    private void login()
    {
        String accountNo = readLine("Account number: ").toUpperCase();
        String pin = readLine("PIN: ");
        try
        {
            Account account = auth.login(accountNo, pin);
            System.out.println("✅ Welcome, " + account.getHolderName() + "!");
            accountMenu(account);
        }
        catch (WalletException e)
        {
            System.out.println("❌ " + e.getMessage());
        }
    }

    private void accountMenu(Account account)
    {
        while (true)
        {
            System.out.println();
            System.out.println("[" + account.getAccountNo() + "] 1. Balance  2. Deposit  3. Withdraw  4. Transfer");
            System.out.println("        5. Last 5 transactions  6. Monthly statement  7. Change PIN  8. Logout");
            int choice = readInt("Choose: ");
            try
            {
                switch (choice)
                {
                    case 1 -> showBalance(account);
                    case 2 -> {
                        BigDecimal amount = readAmount("Amount to deposit: ");
                        wallet.deposit(account.getAccountNo(), amount, readOptional("Note (optional): "));
                        System.out.println("✅ Deposited. Balance: ₹" + account.getBalance());
                    }
                    case 3 -> {
                        wallet.withdraw(account.getAccountNo(), readAmount("Amount to withdraw: "));
                        System.out.println("✅ Withdrawn. Balance: ₹" + account.getBalance());
                    }
                    case 4 -> transfer(account);
                    case 5 -> printAll(account.getRecentTransaction(5));
                    case 6 -> showStatement(account);
                    case 7 -> {
                        wallet.changePin(account.getAccountNo(), readLine("Current PIN: "), readLine("New 4-digit PIN: "));
                    }
                    case 8 -> {
                        System.out.println("Logged out.");
                        return;
                    }
                    default -> System.out.println("Please choose 1 to 8.");
                }
            }
            catch (WalletException | InvalidAmountException | IllegalArgumentException e)
            {
                System.out.println("❌ " + e.getMessage());
                if (account.isLocked())
                {
                    System.out.println("You have been logged out.");
                    return;
                }
            }
        }
    }

    private void showBalance(Account account)
    {
        System.out.println("Balance: ₹" + account.getBalance() + " | Withdrawable: ₹" + account.withdrawableAmount());
    }

    private void transfer(Account account) throws WalletException
    {
        String to = readLine("Transfer to account: ").toUpperCase();
        Optional<Account> recipient = wallet.lookup(to);
        if (recipient.isEmpty())
        {
            System.out.println("❌ No account " + to);
            return;
        }
        BigDecimal amount = readAmount("Amount: ");
        String answer = readLine("Send ₹" + amount + " to " + recipient.get().getHolderName() + " (" + to + ")? (y/n): ");
        if (!answer.equalsIgnoreCase("y"))
        {
            System.out.println("Transfer cancelled.");
            return;
        }
        wallet.transfer(account.getAccountNo(), to, amount);
        System.out.println("✅ Sent. Balance: ₹" + account.getBalance());
    }

    private void showStatement(Account account)
    {
        Map<YearMonth, List<Transaction>> statement = StatementService.groupByMonth(account.getHistory());
        for (Map.Entry<YearMonth, List<Transaction>> entry : statement.entrySet())
        {
            System.out.println(entry.getKey() + ":");
            printAll(entry.getValue());
        }

        String answer = readLine("Export this month to a file? (y/n): ");
        if (answer.equalsIgnoreCase("y"))
        {
            try
            {
                Path file = StatementService.exportMonthlyStatement(account, YearMonth.now(), Path.of("exports"));
                System.out.println("✅ Statement saved to " + file);
            }
            catch (IOException e)
            {
                System.out.println("❌ Could not write the statement: " + e.getMessage());
            }
        }
    }

    private void printAll(List<Transaction> transactions)
    {
        if (transactions.isEmpty())
        {
            System.out.println("(no transactions)");
        }
        for (Transaction t : transactions)
        {
            System.out.println("  " + t);
        }
    }



    private String readLine(String prompt)
    {
        System.out.print(prompt);
        return in.nextLine().trim();
    }

    private String readOptional(String prompt)
    {
        String text = readLine(prompt);
        return text.isEmpty() ? null : text;
    }

    private int readInt(String prompt)
    {
        while (true)
        {
            try
            {
                return Integer.parseInt(readLine(prompt));
            }
            catch (NumberFormatException e)
            {
                System.out.println("Please enter a number.");
            }
        }
    }

    private BigDecimal readAmount(String prompt)
    {
        while (true)
        {
            try
            {
                return new BigDecimal(readLine(prompt));
            }
            catch (NumberFormatException e)
            {
                System.out.println("Please enter an amount like 500 or 99.50.");
            }
        }
    }
}