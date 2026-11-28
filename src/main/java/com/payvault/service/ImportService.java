package com.payvault.service;

import com.payvault.exception.InvalidAmountException;
import com.payvault.model.Account;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public class ImportService
{
    private final WalletService wallet;

    public ImportService(WalletService wallet)
    {
        this.wallet = wallet;
    }

    public ImportResult importAccounts(Path csvFile) throws IOException
    {
        List<String> created = new ArrayList<>();
        List<String> errors = new ArrayList<>();

        try (BufferedReader reader = new BufferedReader(new FileReader(csvFile.toFile())))
        {
            String line;
            int lineNumber = 0;
            while ((line = reader.readLine()) != null)
            {
                lineNumber++;
                if (lineNumber == 1 || line.isBlank())
                {
                    continue;
                }
                try
                {
                    Account account = importLine(line);
                    created.add(account.getAccountNo() + " " + account.getHolderName());
                }
                catch (IllegalArgumentException | InvalidAmountException e)
                {
                    errors.add("Line " + lineNumber + ": " + e.getMessage());
                }
            }
        }
        return new ImportResult(created, errors);
    }

    private Account importLine(String line)
    {
        String[] parts = line.split(",", -1);                      // -1 keeps empty fields at the end
        if (parts.length != 4)
        {
            throw new IllegalArgumentException("Expected 4 values (type,name,openingBalance,pin) but found " + parts.length);
        }
        String type = parts[0].trim().toUpperCase();
        String name = parts[1].trim();
        String amountText = parts[2].trim();
        String pin = parts[3].trim();

        if (name.isEmpty())
        {
            throw new IllegalArgumentException("Name is missing");
        }
        BigDecimal opening;
        try
        {
            opening = new BigDecimal(amountText);
        }
        catch (NumberFormatException e)
        {
            throw new IllegalArgumentException("Not a number: " + amountText);
        }

        if (type.equals("S"))
        {
            return wallet.openSavingsAccount(name, opening, pin);
        }
        if (type.equals("C"))
        {
            return wallet.openCurrentAccount(name, opening, pin);
        }
        throw new IllegalArgumentException("Unknown account type '" + type + "' (use S or C)");
    }
}