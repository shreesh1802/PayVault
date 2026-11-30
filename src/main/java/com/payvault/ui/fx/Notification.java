package com.payvault.ui.fx;

import javafx.animation.PauseTransition;
import javafx.scene.control.Label;
import javafx.util.Duration;

/** A short message that hides itself after 3 seconds (U13 slides 39–40). */
public class Notification
{
    private final Label label = new Label();
    private final PauseTransition timer = new PauseTransition(Duration.seconds(3));

    public Notification()
    {
        label.getStyleClass().add("notification");
        hide();
        timer.setOnFinished(e -> hide());        // runs on the JavaFX Application Thread
    }

    public void show(String text)
    {
        label.setText(text);
        label.setVisible(true);
        label.setManaged(true);
        timer.playFromStart();                   // a second show() restarts the 3 seconds
    }

    private void hide()
    {
        label.setVisible(false);
        label.setManaged(false);                 // takes no space while hidden
    }

    public Label getNode()
    {
        return label;
    }
}
