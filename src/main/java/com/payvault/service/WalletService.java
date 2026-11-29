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
import java.util.logging.Logger;

public class WalletService
{
    private static final Logger LOG = Logger.getLogger(WalletService.class.getName());

    private final Map<String, Account> accounts = new HashMap<>();
    private final AccountDAO dao;



    public WalletService()
    {
        this(new InMemoryAccountDAO());
    }

    public WalletService(AccountDAO dao)
    {
        this.dao = dao;
        reload();
    }

    public void reload()
    {
        accounts.clear();
        for (Account account : dao.loadAll())
        {
            accounts.put(account.getAccountNo(), account);
        }
        long highest = highestTransactionId();
        Transaction.continueIdsAfter(highest);
        LOG.fine("Loaded " + accounts.size() + " account(s); transaction ids continue after #" + highest);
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


    public void addAccount(Account account)
    {
        String accountNo = account.getAccountNo();
        if (accounts.containsKey(accountNo))
        {
            throw new IllegalArgumentException("Account Already exists: " + accountNo);
        }
        accounts.put(accountNo, account);
        save();
        LOG.info("Opened " + account.getClass().getSimpleName() + " " + accountNo + " for " + account.getHolderName()
                + " with " + account.getBalance());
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
            LOG.info("Removed " + removed + " empty account(s)");
        }
        return removed;
    }

    public SavingsAccount openSavingsAccount(String holderName, BigDecimal openingBalance, String pin)
    {
        Validator.validatePin(pin);
        SavingsAccount account = new SavingsAccount(generateAccountNo("S"), holderName, openingBalance);
        account.setPin(pin);
        addAccount(account);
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
        Account account = findAccount(accountNo);
        try
        {
            account.deposit(amount, note);
        }
        catch (AccountFrozenException e)
        {
            LOG.warning("SECURITY blocked deposit into frozen account " + accountNo);
            throw e;
        }
        save();
        LOG.info("Deposit " + amount.setScale(2) + " into " + accountNo + ", balance now " + account.getBalance());
    }

    public void withdraw(String accountNo, BigDecimal amount)
            throws AccountNotFoundException, AccountFrozenException, InsufficientBalanceException
    {
        Account account = findAccount(accountNo);
        try
        {
            account.withdraw(amount);
        }
        catch (AccountFrozenException e)
        {
            LOG.warning("SECURITY blocked withdrawal from frozen account " + accountNo);
            throw e;
        }
        save();
        LOG.info("Withdrawal " + amount.setScale(2) + " from " + accountNo + ", balance now " + account.getBalance());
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
        try
        {
            if (to.isFrozen())
            {
                throw new AccountFrozenException(toNo);
            }
            from.transferOut(amount, toNo);
        }
        catch (AccountFrozenException e)
        {
            LOG.warning("SECURITY blocked transfer " + fromNo + " -> " + toNo + ": " + e.getMessage());
            throw e;
        }
        to.transferIn(amount, fromNo);
        save();
        LOG.info("Transfer " + amount + " from " + fromNo + " to " + toNo);
    }



    public void freeze(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).freeze();
        save();
        LOG.info("SECURITY account " + accountNo + " frozen by the bank");
    }

    public void unfreeze(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).unfreeze();
        save();
        LOG.info("SECURITY account " + accountNo + " unfrozen by the bank");
    }

    public void unlock(String accountNo) throws AccountNotFoundException
    {
        findAccount(accountNo).unlock();
        save();
        LOG.info("SECURITY account " + accountNo + " unlocked by the bank");
    }

    public void changePin(String accountNo, String oldPin, String newPin)
            throws AccountNotFoundException, AccountLockedException, IncorrectPinException
    {
        Account account = findAccount(accountNo);
        try
        {
            account.changePin(oldPin, newPin);
            LOG.info("SECURITY PIN changed for " + accountNo);
        }
        catch (IncorrectPinException | AccountLockedException e)
        {
            LOG.warning("SECURITY PIN change refused for " + accountNo + ": " + e.getMessage());
            throw e;
        }
        finally
        {
            save();
        }
    }
}