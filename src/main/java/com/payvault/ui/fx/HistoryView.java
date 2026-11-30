package com.payvault.ui.fx;

import com.payvault.model.Account;
import com.payvault.model.Transaction;

import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.cell.PropertyValueFactory;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.function.Consumer;

public class HistoryView
{
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

    private final VBox root = new VBox(10);
    private final TextField searchField = new TextField();
    private final TableView<Transaction> table = new TableView<>();

    private final List<Transaction> all;                                         // never modified
    private final ObservableList<Transaction> shown = FXCollections.observableArrayList();
    private final Consumer<String> onStatus;

    public HistoryView(Account account, Consumer<String> onStatus)
    {
        this.all = account.getHistoryNewestFirst();
        this.onStatus = onStatus;

        searchField.setPromptText("Search type, note or account…");
        buildTable();

        // Listener 1: an anonymous ChangeListener, so the three parameters are visible (U13 slide 19)
        searchField.textProperty().addListener(new ChangeListener<String>()
        {
            @Override
            public void changed(ObservableValue<? extends String> observable, String oldValue, String newValue)
            {
                filter(newValue);
            }
        });

        // Listener 2: a lambda on the selected row
        table.getSelectionModel().selectedItemProperty().addListener((obs, oldTx, newTx) ->
        {
            if (newTx != null)                       // null when the filter removes the selected row
            {
                onStatus.accept("Selected " + describe(newTx));
            }
        });

        VBox.setVgrow(table, Priority.ALWAYS);
        root.setPadding(new Insets(16));
        root.getChildren().addAll(searchField, table);

        filter("");                                  // show everything at the start
    }

    @SuppressWarnings("deprecation")
    private void buildTable()
    {
        TableColumn<Transaction, Long> idCol = new TableColumn<>("#");
        idCol.setCellValueFactory(new PropertyValueFactory<>("id"));

        TableColumn<Transaction, String> dateCol = new TableColumn<>("Date");
        dateCol.setCellValueFactory(cell ->
                new ReadOnlyStringWrapper(cell.getValue().getTimeStamp().format(DATE)));

        TableColumn<Transaction, Object> typeCol = new TableColumn<>("Type");
        typeCol.setCellValueFactory(new PropertyValueFactory<>("type"));

        TableColumn<Transaction, String> amountCol = new TableColumn<>("Amount");
        amountCol.setCellValueFactory(cell ->
        {
            Transaction t = cell.getValue();
            String sign = t.getType().isCredit() ? "+" : "-";
            return new ReadOnlyStringWrapper(sign + t.getAmount().setScale(2, RoundingMode.HALF_UP));
        });

        TableColumn<Transaction, String> accountCol = new TableColumn<>("Account");
        accountCol.setCellValueFactory(new PropertyValueFactory<>("counterparty"));

        TableColumn<Transaction, String> noteCol = new TableColumn<>("Note");
        noteCol.setCellValueFactory(new PropertyValueFactory<>("note"));

        table.getColumns().addAll(idCol, dateCol, typeCol, amountCol, accountCol, noteCol);
        table.setItems(shown);
        table.setPlaceholder(new Label("No matching transactions"));
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY);
    }

    private void filter(String text)
    {
        String query = text == null ? "" : text.trim().toLowerCase();

        shown.clear();
        for (Transaction t : all)
        {
            if (query.isEmpty() || matches(t, query))
            {
                shown.add(t);
            }
        }
        onStatus.accept("Showing " + shown.size() + " of " + all.size() + " transactions");
    }

    private boolean matches(Transaction t, String query)
    {
        return contains(t.getType().name(), query)
                || contains(t.getNote(), query)
                || contains(t.getCounterparty(), query)
                || contains(t.getAmount().toPlainString(), query);
    }

    private static boolean contains(String value, String query)
    {
        return value != null && value.toLowerCase().contains(query);
    }

    private static String describe(Transaction t)
    {
        StringBuilder sb = new StringBuilder("#" + t.getId() + " " + t.getType()
                + " ₹" + t.getAmount().setScale(2, RoundingMode.HALF_UP));
        if (t.getCounterparty() != null)
        {
            sb.append(" · ").append(t.getCounterparty());
        }
        if (t.getNote() != null && !t.getNote().isBlank())
        {
            sb.append(" · ").append(t.getNote());
        }
        return sb.toString();
    }

    public VBox getRoot()
    {
        return root;
    }
}
