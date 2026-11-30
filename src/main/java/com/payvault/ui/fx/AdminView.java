package com.payvault.ui.fx;

import com.payvault.dao.JdbcAdminDAO;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.DataAccessException;
import com.payvault.exception.WalletException;
import com.payvault.model.Account;
import com.payvault.model.SavingsAccount;
import com.payvault.service.BackupService;
import com.payvault.service.WalletService;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.io.IOException;
import java.math.RoundingMode;
import java.util.Comparator;
import java.util.Optional;

/** The bank admin screen: every account, freeze / unfreeze / unlock, interest, report, backup. */
public class AdminView
{
    private final BorderPane root = new BorderPane();
    private final TableView<Account> table = new TableView<>();
    private final ObservableList<Account> rows = FXCollections.observableArrayList();
    private final Notification notification = new Notification();

    private final Button freezeButton = new Button("Freeze");
    private final Button unfreezeButton = new Button("Unfreeze");
    private final Button unlockButton = new Button("Unlock");

    private final WalletService wallet;
    private final JdbcAdminDAO admin;            // null with file storage
    private final BackupService backups;         // null with MySQL storage

    public AdminView(WalletService wallet, JdbcAdminDAO admin, BackupService backups, String storage, Runnable onBack)
    {
        this.wallet = wallet;
        this.admin = admin;
        this.backups = backups;

        // ---------- top ----------
        Label title = new Label("Bank admin · storage: " + storage);
        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);
        Button back = new Button("Back to login");
        back.setOnAction(e -> onBack.run());
        HBox top = new HBox(12, title, spacer, back);
        top.setPadding(new Insets(12));
        top.setAlignment(Pos.CENTER_LEFT);
        top.getStyleClass().add("top-bar");

        // ---------- center: the table + notification ----------
        buildTable();
        VBox.setVgrow(table, Priority.ALWAYS);
        VBox center = new VBox(10, table, notification.getNode());
        center.setPadding(new Insets(16));

        // ---------- right: actions ----------
        Button interestButton = new Button("Apply monthly interest");
        Button reportButton = new Button("Transaction report");
        Button backupButton = new Button("Back up now");

        freezeButton.setOnAction(e -> freeze());
        unfreezeButton.setOnAction(e -> unfreeze());
        unlockButton.setOnAction(e -> unlock());
        interestButton.setOnAction(e -> applyInterest());
        reportButton.setOnAction(e -> showReport());
        backupButton.setOnAction(e -> backUp());

        interestButton.setDisable(admin == null);        // MySQL only
        reportButton.setDisable(admin == null);
        backupButton.setDisable(backups == null);        // file only

        Label accountHeading = new Label("Selected account");
        accountHeading.getStyleClass().add("heading");
        Label bankHeading = new Label("Bank");
        bankHeading.getStyleClass().add("heading");

        VBox actions = new VBox(8, accountHeading, freezeButton, unfreezeButton, unlockButton,
                new Separator(), bankHeading, interestButton, reportButton, backupButton);
        actions.setPadding(new Insets(16, 12, 16, 12));
        actions.setPrefWidth(200);
        actions.getStyleClass().add("menu");
        for (Button b : new Button[] {freezeButton, unfreezeButton, unlockButton, interestButton, reportButton, backupButton})
        {
            b.setMaxWidth(Double.MAX_VALUE);
        }

