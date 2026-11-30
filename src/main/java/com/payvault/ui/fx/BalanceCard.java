package com.payvault.ui.fx;

import com.payvault.model.Account;

import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;

import java.math.RoundingMode;

public class BalanceCard
{
    private final StackPane root = new StackPane();

    public BalanceCard(Account account)
    {

        Rectangle card = new Rectangle(300, 130);
        card.setArcWidth(24);
        card.setArcHeight(24);
        card.setFill(Color.web("#2c3e50"));


        Label caption = new Label("Available balance");
        caption.setTextFill(Color.WHITE);
        caption.setFont(Font.font(13));

        Label amount = new Label("₹" + account.getBalance().setScale(2, RoundingMode.HALF_UP));
        amount.setTextFill(Color.WHITE);
        amount.setFont(Font.font("System", FontWeight.BOLD, 28));

        VBox text = new VBox(6, caption, amount);
        text.setAlignment(Pos.CENTER);


        root.getChildren().addAll(card, text);
        root.setAlignment(Pos.CENTER);
        root.setMaxSize(300, 130);
    }

    public StackPane getRoot()
    {
        return root;
    }
}
