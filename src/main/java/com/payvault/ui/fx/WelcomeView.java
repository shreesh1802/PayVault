package com.payvault.ui.fx;

import com.payvault.model.Account;

import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

public class WelcomeView
{
    private final VBox root = new VBox(14);

    public WelcomeView(Account account, Runnable onLogout)
    {
        Label hello = new Label("Welcome, " + account.getHolderName() + "!");
        hello.setFont(Font.font("System", FontWeight.BOLD, 20));

        Label details = new Label(account.getClass().getSimpleName() + " " + account.getAccountNo());
        Label balance = new Label("Balance: ₹" + account.getBalance());
        balance.setFont(Font.font(16));

        Button logout = new Button("Log out");
        logout.setOnAction(new EventHandler<ActionEvent>()          // the same idea, as an anonymous class
        {
            @Override
            public void handle(ActionEvent event)
            {
                onLogout.run();
            }
        });

        root.setPadding(new Insets(24));
        root.setAlignment(Pos.CENTER);
        root.getChildren().addAll(hello, details, balance, logout);
    }

    public VBox getRoot()
    {
        return root;
    }
}