package com.payvault.ui.fx;

import com.payvault.dao.AccountDAO;
import com.payvault.dao.FileAccountDAO;
import com.payvault.dao.JdbcAccountDAO;
import com.payvault.exception.DataAccessException;
import com.payvault.model.Account;
import com.payvault.service.AuthService;
import com.payvault.service.WalletService;
import com.payvault.util.DBConnection;
import com.payvault.util.LogConfig;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.stage.Stage;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PayVaultApp extends Application
{
    private static final Logger LOG = Logger.getLogger(PayVaultApp.class.getName());

    private WalletService wallet;           // created in init(), used by every screen
    private AuthService auth;
    private String storage;
    private String startupError;            // set if init() could not load the data
    private Stage stage;

    public PayVaultApp()
    {
        System.out.println("1. constructor  on thread: " + Thread.currentThread().getName());
    }

    // ---------- lifecycle ----------

    @Override
    public void init() throws IOException
    {
        System.out.println("2. init()       on thread: " + Thread.currentThread().getName());
        LogConfig.setup(Path.of("logs"), Level.INFO);

        Path dataFile = Path.of("data", "wallet.dat");
        boolean useDatabase = DBConnection.isConfigured();
        AccountDAO dao = useDatabase ? new JdbcAccountDAO() : new FileAccountDAO(dataFile);
        storage = useDatabase ? "MySQL" : "file";
        try
        {
            wallet = new WalletService(dao);
            if (wallet.accountCount() == 0)
            {
                wallet.openSavingsAccount("Aman", new BigDecimal("5000"), "1234");
                wallet.openCurrentAccount("Ritesh", new BigDecimal("2000"), "4321");
            }
            auth = new AuthService(wallet);
            LOG.info("PayVault GUI started with " + wallet.accountCount() + " account(s), storage: " + storage);
        }
        catch (DataAccessException e)
        {
            startupError = e.getMessage() + " (" + e.getCause() + ")";
        }
        // no UI code here: init() does not run on the JavaFX Application Thread
    }

    @Override
    public void start(Stage primaryStage)
    {
        System.out.println("3. start()      on thread: " + Thread.currentThread().getName());
        this.stage = primaryStage;
        stage.setTitle("PayVault");

        if (startupError != null)
        {
            Alert alert = new Alert(Alert.AlertType.ERROR, startupError);
            alert.setHeaderText("PayVault could not load its data");
            alert.showAndWait();
            Platform.exit();
            return;
        }
        showLogin();
        stage.show();
    }

    @Override
    public void stop()
    {
        System.out.println("4. stop()       on thread: " + Thread.currentThread().getName());
        LOG.info("PayVault GUI closed");
    }

    // ---------- switching screens ----------

    void showLogin()
    {
        LoginView login = new LoginView(auth, storage, this::showDashboard);
        stage.setScene(new Scene(login.getRoot(), 420, 300));
        stage.centerOnScreen();
    }

    void showDashboard(Account account)
    {
        DashboardView dashboard = new DashboardView(account, storage, wallet, auth, this::showLogin);
        stage.setScene(new Scene(dashboard.getRoot(), 820, 520));
        stage.centerOnScreen();
    }

    WalletService getWallet()
    {
        return wallet;
    }
}