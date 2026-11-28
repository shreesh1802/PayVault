package com.payvault.exception;

public class AccountLockedException extends WalletException {
    public AccountLockedException(String accountNo)
    {
        super("Account " + accountNo + "  is locked after 3 wrong PINs. Contact the bank to unlock it.");
    }
}
