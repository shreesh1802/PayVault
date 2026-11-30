package com.payvault.ui.fx;

import com.payvault.dao.AccountDAO;
import com.payvault.dao.FileAccountDAO;
import com.payvault.dao.JdbcAccountDAO;
import com.payvault.dao.JdbcAdminDAO;
import com.payvault.exception.DataAccessException;
import com.payvault.model.Account;
import com.payvault.service.AuthService;
import com.payvault.service.BackupService;
import com.payvault.service.WalletService;
import com.payvault.util.DBConnection;
import com.payvault.util.LogConfig;

import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.ChoiceDialog;
import javafx.stage.Stage;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.Logger;

public class PayVaultApp extends Application
{
    private static final Logger LOG = Logger.getLogger(PayVaultApp.class.getName());

    private WalletService wallet;           // created in init(), used by every screen
    private AuthService auth;
    private JdbcAdminDAO admin;             // MySQL only, else null
    private BackupService backups;          // file only, else null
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
        admin = useDatabase ? new JdbcAdminDAO() : null;
        backups = useDatabase ? null : new BackupService(dataFile, Path.of("backup"));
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
        // no UI here: the window is already closed

        if (backups != null && startupError == null)          // file storage: automatic backup
        {
            try
            {
                LOG.info("Automatic backup saved to " + backups.backup());
            }
            catch (IOException e)
            {
                LOG.warning("Automatic backup failed: " + e.getMessage());
            }
        }
        LOG.info("PayVault GUI closed");

        for (Handler handler : LogConfig.appLogger().getHandlers())
        {
            handler.close();                                   // flushes and releases the .lck files
        }
    }

    // ---------- switching screens ----------

    private Scene styled(Parent root, double width, double height)
    {
        return Styles.apply(new Scene(root, width, height));
    }

    void showLogin()
    {
        LoginView login = new LoginView(auth, storage, this::showDashboard, this::openAccount, this::showAdmin);
        stage.setScene(styled(login.getRoot(), 420, 340));
        stage.centerOnScreen();
    }

    void showDashboard(Account account)
    {
        DashboardView dashboard = new DashboardView(account, storage, wallet, auth, this::showLogin);
        stage.setScene(styled(dashboard.getRoot(), 820, 520));
        stage.centerOnScreen();
    }

    void showAdmin()
    {
        AdminView adminView = new AdminView(wallet, admin, backups, storage, this::showLogin);
        stage.setScene(styled(adminView.getRoot(), 820, 520));
        stage.centerOnScreen();
    }

    void openAccount()
    {
        ChoiceDialog<String> choice = new ChoiceDialog<>("Savings", "Savings", "Current");
        choice.initOwner(stage);
        choice.setTitle("Open an account");
        choice.setHeaderText("Which kind of account?");
        choice.setContentText("Account type:");
        Optional<String> type = choice.showAndWait();          // empty if cancelled
        type.ifPresent(t -> new RegisterDialog(stage, t, wallet).show());
    }

    WalletService getWallet()
    {
        return wallet;
    }
}
