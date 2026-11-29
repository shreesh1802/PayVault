package com.payvault.dao;

import com.payvault.exception.DataAccessException;
import com.payvault.model.Account;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import java.util.logging.Level;
import java.util.logging.Logger;

public class FileAccountDAO implements AccountDAO
{
    private final Path file;
    private static final Logger LOG = Logger.getLogger(FileAccountDAO.class.getName());

    public FileAccountDAO(Path file)
    {
        this.file = file;
    }

    @Override
    @SuppressWarnings("unchecked")
    public List<Account> loadAll()
    {
        if (!Files.exists(file))
        {
            return new ArrayList<>();
        }
        try (ObjectInputStream in = new ObjectInputStream(
                new BufferedInputStream(new FileInputStream(file.toFile()))))
        {
            return (List<Account>) in.readObject();
        }
        catch (IOException | ClassNotFoundException e)
        {
            LOG.log(Level.SEVERE, "Could not load accounts from " + file, e);
            throw new DataAccessException("Could not load accounts from " + file, e);
        }
    }

    @Override
    public void saveAll(Collection<Account> accounts)
    {
        Path temp = file.resolveSibling(file.getFileName() + ".tmp");
        try
        {
            if (file.getParent() != null)
            {
                Files.createDirectories(file.getParent());
            }
            try (ObjectOutputStream out = new ObjectOutputStream(
                    new BufferedOutputStream(new FileOutputStream(temp.toFile()))))
            {
                out.writeObject(new ArrayList<>(accounts));
            }
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            LOG.fine("Saved " + accounts.size() + " account(s) to " + file);
        }
        catch (IOException e)
        {
            LOG.log(Level.SEVERE, "Could not save accounts to " + file, e);
            throw new DataAccessException("Could not save accounts to " + file, e);
        }
    }
}