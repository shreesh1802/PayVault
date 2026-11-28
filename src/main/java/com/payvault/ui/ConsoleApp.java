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

public class ConsoleApp
{
    private final WalletService wallet;
    private final AuthService auth;
    private final Scanner in;

    public ConsoleApp(WalletService wallet)
    {
        this.wallet = wallet;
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
                System.out.println("1. Register   2. Login   3. Exit");
                int choice = readInt("Choose: ");
                switch (choice)
                {
                    case 1 -> register();
                    case 2 -> login();
                    case 3 -> running = false;
                    default -> System.out.println("Please choose 1, 2 or 3.");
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