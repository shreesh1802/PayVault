package com.payvault.ui.fx;

import com.payvault.exception.InvalidAmountException;
import com.payvault.model.Account;
import com.payvault.service.WalletService;

import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.stage.Modality;
import javafx.stage.Stage;
import javafx.stage.Window;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** The modal "open an account" form. The account type was already chosen in a ChoiceDialog. */
public class RegisterDialog
{
    private static final String NAME_FORMAT = "^[A-Za-z][A-Za-z .'-]{1,39}$";
    private static final String PIN_FORMAT = "\\d{4}";

    private final Stage stage = new Stage();
    private final TextField nameField = new TextField();
    private final TextField openingField = new TextField();
    private final PasswordField pinField = new PasswordField();
    private final PasswordField confirmField = new PasswordField();
    private final Label errors = new Label();

    private final String type;                   // "Savings" or "Current"
    private final WalletService wallet;

    public RegisterDialog(Window owner, String type, WalletService wallet)
    {
        this.type = type;
        this.wallet = wallet;

        stage.initOwner(owner);
        stage.initModality(Modality.APPLICATION_MODAL);
        stage.setTitle("Open a " + type + " account");
        stage.setResizable(false);

        openingField.setPromptText("0 or more");
        pinField.setPromptText("4 digits");
        errors.getStyleClass().add("error");
        errors.setWrapText(true);

        Button cancel = new Button("Cancel");
        cancel.setOnAction(e -> stage.close());
        Button create = new Button("Create");
        create.setDefaultButton(true);
        create.setOnAction(e -> create());
        HBox buttons = new HBox(10, cancel, create);
        buttons.setAlignment(Pos.CENTER_RIGHT);

        GridPane grid = new GridPane();
        grid.setPadding(new Insets(20));
        grid.setHgap(10);
        grid.setVgap(10);
        grid.add(new Label("Name"), 0, 0);
        grid.add(nameField, 1, 0);
        grid.add(new Label("Opening balance (₹)"), 0, 1);
        grid.add(openingField, 1, 1);
        grid.add(new Label("PIN"), 0, 2);
        grid.add(pinField, 1, 2);
        grid.add(new Label("Confirm PIN"), 0, 3);
        grid.add(confirmField, 1, 3);
        grid.add(errors, 0, 4, 2, 1);
        grid.add(buttons, 0, 5, 2, 1);

        stage.setScene(Styles.apply(new Scene(grid, 420, 330)));
    }

    public void show()
    {
        stage.showAndWait();
    }

    private void create()
    {
        String name = nameField.getText().trim();
        String openingText = openingField.getText().trim();
        String pin = pinField.getText();
        String confirm = confirmField.getText();

        // collect ALL the problems, then show them together
        List<String> problems = new ArrayList<>();

        if (name.isEmpty())                                                    // empty
        {
            problems.add("Enter your name");
        }
        else if (!name.matches(NAME_FORMAT))                                   // format
        {
            problems.add("Name: letters, spaces, . ' - (2–40 characters)");
        }

        BigDecimal opening = BigDecimal.ZERO;
        if (!openingText.isEmpty())
        {
            try
            {
                opening = new BigDecimal(openingText);                         // numeric
                if (opening.signum() < 0 || opening.stripTrailingZeros().scale() > 2)   // range
                {
                    problems.add("Opening balance: 0 or more, at most 2 decimals");
                }
            }
            catch (NumberFormatException e)
            {
                problems.add("Opening balance must be a number");
            }
        }

        if (!pin.matches(PIN_FORMAT))                                          // format
        {
            problems.add("PIN must be exactly 4 digits");
        }
        if (!pin.equals(confirm))
        {
            problems.add("The two PINs don't match");
        }

        if (!problems.isEmpty())
        {
            errors.setText(String.join("\n", problems));
            stage.sizeToScene();
            return;
        }

        try
        {
            Account account = type.equals("Savings")
                    ? wallet.openSavingsAccount(name, opening, pin)
                    : wallet.openCurrentAccount(name, opening, pin);

            Alert done = new Alert(Alert.AlertType.INFORMATION);
            done.initOwner(stage);
            done.setTitle("Open an account");
            done.setHeaderText("Account created");
            done.setContentText("Your account number is " + account.getAccountNo()
                    + ". Log in with it and your PIN.");
            done.showAndWait();
            stage.close();
        }
        catch (IllegalArgumentException | InvalidAmountException e)          // the service has the last word
        {
            errors.setText(e.getMessage());
        }
    }
}
