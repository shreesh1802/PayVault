package com.payvault.web;

import com.payvault.dao.AccountDAO;
import com.payvault.dao.FileAccountDAO;
import com.payvault.dao.JdbcAccountDAO;
import com.payvault.exception.DataAccessException;
import com.payvault.model.Account;
import com.payvault.model.Transaction;
import com.payvault.util.DBConnection;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * A small local web server for the PayVault presentation site.
 *
 * <ul>
 *   <li>serves the pages in the {@code site/} folder;</li>
 *   <li>{@code GET /api/snapshot}: the accounts and the latest transactions, read fresh from the
 *       same storage the apps use (MySQL if {@code db.properties} exists, otherwise {@code data/wallet.dat});</li>
 *   <li>{@code POST /api/launch?app=console|gui}: starts {@code Main} in a new terminal window,
 *       or the JavaFX app ({@code FxLauncher}).</li>
 * </ul>
 *
 * It listens on 127.0.0.1 only, and refuses launch requests coming from any other web page,
 * so a website on the internet cannot start programs on this computer.
 *
 * Run it from IntelliJ (the green arrow next to {@code main}), then open http://localhost:8080
 */
public class SiteServer
{
    private static final DateTimeFormatter ISO = DateTimeFormatter.ISO_LOCAL_DATE_TIME;
    private static final Map<String, String> TYPES = Map.of(
            "html", "text/html; charset=utf-8", "css", "text/css; charset=utf-8",
            "js", "text/javascript; charset=utf-8", "json", "application/json; charset=utf-8",
            "svg", "image/svg+xml", "png", "image/png", "jpg", "image/jpeg", "webp", "image/webp",
            "ico", "image/x-icon", "woff2", "font/woff2");

    private final int port;
    private final Path siteRoot;
    private final Path projectRoot;
    private final AccountDAO dao;
    private final String storage;
    private Process guiProcess;

    public SiteServer(int port, Path projectRoot)
    {
        this.port = port;
        this.projectRoot = projectRoot;
        this.siteRoot = projectRoot.resolve("site");
        boolean useDatabase = DBConnection.isConfigured();
        this.dao = useDatabase ? new JdbcAccountDAO() : new FileAccountDAO(projectRoot.resolve("data").resolve("wallet.dat"));
        this.storage = useDatabase ? "MySQL" : "file";
    }

    public static void main(String[] args) throws IOException
    {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 8080;
        Path root = Path.of("").toAbsolutePath();
        if (!Files.isDirectory(root.resolve("site")))
        {
            System.err.println("No site/ folder in " + root + ". Run SiteServer with the PayVault project folder as the working directory.");
            return;
        }
        new SiteServer(port, root).start();
    }

