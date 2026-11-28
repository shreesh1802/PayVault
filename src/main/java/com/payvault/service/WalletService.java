package com.payvault.service;

import com.payvault.dao.AccountDAO;
import com.payvault.dao.InMemoryAccountDAO;
import com.payvault.exception.*;
import com.payvault.model.Account;
import com.payvault.model.CurrentAccount;
import com.payvault.model.SavingsAccount;
import com.payvault.model.Transaction;
import com.payvault.util.Validator;

import java.math.BigDecimal;
import java.util.*;

public class WalletService
{
    private final Map<String, Account> accounts = new HashMap<>();
    private final AccountDAO dao;



    public WalletService()
    {
        this((AccountDAO) new InMemoryAccountDAO());
    }

    public WalletService(AccountDAO dao)
    {
        this.dao = dao;
        for (Account account : dao.loadAll())
        {
            accounts.put(account.getAccountNo(), account);
        }
        Transaction.continueIdsAfter(highestTransactionId());     // fixes E4
    }

    private long highestTransactionId()
    {
        long highest = 0;
        for (Account account : accounts.values())
        {
            for (Transaction t : account.getHistory())
            {
                highest = Math.max(highest, t.getId());
            }
        }
        return highest;
    }

    public void save()
    {
        dao.saveAll(accounts.values());
    }

    public int accountCount()
    {
        return accounts.size();
    }

    // ---------- accounts ----------

    public void addAccount(Account account)
    {
        String accountNo = account.getAccountNo();
        if (accounts.containsKey(accountNo))
        {
            throw new IllegalArgumentException("Account Already exists: " + accountNo);
        }
        accounts.put(accountNo, account);
        save();
    }

    public Optional<Account> lookup(String accountNo)
    {
        return Optional.ofNullable(accounts.get(accountNo));
    }

    public Account findAccount(String accountNo) throws AccountNotFoundException
    {
        return lookup(accountNo).orElseThrow(() -> new AccountNotFoundException(accountNo));
    }

    public List<Account> getAllAccounts(Comparator<Account> order)
    {
        List<Account> list = new ArrayList<>(accounts.values());
        list.sort(order);
        return list;
    }

    public int removeEmptyAccounts()
    {
        int removed = 0;
        Iterator<Account> it = accounts.values().iterator();
        while (it.hasNext())
        {
            Account account = it.next();
            boolean noMoney = account.getBalance().compareTo(BigDecimal.ZERO) == 0;
            boolean neverUsed = account.getHistory().isEmpty();
            if (noMoney && neverUsed)
            {
                it.remove();
                removed++;
            }
        }
        if (removed > 0)
        {
            save();
        }
        return removed;
    }

    public SavingsAccount openSavingsAccount(String holderName, BigDecimal openingBalance, String pin)
    {
        Validator.validatePin(pin);
        SavingsAccount account = new SavingsAccount(generateAccountNo("S"), holderName, openingBalance);
        account.setPin(pin);
        addAccount(account);                            // addAccount saves
        return account;
    }

    public CurrentAccount openCurrentAccount(String holderName, BigDecimal openingBalance, String pin)
    {
        Validator.validatePin(pin);
        CurrentAccount account = new CurrentAccount(generateAccountNo("C"), holderName, openingBalance);
        account.setPin(pin);
        addAccount(account);
        return account;
    }

    private String generateAccountNo(String prefix)
    {
        int number = 1;
        String candidate = prefix + String.format("%03d", number);
        while (accounts.containsKey(candidate))
        {
            number++;
            candidate = prefix + String.format("%03d", number);
        }
        return candidate;
    }



    public void deposit(String accountNo, BigDecimal amount, String note)
            throws AccountNotFoundException, AccountFrozenException
    {
        findAccount(accountNo).deposit(amount, note);
        save();
    }

    public void withdraw(String accountNo, BigDecimal amount)
            throws AccountNotFoundException, AccountFrozenException, InsufficientBalanceException
    {
        findAccount(accountNo).withdraw(amount);
        save();
    }

    public void transfer(String fromNo, String toNo, BigDecimal amount)
            throws AccountNotFoundException, InvalidTransferException, AccountFrozenException,
            DailyLimitExceededException, InsufficientBalanceException
    {
        amount = Validator.validateAmount(amount);

        Account from = findAccount(fromNo);
        Account to = findAccount(toNo);

        if (fromNo.equals(toNo))
        {
            throw new InvalidTransferException("Cannot transfer to the same account: " + fromNo);
        }
        if (to.isFrozen())
        {
            throw new AccountFrozenException(toNo);
        }

        from.transferOut(amount, toNo);
        to.transferIn(amount, fromNo);
        save();
    }

    // ---------- admin and security ----------

    public void freeze(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).freeze();
        save();
    }

    public void unfreeze(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).unfreeze();
        save();
    }

    public void unlock(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).unlock();
        save();
    }

    public void changePin(String accountNo, String oldPin, String newPin)
            throws AccountNotFoundException, AccountLockedException, IncorrectPinException
    {
        Account account = findAccount(accountNo);
        try
        {
            account.changePin(oldPin, newPin);
        }
        finally
        {
            save();
        }
    }
}