        // selection listener: only the buttons that make sense for the selected row
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldAcc, newAcc) -> updateButtons());

        root.setTop(top);
        root.setCenter(center);
        root.setRight(actions);
        refresh();
    }

    private void buildTable()
    {
        TableColumn<Account, String> noCol = new TableColumn<>("Account");
        noCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().getAccountNo()));

        TableColumn<Account, String> holderCol = new TableColumn<>("Holder");
        holderCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().getHolderName()));

        TableColumn<Account, String> typeCol = new TableColumn<>("Type");
        typeCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(c.getValue().getClass().getSimpleName()));

        TableColumn<Account, String> balanceCol = new TableColumn<>("Balance");
        balanceCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(
                "₹" + c.getValue().getBalance().setScale(2, RoundingMode.HALF_UP)));

        TableColumn<Account, String> statusCol = new TableColumn<>("Status");
        statusCol.setCellValueFactory(c -> new ReadOnlyStringWrapper(statusOf(c.getValue())));

        table.getColumns().add(noCol);
        table.getColumns().add(holderCol);
        table.getColumns().add(typeCol);
        table.getColumns().add(balanceCol);
        table.getColumns().add(statusCol);
        table.setItems(rows);
        table.setPlaceholder(new Label("No accounts"));
        setFillWidth();
    }

    @SuppressWarnings("deprecation")
    private void setFillWidth()
    {
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);    // columns fill the width
    }

    private static String statusOf(Account a)
    {
        if (a.isLocked())
        {
            return "Locked";
        }
        return a.isFrozen() ? "Frozen" : "Active";
    }

    /** Reloads the rows (after any change) and keeps the same account selected. */
    private void refresh()
    {
        Account selected = table.getSelectionModel().getSelectedItem();
        String selectedNo = selected == null ? null : selected.getAccountNo();

        rows.setAll(wallet.getAllAccounts(Comparator.comparing(Account::getAccountNo)));
        table.refresh();

        if (selectedNo != null)
        {
            for (Account a : rows)
            {
                if (a.getAccountNo().equals(selectedNo))
                {
                    table.getSelectionModel().select(a);
                }
            }
        }
        updateButtons();
    }

    private void updateButtons()
    {
        Account a = table.getSelectionModel().getSelectedItem();
        freezeButton.setDisable(a == null || a.isFrozen());
        unfreezeButton.setDisable(a == null || !a.isFrozen());
        unlockButton.setDisable(a == null || !a.isLocked());
    }

    // ---------- account actions ----------

    private void freeze()
    {
        Account a = table.getSelectionModel().getSelectedItem();
        if (a == null)
        {
            return;
        }
        if (!confirm("Freeze account", "Freeze " + a.getAccountNo() + " (" + a.getHolderName() + ")?",
                "They won't be able to send or receive money."))
        {
            return;
        }
        try
        {
            wallet.freeze(a.getAccountNo());
            refresh();
            notification.show(a.getAccountNo() + " frozen ✓");
        }
        catch (AccountNotFoundException e)
        {
            error("Could not freeze", e.getMessage());
        }
    }

    private void unfreeze()
    {
        Account a = table.getSelectionModel().getSelectedItem();
        if (a == null)
        {
            return;
        }
        try
        {
            wallet.unfreeze(a.getAccountNo());
            refresh();
            notification.show(a.getAccountNo() + " unfrozen ✓");
        }
        catch (AccountNotFoundException e)
        {
            error("Could not unfreeze", e.getMessage());
        }
    }

    private void unlock()
    {
        Account a = table.getSelectionModel().getSelectedItem();
        if (a == null)
        {
            return;
        }
        try
        {
            wallet.unlock(a.getAccountNo());
            refresh();
            notification.show(a.getAccountNo() + " unlocked ✓");
        }
        catch (AccountNotFoundException e)
        {
            error("Could not unlock", e.getMessage());
        }
    }

    // ---------- bank actions ----------

    private void applyInterest()
    {
        if (!confirm("Monthly interest", "Apply this month's interest?",
                "Every savings account is credited by the stored procedure. This can only be done once a month."))
        {
            return;
        }
        try
        {
            int credited = admin.applyMonthlyInterest(SavingsAccount.ANNUAL_RATE);
            wallet.reload();                         // the database changed the balances: re-read them (D15)
            refresh();
            notification.show("Interest credited to " + credited + " account(s) ✓");
        }
        catch (WalletException | DataAccessException e)
        {
            error("Interest not applied", e.getMessage());
        }
    }

    private void showReport()
    {
        try
        {
            Alert report = new Alert(Alert.AlertType.INFORMATION);
            report.initOwner(root.getScene().getWindow());
            report.setTitle("Bank admin");
            report.setHeaderText("Transaction report");
            report.setContentText(String.join("\n", admin.transactionReport(5)));
            report.showAndWait();
        }
        catch (DataAccessException e)
        {
            error("Could not build the report", e.getMessage());
        }
    }

    private void backUp()
    {
        try
        {
            notification.show("Backup saved: " + backups.backup() + " ✓");
        }
        catch (IOException e)
        {
            error("Backup failed", e.getMessage());
        }
    }

    // ---------- alerts ----------

    private boolean confirm(String title, String header, String content)
    {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION);
        alert.initOwner(root.getScene().getWindow());
        alert.setTitle(title);
        alert.setHeaderText(header);
        alert.setContentText(content);
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.OK;
    }

    private void error(String header, String content)
    {
        Alert alert = new Alert(Alert.AlertType.ERROR);
        alert.initOwner(root.getScene().getWindow());
        alert.setTitle("Bank admin");
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    public BorderPane getRoot()
    {
        return root;
    }
}
