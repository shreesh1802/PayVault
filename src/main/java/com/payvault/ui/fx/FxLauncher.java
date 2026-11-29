package com.payvault.ui.fx;

import javafx.application.Application;

public class FxLauncher
{
    public static void main(String[] args)
    {
        // A plain class with main() that starts the JavaFX app. Running PayVaultApp's own main directly from
        // the classpath fails with "JavaFX runtime components are missing"; going through this launcher avoids it.
        Application.launch(PayVaultApp.class, args);
    }
}