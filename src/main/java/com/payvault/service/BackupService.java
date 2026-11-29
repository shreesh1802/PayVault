package com.payvault.service;

import com.payvault.dao.FileAccountDAO;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Logger;

public class BackupService
{
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss");
    private static final Logger LOG = Logger.getLogger(BackupService.class.getName());

    private final Path dataFile;
    private final Path backupFolder;

    public BackupService(Path dataFile, Path backupFolder)
    {
        this.dataFile = dataFile;
        this.backupFolder = backupFolder;
    }



    public Path backup() throws IOException
    {
        File folder = backupFolder.toFile();
        if (!folder.exists())
        {
            folder.mkdirs();
        }

        String base = "wallet_" + LocalDateTime.now().format(STAMP);
        File target = new File(folder, base + ".dat");
        int copy = 2;
        while (target.exists())
        {
            target = new File(folder, base + "_" + copy + ".dat");
            copy++;
        }
        long bytes = copyWithResources(dataFile.toFile(), target);
        LOG.info("Backup " + target + " (" + bytes + " bytes)");

        copyWithResources(dataFile.toFile(), target);
        return target.toPath();
    }

    public void restore(Path backupFile) throws IOException
    {
        new FileAccountDAO(backupFile).loadAll();
        backup();
        copyWithResources(backupFile.toFile(), dataFile.toFile());
        LOG.warning("Restored " + dataFile + " from " + backupFile);
    }

    public List<Path> listBackups()
    {
        File[] files = backupFolder.toFile().listFiles();
        if (files == null)
        {
            return new ArrayList<>();
        }
        List<Path> backups = new ArrayList<>();
        for (File f : files)
        {
            if (f.isFile() && f.getName().endsWith(".dat"))
            {
                backups.add(f.toPath());
            }
        }
        backups.sort(Comparator.comparing(Path::toString).reversed());
        return backups;
    }



    public static long copyWithResources(File from, File to) throws IOException
    {
        long total = 0;
        try (InputStream in = new BufferedInputStream(new FileInputStream(from));
             OutputStream out = new BufferedOutputStream(new FileOutputStream(to)))
        {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1)
            {
                out.write(buffer, 0, count);
                total += count;
            }
        }
        return total;
    }

    public static long copyWithFinally(File from, File to) throws IOException
    {
        long total = 0;
        InputStream in = null;
        OutputStream out = null;
        try
        {
            in = new BufferedInputStream(new FileInputStream(from));
            out = new BufferedOutputStream(new FileOutputStream(to));
            byte[] buffer = new byte[4096];
            int count;
            while ((count = in.read(buffer)) != -1)
            {
                out.write(buffer, 0, count);
                total += count;
            }
        }
        finally
        {
            if (out != null)
            {
                out.close();
            }
            if (in != null)
            {
                in.close();
            }
        }
        return total;
    }
}