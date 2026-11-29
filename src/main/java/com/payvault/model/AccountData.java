package com.payvault.model;

import java.math.BigDecimal;
import java.util.List;

public record AccountData(String accountNo, String holderName, BigDecimal balance, String pinHash,
                          boolean frozen, boolean locked, int failedPinAttempts, List<Transaction> history)
{
}