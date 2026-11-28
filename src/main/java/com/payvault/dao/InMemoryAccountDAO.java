package com.payvault.dao;

import com.payvault.model.Account;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

public class InMemoryAccountDAO implements AccountDAO{
    @Override
    public List<Account> loadAll()
    {
        return new ArrayList<>();
    }

    @Override
    public void saveAll(Collection<Account> accounts)
    {
        // nothing to do: this DAO keeps nothing between runs
    }
}