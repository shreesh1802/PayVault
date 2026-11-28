package com.payvault.service;

import com.payvault.model.Account;
import com.payvault.model.Transaction;

import java.io.BufferedWriter;
import java.io.FileWriter;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class StatementService
{
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final String LINE = "------------------------------------------------------------";

    public static Map<YearMonth, List<Transaction>> groupByMonth(List<Transaction> transactions)
    {
        Map<YearMonth, List<Transaction>> byMonth = new TreeMap<>();

        for (Transaction t : transactions)
        {
            YearMonth month = YearMonth.from(t.getTimeStamp());

            List<Transaction> monthList = byMonth.get(month);
            if (monthList == null)
            {
                monthList = new ArrayList<>();
                byMonth.put(month, monthList);
            }
            monthList.add(t);
        }
        return byMonth;
    }

    public static Path exportMonthlyStatement(Account account, YearMonth month, Path folder) throws IOException
    {
        List<Transaction> transactions = groupByMonth(account.getHistory()).getOrDefault(month, new ArrayList<>());

        Files.createDirectories(folder);
        Path file = folder.resolve(account.getAccountNo() + "-" + month + ".txt");

        BigDecimal moneyIn = BigDecimal.ZERO.setScale(2);
        BigDecimal moneyOut = BigDecimal.ZERO.setScale(2);

        try (BufferedWriter writer = new BufferedWriter(new FileWriter(file.toFile())))
        {
            writer.write("PayVault - Monthly statement");
            writer.newLine();
            writer.write("Account: " + account.getAccountNo() + " (" + account.getHolderName() + ")");
            writer.newLine();
            writer.write("Month:   " + month);
            writer.newLine();
            writer.write(LINE);
            writer.newLine();

            for (Transaction t : transactions)
            {
                String sign;
                if (t.getType().isCredit())
                {
                    sign = "+";
                    moneyIn = moneyIn.add(t.getAmount());
                }
                else
                {
                    sign = "-";
                    moneyOut = moneyOut.add(t.getAmount());
                }
                writer.write(String.format("#%-4d %s  %-12s %s%10s  %s",
                        t.getId(), t.getTimeStamp().format(DATE_TIME), t.getType(),
                        sign, t.getAmount().setScale(2), detailOf(t)));
                writer.newLine();
            }

            writer.write(LINE);
            writer.newLine();
            writer.write("Transactions: " + transactions.size());
            writer.newLine();
            writer.write("Money in:     " + moneyIn);
            writer.newLine();
            writer.write("Money out:    " + moneyOut);
            writer.newLine();
            writer.write("Balance now:  " + account.getBalance());
            writer.newLine();
        }
        return file;
    }

    private static String detailOf(Transaction t)
    {
        if (t.getCounterparty() != null)
        {
            return "[" + t.getCounterparty() + "]";
        }
        if (t.getNote() != null)
        {
            return t.getNote();
        }
        return "";
    }
}