package com.payvault.ui.fx;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.AccountNotFoundException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.model.Account;
import com.payvault.service.AuthService;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;

import java.util.function.Consumer;

public class LoginView
{
    private final AuthService auth;
    private final Consumer<Account> onSuccess;      // what to do after a successful login

    private final GridPane root = new GridPane();
    private final TextField accountField = new TextField();
    private final PasswordField pinField = new PasswordField();
    private final Label message = new Label();

    public LoginView(AuthService auth, String storage, Consumer<Account> onSuccess,
                     Runnable onOpenAccount, Runnable onAdmin)
    {
        this.auth = auth;
        this.onSuccess = onSuccess;

        Label title = new Label("PayVault");
        title.getStyleClass().add("title");

        accountField.setPromptText("e.g. S001");
        pinField.setPromptText("4 digits");

        Button loginButton = new Button("Log in");
        loginButton.setDefaultButton(true);                 // Enter presses it
        loginButton.setMaxWidth(Double.MAX_VALUE);
        loginButton.setOnAction(event -> login());          // event handler as a lambda

        message.setWrapText(true);
        message.getStyleClass().add("error");               // red for errors (styles.css)

        Label storageInfo = new Label("Storage: " + storage);
        storageInfo.getStyleClass().add("hint");

        Hyperlink openAccount = new Hyperlink("Open an account…");
        openAccount.setOnAction(e -> onOpenAccount.run());
        Hyperlink bankAdmin = new Hyperlink("Bank admin");
        bankAdmin.setOnAction(e -> onAdmin.run());
        HBox links = new HBox(12, openAccount, bankAdmin);

        root.setPadding(new Insets(24));
        root.setHgap(10);
        root.setVgap(12);
        root.setAlignment(Pos.CENTER);

        //       node              col row colSpan rowSpan
        root.add(title,             0,  0,  2,      1);
        root.add(new Label("Account number"), 0, 1);
        root.add(accountField,      1,  1);
        root.add(new Label("PIN"),  0,  2);
        root.add(pinField,          1,  2);
        root.add(loginButton,       0,  3,  2,      1);
        root.add(message,           0,  4,  2,      1);
        root.add(storageInfo,       0,  5,  2,      1);
        root.add(links,             0,  6,  2,      1);
    }

    public GridPane getRoot()
    {
        return root;
    }

    private void login()
    {
        message.setText("");                                        // forget the previous attempt's message
        String accountNo = accountField.getText().trim().toUpperCase();
        String pin = pinField.getText();

        if (accountNo.isEmpty() || pin.isEmpty())                   // validation: empty fields
        {
            message.setText("Please enter your account number and PIN.");
            return;
        }
        try
        {
            Account account = auth.login(accountNo, pin);
            onSuccess.accept(account);                              // go to the next screen
        }
        catch (IncorrectPinException e)
        {
            message.setText("Incorrect PIN: " + e.getAttemptsLeft() + " attempt(s) left.");
            pinField.clear();
        }
        catch (AccountLockedException e)
        {
            message.setText(e.getMessage());
            pinField.clear();
        }
        catch (AccountNotFoundException e)
        {
            message.setText("No account " + accountNo + ".");
        }
    }
}