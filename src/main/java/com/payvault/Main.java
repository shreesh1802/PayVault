package com.payvault;

import com.payvault.dao.FileAccountDAO;
import com.payvault.exception.DataAccessException;
import com.payvault.service.BackupService;
import com.payvault.service.WalletService;
import com.payvault.ui.ConsoleApp;
import com.payvault.util.LogConfig;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.logging.Level;

public class Main
{
    public static void main(String[] args) throws IOException
    {
        LogConfig.setup(Path.of("logs"), Level.INFO);

        Path dataFile = Path.of("data", "wallet.dat");

        WalletService wallet;
        try
        {
            wallet = new WalletService(new FileAccountDAO(dataFile));
        }
        catch (DataAccessException e)
        {
            System.out.println("❌ " + e.getMessage() + " (" + e.getCause() + ")");
            System.out.println("The file was left untouched. Fix or remove it, then start again.");
            return;
        }

        if (wallet.accountCount() == 0)
        {
            wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
            wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
            System.out.println("First run: created demo accounts S001 and C001 in " + dataFile);
        }
        else
        {
            System.out.println("Loaded " + wallet.accountCount() + " account(s) from " + dataFile);
        }
        new ConsoleApp(wallet, new BackupService(dataFile, Path.of("backup"))).run();
    }
}