    public void start() throws IOException
    {
        HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), port), 0);
        server.createContext("/api/snapshot", this::snapshot);
        server.createContext("/api/launch", this::launch);
        server.createContext("/", this::staticFile);
        server.start();
        System.out.println("PayVault site running at http://localhost:" + port + "  (storage: " + storage + ")");
        System.out.println("Templates: /pixel.html  /ink.html  /storybook.html  /city.html");
    }

    // ---------------------------------------------------------------- GET /api/snapshot

    private void snapshot(HttpExchange ex) throws IOException
    {
        if (!"GET".equals(ex.getRequestMethod()))
        {
            send(ex, 405, "application/json", "{\"error\":\"GET only\"}");
            return;
        }
        List<Account> accounts;
        try
        {
            accounts = dao.loadAll();
        }
        catch (DataAccessException e)
        {
            send(ex, 503, "application/json", "{\"error\":" + str(e.getMessage()) + "}");
            return;
        }
        accounts.sort(Comparator.comparing(Account::getAccountNo));

        StringBuilder json = new StringBuilder("{\"live\":true,\"storage\":").append(str(storage))
                .append(",\"gui\":").append(guiProcess != null && guiProcess.isAlive())
                .append(",\"accounts\":[");
        List<String[]> recent = new ArrayList<>();      // {sortKey, json}
        for (int i = 0; i < accounts.size(); i++)
        {
            Account a = accounts.get(i);
            if (i > 0) json.append(',');
            json.append("{\"no\":").append(str(a.getAccountNo()))
                .append(",\"holder\":").append(str(a.getHolderName()))
                .append(",\"type\":").append(str(a.getClass().getSimpleName().replace("Account", "")))
                .append(",\"balance\":").append(money(a.getBalance()))
                .append(",\"withdrawable\":").append(money(a.withdrawableAmount()))
                .append(",\"frozen\":").append(a.isFrozen())
                .append(",\"locked\":").append(a.isLocked())
                .append(",\"transactions\":").append(a.getHistory().size())
                .append('}');
            for (Transaction t : a.getHistory())
            {
                String time = t.getTimeStamp().format(ISO);
                String tx = "{\"account\":" + str(a.getAccountNo()) + ",\"id\":" + t.getId()
                        + ",\"type\":" + str(t.getType().name()) + ",\"amount\":" + money(t.getAmount())
                        + ",\"credit\":" + t.getType().isCredit()
                        + ",\"counterparty\":" + str(t.getCounterparty()) + ",\"note\":" + str(t.getNote())
                        + ",\"time\":" + str(time) + "}";
                recent.add(new String[] {time + String.format("%012d", t.getId()), tx});
            }
        }
        recent.sort((x, y) -> y[0].compareTo(x[0]));      // newest first
        json.append("],\"transactions\":[");
        for (int i = 0; i < Math.min(40, recent.size()); i++)
        {
            if (i > 0) json.append(',');
            json.append(recent.get(i)[1]);
        }
        json.append("]}");
        send(ex, 200, "application/json", json.toString());
    }

    // ---------------------------------------------------------------- POST /api/launch?app=console|gui

    private void launch(HttpExchange ex) throws IOException
    {
        if (!"POST".equals(ex.getRequestMethod()))
        {
            send(ex, 405, "application/json", "{\"error\":\"POST only\"}");
            return;
        }
        String origin = ex.getRequestHeaders().getFirst("Origin");
        if (origin != null && !origin.equals("http://localhost:" + port) && !origin.equals("http://127.0.0.1:" + port))
        {
            send(ex, 403, "application/json", "{\"error\":\"Launch requests are only accepted from the PayVault site itself.\"}");
            return;
        }
        String query = ex.getRequestURI().getQuery() == null ? "" : ex.getRequestURI().getQuery();
        String app = query.contains("app=gui") ? "gui" : query.contains("app=console") ? "console" : null;
        boolean dry = query.contains("dry=1");
        if (app == null)
        {
            send(ex, 400, "application/json", "{\"error\":\"Use app=console or app=gui\"}");
            return;
        }

        String java = ProcessHandle.current().info().command().orElse("java");
        String classpath = classpath();
        List<String> command = new ArrayList<>();
        if (app.equals("console"))
        {
            // A new terminal window. The java command goes into a small .bat file, which avoids
            // cmd's quoting problems with long paths, and "pause" keeps the window open at the end.
            Path bat = projectRoot.resolve("target").resolve("payvault-console.bat");
            String script = "@echo off\r\ntitle PayVault Console\r\ncd /d \"" + projectRoot + "\"\r\n\""
                    + java + "\" -cp \"" + classpath + "\" com.payvault.Main\r\necho.\r\npause\r\n";
            if (!dry)
            {
                Files.createDirectories(bat.getParent());
                Files.writeString(bat, script);
            }
            command.addAll(List.of("cmd", "/c", "start", "PayVault Console", bat.toString()));
        }
        else
        {
            if (guiProcess != null && guiProcess.isAlive())
            {
                send(ex, 200, "application/json", "{\"started\":false,\"running\":true,\"message\":\"The JavaFX app is already open.\"}");
                return;
            }
            command.addAll(List.of(java, "-cp", classpath, "com.payvault.ui.fx.FxLauncher"));
        }
        if (dry)
        {
            send(ex, 200, "application/json", "{\"dry\":true,\"command\":" + str(String.join(" ", command)) + "}");
            return;
        }
        try
        {
            ProcessBuilder pb = new ProcessBuilder(command).directory(projectRoot.toFile());
            if (app.equals("gui"))
            {
                pb.inheritIO();                     // the lifecycle lines appear in this server's console
                guiProcess = pb.start();
            }
            else
            {
                pb.start();
            }
            System.out.println("Launched " + (app.equals("gui") ? "the JavaFX app" : "the console app"));
            send(ex, 200, "application/json", "{\"started\":true,\"app\":" + str(app) + "}");
        }
        catch (IOException e)
        {
            send(ex, 500, "application/json", "{\"error\":" + str("Could not start: " + e.getMessage()) + "}");
        }
    }

    /** The classpath of this server, so the apps start with exactly the same classes and libraries. */
    private static String classpath()
    {
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        if (loader instanceof URLClassLoader urls)          // e.g. when started with mvn exec:java
        {
            List<String> parts = new ArrayList<>();
            for (URL url : urls.getURLs())
            {
                try
                {
                    parts.add(new File(url.toURI()).getPath());
                }
                catch (Exception ignored)
                {
                    // not a file URL: skip it
                }
            }
            if (!parts.isEmpty())
            {
                return String.join(File.pathSeparator, parts);
            }
        }
        return System.getProperty("java.class.path");
    }

    // ---------------------------------------------------------------- static files

    private void staticFile(HttpExchange ex) throws IOException
    {
        String path = URI.create(ex.getRequestURI().getPath()).normalize().getPath();
        if (path.equals("/"))
        {
            path = "/index.html";
        }
        Path file = siteRoot.resolve(path.substring(1)).normalize();
        if (!file.startsWith(siteRoot) || !Files.isRegularFile(file))    // never serve files outside site/
        {
            send(ex, 404, "text/plain; charset=utf-8", "Not found");
            return;
        }
        String name = file.getFileName().toString();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.') + 1).toLowerCase() : "";
        byte[] body = Files.readAllBytes(file);
        ex.getResponseHeaders().set("Content-Type", TYPES.getOrDefault(ext, "application/octet-stream"));
        ex.getResponseHeaders().set("Cache-Control", "no-cache");
        ex.sendResponseHeaders(200, body.length);
        try (OutputStream out = ex.getResponseBody())
        {
            out.write(body);
        }
    }

    // ---------------------------------------------------------------- helpers

    private static void send(HttpExchange ex, int status, String type, String body) throws IOException
    {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", type.contains("charset") ? type : type + "; charset=utf-8");
        ex.getResponseHeaders().set("Cache-Control", "no-store");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = ex.getResponseBody())
        {
            out.write(bytes);
        }
    }

    private static String money(BigDecimal value)
    {
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** A JSON string literal, or null. */
    private static String str(String s)
    {
        if (s == null)
        {
            return "null";
        }
        StringBuilder b = new StringBuilder("\"");
        for (char c : s.toCharArray())
        {
            switch (c)
            {
                case '"' -> b.append("\\\"");
                case '\\' -> b.append("\\\\");
                case '\n' -> b.append("\\n");
                case '\r' -> b.append("\\r");
                case '\t' -> b.append("\\t");
                default -> {
                    if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                    else b.append(c);
                }
            }
        }
        return b.append('"').toString();
    }
}
