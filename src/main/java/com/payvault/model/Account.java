package com.payvault.model;

import com.payvault.exception.AccountFrozenException;
import com.payvault.exception.DailyLimitExceededException;
import com.payvault.exception.InsufficientBalanceException;
import com.payvault.util.Validator;

import java.io.Serializable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.*;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.util.PinHasher;

public abstract class Account implements Serializable{
    private static final long serialVersionUID = 1L;
    private final String accountNo;
    private final String holderName;
    private BigDecimal balance;
    private boolean frozen = false;
    public static final BigDecimal DAILY_TRANSFER_LIMIT = new BigDecimal("50000.00");
    private static final int MAX_PIN_ATTEMPTS = 3;
    private String pinHash;
    private int failedPinAttempts = 0;
    private boolean locked = false;



    private final List<Transaction> history = new ArrayList<>();


    public Account(String accountNo, String holderName) {
        this(accountNo, holderName, BigDecimal.ZERO);
    }

    protected Account(AccountData data)
    {
        this.accountNo = data.accountNo();
        this.holderName = data.holderName();
        this.balance = data.balance().setScale(2);
        this.pinHash = data.pinHash();
        this.frozen = data.frozen();
        this.locked = data.locked();
        this.failedPinAttempts = data.failedPinAttempts();
        this.history.addAll(data.history());
    }

    public Account(String accountNo, String holderName, BigDecimal openingBalance) {
        this.accountNo = accountNo;
        this.holderName = holderName;

        if (openingBalance.compareTo(BigDecimal.ZERO) != 0) {
            openingBalance = Validator.validateAmount(openingBalance);
        }

        this.balance = openingBalance.setScale(2);

        if (this.balance.compareTo(BigDecimal.ZERO) > 0) {
            recordTransaction(TransactionType.DEPOSIT, this.balance, "Opening Balance");
        }
    }

    public List<Transaction> getRecentTransaction(int n)
    {
        Deque<Transaction> recent= new ArrayDeque<>();

        for(Transaction t : history)
        {
            recent.addFirst(t);
            if(recent.size() > n)
            {
                recent.removeLast();
            }
        }
        return new ArrayList<>(recent);
    }

    public List<Transaction> getHistoryNewestFirst()
    {
        List<Transaction> sorted = new ArrayList<>(history);

        sorted.sort(new Comparator<Transaction>()
        {
            @Override
            public int compare(Transaction a, Transaction b)
            {
                return Long.compare(b.getId(), a.getId());
            }
        });
        return sorted;
    }

    public List<Transaction> getHistoryByAmount()
    {
        List<Transaction> amount = new ArrayList<>(history);

        amount.sort(Comparator.comparing(Transaction::getAmount).reversed().thenComparing(Transaction::getId));

        return amount;
    }

    public Set<String> getCounterParties()
    {
        HashSet<String> CounterParties = new HashSet<>();
        for (Transaction t : history)
        {
            if(t.getCounterparty() != null)
            {
                CounterParties.add(t.getCounterparty());
            }
        }
        return CounterParties;
    }

    @Override
    public boolean equals(Object o)
    {
        if (this == o)
        {
            return true;                     // the very same object
        }
        if (!(o instanceof Account))
        {
            return false;                    // null, or not an Account at all
        }
        Account other = (Account) o;
        return accountNo.equals(other.accountNo);
    }

    @Override
    public int hashCode()
    {
        return Objects.hash(accountNo);
    }



    public BigDecimal getTransferredToday()
    {
        BigDecimal total = BigDecimal.ZERO.setScale(2);
        LocalDate today = LocalDate.now();
        for(Transaction t : history)
        {
            boolean isTransferOut = t.getType() == TransactionType.TRANSFER_OUT;
            boolean isToday = t.getTimeStamp().toLocalDate().equals(today);
            if(isTransferOut && isToday)
            {
                total = total.add(t.getAmount());
            }
        }
        return total;
    }

    public void transferOut(BigDecimal amount, String toAccountNo) throws AccountFrozenException,DailyLimitExceededException, InsufficientBalanceException
    {
        amount = Validator.validateAmount(amount);

        checkNotFrozen();
        checkDailyLimit(amount);
        checkSufficientFunds(amount);

        balance = balance.subtract(amount);
        recordTransaction(TransactionType.TRANSFER_OUT, amount, null , toAccountNo);
    }


