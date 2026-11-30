package com.payvault.ui.fx;

import javafx.scene.Scene;
import javafx.scene.control.Label;

/** Small helpers so every scene uses styles.css and no view needs setStyle(...). */
final class Styles
{
    private static final String STYLESHEET = Styles.class.getResource("/styles.css").toExternalForm();

    private Styles() {}

    /** Adds styles.css to a scene. */
    static Scene apply(Scene scene)
    {
        scene.getStylesheets().add(STYLESHEET);
        return scene;
    }

    /** Gives a label exactly one of the tones "hint", "error" or "ok". */
    static void tone(Label label, String tone)
    {
        label.getStyleClass().removeAll("hint", "error", "ok");
        label.getStyleClass().add(tone);
    }
}
