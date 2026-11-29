package com.payvault.util;

import com.payvault.exception.DataAccessException;

import java.io.FileReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Properties;

public final class DBConnection
{
    private static final Path CONFIG_FILE = Path.of("db.properties");
    private static Properties config;

    private DBConnection() {}

    public static boolean isConfigured()
    {
        return Files.exists(CONFIG_FILE);
    }

    public static Connection getConnection() throws SQLException
    {
        Properties p = config();
        return connect(p.getProperty("db.url"), p.getProperty("db.user"), p.getProperty("db.password"));
    }

    public static Connection getTestConnection() throws SQLException
    {
        Properties p = config();
        return connect(p.getProperty("db.test.url"), p.getProperty("db.user"), p.getProperty("db.password"));
    }

    public static boolean hasTestDatabase()
    {
        return isConfigured() && config().getProperty("db.test.url") != null;
    }

    public static Connection connect(String url, String user, String password) throws SQLException
    {
        return DriverManager.getConnection(url, user, password);
    }

    public static String url()
    {
        return config().getProperty("db.url");
    }

    private static Properties config()
    {
        if (config == null)
        {
            Properties p = new Properties();
            try (Reader reader = new FileReader(CONFIG_FILE.toFile()))
            {
                p.load(reader);
            }
            catch (IOException e)
            {
                throw new DataAccessException("Could not read " + CONFIG_FILE
                        + " (copy db.properties.example to db.properties and fill it in)", e);
            }
            config = p;
        }
        return config;
    }
}
