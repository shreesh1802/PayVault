package com.payvault.ui.fx;

import com.payvault.model.Account;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;

import java.math.RoundingMode;

public class BalanceCard
{
    private final StackPane root = new StackPane();

    public BalanceCard(Account account)
    {
        Rectangle card = new Rectangle(300, 130);
        card.setArcWidth(24);
        card.setArcHeight(24);
        card.getStyleClass().add("card");                 // colour comes from styles.css

        Label caption = new Label("Available balance");
        caption.getStyleClass().add("card-caption");

        Label amount = new Label("₹" + account.getBalance().setScale(2, RoundingMode.HALF_UP));
        amount.getStyleClass().add("card-amount");

        VBox text = new VBox(6, caption, amount);
        text.setAlignment(Pos.CENTER);

        root.getChildren().addAll(card, text);            // added last = drawn on top
        root.setAlignment(Pos.CENTER);
        root.setMaxSize(300, 130);
    }

    public StackPane getRoot()
    {
        return root;
    }
}
