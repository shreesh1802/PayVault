package com.payvault.exception;

public class IncorrectPinException extends WalletException
{
    private final int attemptsLeft;

    public IncorrectPinException(String accountNo, int attemptsLeft)
    {
        super("Incorrect PIN for " + accountNo + ": " + attemptsLeft + " attempts(s) left.");
        this.attemptsLeft = attemptsLeft;
    }

    public int getAttemptsLeft()
    {
        return attemptsLeft;
    }
}
