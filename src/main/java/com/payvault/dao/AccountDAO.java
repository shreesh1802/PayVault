package com.payvault.dao;

import com.payvault.model.Account;

import java.util.Collection;
import java.util.List;

public interface AccountDAO
{
    List<Account> loadAll();

    void saveAll(Collection<Account> accounts);
}