    public void transferIn(BigDecimal amount, String fromAccountNo) throws AccountFrozenException
    {
        amount = Validator.validateAmount(amount);

        checkNotFrozen();

        balance = balance.add(amount);
        recordTransaction(TransactionType.TRANSFER_IN, amount, null, fromAccountNo);
    }


    public void deposit(BigDecimal amount) throws AccountFrozenException
    {
        deposit(amount, null);
    }

    public void deposit(BigDecimal amount, String note) throws AccountFrozenException
    {
        amount = Validator.validateAmount(amount);

        checkNotFrozen();

        balance = balance.add(amount);
        recordTransaction(TransactionType.DEPOSIT, amount, note);
    }


    public void withdraw(BigDecimal amount) throws AccountFrozenException, InsufficientBalanceException
    {
        amount = Validator.validateAmount(amount);

        checkNotFrozen();
        checkSufficientFunds(amount);

        balance = balance.subtract(amount);
        recordTransaction(TransactionType.WITHDRAWAL, amount, null);
    }


    public abstract BigDecimal withdrawableAmount();

    private void recordTransaction(TransactionType type,BigDecimal amount, String note,String counterparty)
    {
        Transaction t = new Transaction.Builder().type(type).amount(amount).note(note).counterparty(counterparty).build();
        history.add(t);
    }

    private void recordTransaction(TransactionType type, BigDecimal amount, String note)
    {
        recordTransaction(type, amount, note, null);
    }

    private void checkNotFrozen() throws AccountFrozenException
    {
        if (frozen)
        {
            throw new AccountFrozenException(accountNo);
        }
    }

    private void checkSufficientFunds(BigDecimal amount) throws InsufficientBalanceException
    {
        BigDecimal available = withdrawableAmount();
        if (amount.compareTo(available) > 0)
        {
            throw new InsufficientBalanceException(accountNo, amount.subtract(available));
        }
    }

    private void checkDailyLimit(BigDecimal amount) throws DailyLimitExceededException
    {
        BigDecimal sentToday = getTransferredToday();
        if (sentToday.add(amount).compareTo(DAILY_TRANSFER_LIMIT) > 0)
        {
            throw new DailyLimitExceededException("Daily transfer limit ₹" + DAILY_TRANSFER_LIMIT
                    + " exceeded for " + accountNo + ": already sent ₹" + sentToday
                    + " today, tried ₹" + amount);
        }
    }



    public void setPin(String pin)
    {
        Validator.validatePin(pin);
        if (pinHash != null)
        {
            throw new IllegalStateException("PIN already set for " + accountNo + ": use changePin");
        }
        pinHash = PinHasher.hash(pin);
    }

    public void verifyPin(String pin) throws AccountLockedException, IncorrectPinException
    {
        if (locked)
        {
            throw new AccountLockedException(accountNo);
        }
        if (pinHash == null)
        {
            throw new IllegalStateException("No PIN set for " + accountNo);
        }
        if (PinHasher.hash(pin).equals(pinHash))
        {
            failedPinAttempts = 0;
            return;
        }
        failedPinAttempts++;
        if (failedPinAttempts >= MAX_PIN_ATTEMPTS)
        {
            locked = true;
            throw new AccountLockedException(accountNo);
        }
        throw new IncorrectPinException(accountNo, MAX_PIN_ATTEMPTS - failedPinAttempts);
    }

    public void changePin(String oldPin, String newPin) throws AccountLockedException, IncorrectPinException
    {
        Validator.validatePin(newPin);
        verifyPin(oldPin);
        if (oldPin.equals(newPin))
        {
            throw new IllegalArgumentException("The new PIN must be different from the old one");
        }
        pinHash = PinHasher.hash(newPin);
    }

    public boolean isLocked() { return locked; }

    public int getFailedPinAttempts() { return failedPinAttempts; }

    public void unlock()
    {
        locked = false;
        failedPinAttempts = 0;
    }

    public String getPinHash() { return pinHash; }


    public String getAccountNo() { return accountNo; }
    public String getHolderName() { return holderName; }
    public BigDecimal getBalance() { return balance; }
    public boolean isFrozen() { return frozen; }
    public void freeze() { frozen = true;}
    public void unfreeze() { frozen = false;}


    public List<Transaction> getHistory()
    {
        return Collections.unmodifiableList(history);
    }

    @Override
    public String toString()
    {
        return getClass().getSimpleName() + " " + accountNo + " | " + holderName + " | ₹" + balance.setScale(2, RoundingMode.HALF_UP);
    }
}