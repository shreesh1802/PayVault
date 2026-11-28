package com.payvault.service;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.model.Account;

public class AuthService
{
    private final WalletService wallet;

    public AuthService(WalletService wallet)
    {
        this.wallet = wallet;
    }

    public Account login(String accountNo, String pin)
            throws AccountNotFoundException, AccountLockedException, IncorrectPinException
    {
        Account account = wallet.findAccount(accountNo);
        try
        {
            account.verifyPin(pin);
        }
        finally
        {
            wallet.save();
        }
        return account;
    }
}
