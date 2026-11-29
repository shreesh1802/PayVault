package com.payvault.util;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.FileHandler;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.logging.SimpleFormatter;

public final class LogConfig
{

    private static final Logger APP_LOGGER = Logger.getLogger("com.payvault");

    private LogConfig() {}

    public static void setup(Path logFolder, Level level) throws IOException
    {

        System.setProperty("java.util.logging.SimpleFormatter.format",
                "%1$tF %1$tT %4$-7s [%3$s] %5$s%6$s%n");

        File folder = logFolder.toFile();
        if (!folder.exists())
        {
            folder.mkdirs();
        }

        for (Handler old : APP_LOGGER.getHandlers())
        {
            APP_LOGGER.removeHandler(old);
            old.close();
        }

        APP_LOGGER.setLevel(level);
        APP_LOGGER.setUseParentHandlers(false);
        FileHandler walletLog = new FileHandler(logFolder.resolve("wallet.log").toString(), true);
        walletLog.setLevel(level);
        walletLog.setFormatter(new SimpleFormatter());
        APP_LOGGER.addHandler(walletLog);

        FileHandler securityLog = new FileHandler(logFolder.resolve("security.log").toString(), true);
        securityLog.setLevel(Level.INFO);
        securityLog.setFormatter(new SimpleFormatter());
        securityLog.setFilter(record -> record.getMessage().startsWith("SECURITY"));
        APP_LOGGER.addHandler(securityLog);
    }

    public static Logger appLogger()
    {
        return APP_LOGGER;
    }
}