package com.payvault.ui.fx;

import com.payvault.exception.AccountLockedException;
import com.payvault.exception.IncorrectPinException;
import com.payvault.exception.InvalidAmountException;
import com.payvault.exception.WalletException;
import com.payvault.model.Account;
import com.payvault.service.AuthService;
import com.payvault.service.WalletService;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Optional;

public class TransferDialog
{
    private static final BigDecimal LARGE_TRANSFER = new BigDecimal("10000");
    private static final String ACCOUNT_FORMAT = "^[SC]\\d{3}$";
    private static final String GREY = "-fx-text-fill: #7f8c8d;";
    private static final String RED = "-fx-text-fill: #c0392b;";
    private static final String GREEN = "-fx-text-fill: #27ae60;";

    private final Stage stage = new Stage();
    private final TextField toField = new TextField();
    private final TextField amountField = new TextField();
    private final Label recipientLabel = new Label();
    private final Label hintLabel = new Label();
    private final Button sendButton = new Button("Send");

    private final Account from;
    private final WalletService wallet;
    private final AuthService auth;
    private final Runnable onSuccess;
    private final Runnable onLocked;
    private final BigDecimal maxTransferable;

    public TransferDialog(Window owner, Account from, WalletService wallet, AuthService auth,
                          Runnable onSuccess, Runnable onLocked)
    {
        this.from = from;
        this.wallet = wallet;
        this.auth = auth;
        this.onSuccess = onSuccess;
        this.onLocked = onLocked;
        this.maxTransferable = computeMaxTransferable();

        // ---------- the secondary, modal stage ----------
        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("Transfer from " + from.getAccountNo());
        stage.setResizable(false);

        toField.setPromptText("e.g. C001");
        amountField.setPromptText("e.g. 500");
        recipientLabel.setStyle(GREY);
        hintLabel.setStyle(GREY);
        hintLabel.setText(maxText());

        Button cancelButton = new Button("Cancel");
        cancelButton.setOnAction(e -> stage.close());
        sendButton.setDefaultButton(true);
        sendButton.setDisable(true);
        sendButton.setOnAction(e -> send());

        HBox buttons = new HBox(10, cancelButton, sendButton);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        GridPane grid = new GridPane();
        grid.setPadding(new Insets(20));
        grid.setHgap(10);
        grid.setVgap(10);
        grid.add(new Label("To account"), 0, 0);
        grid.add(toField, 1, 0);
        grid.add(recipientLabel, 1, 1);
        grid.add(new Label("Amount (₹)"), 0, 2);
        grid.add(amountField, 1, 2);
        grid.add(hintLabel, 1, 3);
        grid.add(buttons, 0, 4, 2, 1);

        // ---------- live validation: two listeners ----------
        toField.textProperty().addListener((obs, oldText, newText) ->
        {
            showRecipient(newText);
            updateSendButton();
        });
        amountField.textProperty().addListener((obs, oldText, newText) ->
        {
            showAmountHint(newText);
            updateSendButton();
        });

        stage.setScene(new Scene(grid, 400, 260));
    }

    public void show()
    {
        stage.showAndWait();                     // waits here until the window is closed
    }

    // ---------- live feedback ----------

    private void showRecipient(String text)
    {
        if (text == null || text.isBlank())
        {
            recipientLabel.setText("");
            return;
        }
        String problem = recipientProblem(text);
        if (problem != null)
        {
            recipientLabel.setText(problem);
            recipientLabel.setStyle(RED);
        }
        else
        {
            Account to = wallet.lookup(normalise(text)).get();
            recipientLabel.setText("→ " + to.getHolderName() + " (" + to.getClass().getSimpleName() + ")");
            recipientLabel.setStyle(GREEN);
        }
    }

    private void showAmountHint(String text)
    {
        if (text == null || text.isBlank())
        {
            hintLabel.setText(maxText());
            hintLabel.setStyle(GREY);
            return;
        }
        String problem = amountProblem(text);
        hintLabel.setText(problem != null ? problem : maxText());
        hintLabel.setStyle(problem != null ? RED : GREY);
    }

    private void updateSendButton()
    {
        boolean valid = recipientProblem(toField.getText()) == null
                && amountProblem(amountField.getText()) == null;
        sendButton.setDisable(!valid);
    }

    // ---------- the four validation types ----------

    /** @return what's wrong with the account number, or null if it's fine */
    private String recipientProblem(String text)
    {
        if (text == null || text.isBlank())                                   // 1. empty
        {
            return "Enter the account to send to";
        }
        String accountNo = normalise(text);
        if (!accountNo.matches(ACCOUNT_FORMAT))                               // 4. format (regex)
        {
            return "Format: S or C followed by 3 digits";
        }
        if (accountNo.equals(from.getAccountNo()))
        {
            return "You can't transfer to your own account";
        }
        if (wallet.lookup(accountNo).isEmpty())
        {
            return "No account " + accountNo;
        }
        return null;
    }

