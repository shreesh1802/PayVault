package com.payvault.service;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.model.Account;

import java.util.logging.Logger;

public class AuthService
{
    private static final Logger LOG = Logger.getLogger(AuthService.class.getName());

    private final WalletService wallet;

    public AuthService(WalletService wallet)
    {
        this.wallet = wallet;
    }

    public Account login(String accountNo, String pin)
            throws AccountNotFoundException, AccountLockedException, IncorrectPinException
    {
        Account account;
        try
        {
            account = wallet.findAccount(accountNo);
        }
        catch (AccountNotFoundException e)
        {
            LOG.warning("SECURITY login attempt for unknown account " + accountNo);
            throw e;
        }

        boolean wasLocked = account.isLocked();             // to tell "just locked" from "already locked"
        try
        {
            account.verifyPin(pin);
            LOG.info("Login " + accountNo);
        }
        catch (IncorrectPinException e)
        {
            LOG.warning("SECURITY wrong PIN for " + accountNo + " (" + e.getAttemptsLeft() + " attempt(s) left)");
            throw e;
        }
        catch (AccountLockedException e)
        {
            if (wasLocked)
            {
                LOG.warning("SECURITY login refused for " + accountNo + ": account is locked");
            }
            else
            {
                LOG.severe("SECURITY account " + accountNo + " locked after 3 wrong PINs");
            }
            throw e;
        }
        finally
        {
            wallet.save();
        }
        return account;
    }
}