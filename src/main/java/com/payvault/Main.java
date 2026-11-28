package com.payvault;

import com.payvault.service.WalletService;
import com.payvault.ui.ConsoleApp;

import java.math.BigDecimal;

public class Main
{
    public static void main(String[] args)
    {
        WalletService wallet = new WalletService();
        wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");     // S001
        wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");   // C001
        new ConsoleApp(wallet).run();
    }
}