    /** @return what's wrong with the amount, or null if it's fine */
    private String amountProblem(String text)
    {
        if (text == null || text.isBlank())                                   // 1. empty
        {
            return "Enter an amount";
        }
        BigDecimal amount;
        try
        {
            amount = new BigDecimal(text.trim());                             // 2. numeric
        }
        catch (NumberFormatException e)
        {
            return "Not a number";
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0)                           // 3. range
        {
            return "Must be more than ₹0";
        }
        if (amount.stripTrailingZeros().scale() > 2)
        {
            return "At most 2 decimal places";
        }
        if (amount.compareTo(maxTransferable) > 0)                            // 3. range
        {
            return maxText();
        }
        return null;
    }

    // ---------- sending ----------

    private void send()
    {
        // never trust the button state alone: validate again
        String problem = recipientProblem(toField.getText());
        if (problem == null)
        {
            problem = amountProblem(amountField.getText());
        }
        if (problem != null)
        {
            showAlert(Alert.AlertType.ERROR, "Invalid input", problem);
            return;
        }

        String toNo = normalise(toField.getText());
        Account to = wallet.lookup(toNo).get();
        BigDecimal amount = new BigDecimal(amountField.getText().trim()).setScale(2, RoundingMode.HALF_UP);

        // CONFIRMATION → Optional<ButtonType>
        Alert confirm = new Alert(Alert.AlertType.CONFIRMATION);
        confirm.initOwner(stage);
        confirm.setTitle("Confirm transfer");
        confirm.setHeaderText("Send ₹" + amount + " to " + to.getHolderName() + " (" + toNo + ")?");
        confirm.setContentText("Your balance after: ₹" + money(from.getBalance().subtract(amount)));
        Optional<ButtonType> answer = confirm.showAndWait();
        if (answer.isEmpty() || answer.get() != ButtonType.OK)
        {
            return;                                                           // cancelled: keep the dialog open
        }

        try
        {
            if (amount.compareTo(LARGE_TRANSFER) >= 0)
            {
                TextInputDialog pinDialog = new TextInputDialog();
                pinDialog.initOwner(stage);
                pinDialog.setTitle("Confirm your PIN");
                pinDialog.setHeaderText("Large transfer: enter your PIN again");
                pinDialog.setContentText("PIN:");
                Optional<String> pin = pinDialog.showAndWait();
                if (pin.isEmpty())
                {
                    return;                                                   // cancelled
                }
                auth.login(from.getAccountNo(), pin.get());                   // counted, locked and logged like a login
            }

            wallet.transfer(from.getAccountNo(), toNo, amount);

            showAlert(Alert.AlertType.INFORMATION, "Transfer complete",
                    "Sent ₹" + amount + " to " + toNo + ". New balance: ₹" + money(from.getBalance()));
            stage.close();
            onSuccess.run();
        }
        catch (IncorrectPinException e)
        {
            showAlert(Alert.AlertType.ERROR, "Wrong PIN", e.getMessage());
        }
        catch (AccountLockedException e)
        {
            showAlert(Alert.AlertType.ERROR, "Account locked", e.getMessage());
            stage.close();
            onLocked.run();
        }
        catch (WalletException e)                                             // insufficient, limit, frozen, not found, same account
        {
            showAlert(Alert.AlertType.ERROR, "Transfer refused", e.getMessage());
        }
        catch (InvalidAmountException e)
        {
            showAlert(Alert.AlertType.ERROR, "Invalid amount", e.getMessage());
        }
    }

    // ---------- helpers ----------

    private BigDecimal computeMaxTransferable()
    {
        BigDecimal leftToday = Account.DAILY_TRANSFER_LIMIT.subtract(from.getTransferredToday());
        BigDecimal max = from.withdrawableAmount().min(leftToday);
        return max.max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
    }

    private String maxText()
    {
        return "Max transferable: ₹" + maxTransferable;
    }

    private void showAlert(Alert.AlertType type, String header, String content)
    {
        Alert alert = new Alert(type);
        alert.initOwner(stage);
        alert.setTitle("Transfer");
        alert.setHeaderText(header);
        alert.setContentText(content);
        alert.showAndWait();
    }

    private static String normalise(String accountNo)
    {
        return accountNo.trim().toUpperCase();
    }

    private static BigDecimal money(BigDecimal value)
    {
        return value.setScale(2, RoundingMode.HALF_UP);
    }
}
