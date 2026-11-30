package com.payvault.ui.fx;

import com.payvault.model.Account;
import com.payvault.model.Transaction;
import com.payvault.service.AuthService;
import com.payvault.service.WalletService;

import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.RoundingMode;
import java.util.List;

public class DashboardView
{
    private final BorderPane root = new BorderPane();
    private final Label status = new Label();
    private final Account account;
    private final String defaultStatus;
    private final WalletService wallet;
    private final AuthService auth;
    private final Runnable onLogout;

    public DashboardView(Account account, String storage, WalletService wallet, AuthService auth, Runnable onLogout)
    {
        this.account = account;
        this.wallet = wallet;
        this.auth = auth;
        this.onLogout = onLogout;
        this.defaultStatus = "Storage: " + storage + " · logged in as " + account.getAccountNo();


        Label who = new Label(account.getHolderName() + " · "
                + account.getClass().getSimpleName() + " " + account.getAccountNo());
        who.setFont(Font.font("System", FontWeight.BOLD, 14));

        Region spacer = new Region();
        HBox.setHgrow(spacer, Priority.ALWAYS);

        Button logout = new Button("Log out");
        logout.setOnAction(new EventHandler<ActionEvent>()
        {
            @Override
            public void handle(ActionEvent event)
            {
                onLogout.run();
            }
        });

        HBox top = new HBox(12, who, spacer, logout);
        top.setPadding(new Insets(12));
        top.setAlignment(Pos.CENTER_LEFT);

        Button overviewButton = new Button("Overview");
        Button historyButton = new Button("History");
        overviewButton.setMaxWidth(Double.MAX_VALUE);
        historyButton.setMaxWidth(Double.MAX_VALUE);
        overviewButton.setOnAction(e -> showOverview());
        historyButton.setOnAction(e -> showHistory());

        Button transferButton = new Button("Transfer…");
        transferButton.setMaxWidth(Double.MAX_VALUE);
        transferButton.setOnAction(e -> openTransfer());

        VBox menu = new VBox(8, overviewButton, historyButton, transferButton);
        menu.setPadding(new Insets(12));
        menu.setPrefWidth(130);

        // ---------- bottom: status bar ----------
        status.setPadding(new Insets(6, 12, 6, 12));

        root.setTop(top);
        root.setLeft(menu);
        root.setBottom(status);
        showOverview();
    }

    private void showOverview()
    {
        Label withdrawable = new Label("Withdrawable now: ₹"
                + account.withdrawableAmount().setScale(2, RoundingMode.HALF_UP));

        Label heading = new Label("Recent activity");
        heading.setFont(Font.font("System", FontWeight.BOLD, 14));

        VBox page = new VBox(14, new BalanceCard(account).getRoot(), withdrawable, heading);
        page.setPadding(new Insets(20));

        List<Transaction> recent = account.getRecentTransaction(5);
        if (recent.isEmpty())
        {
            page.getChildren().add(new Label("No transactions yet."));
        }
        for (Transaction t : recent)
        {
            page.getChildren().add(new Label(t.toString()));
        }

        status.setText(defaultStatus);
        root.setCenter(page);
    }

    private void showHistory()
    {
        status.setText(defaultStatus);
        HistoryView history = new HistoryView(account, status::setText);   // a callback, not the dashboard
        root.setCenter(history.getRoot());
    }

    private void openTransfer()
    {
        TransferDialog dialog = new TransferDialog(root.getScene().getWindow(), account, wallet, auth,
                this::showOverview,          // after a transfer: rebuilt, so the new balance shows
                onLogout);                   // the PIN check locked the account: back to login
        dialog.show();
    }

    public BorderPane getRoot()
    {
        return root;
    }
}
