package com.example.firstassigment;

import javafx.application.Application;

/**
 * Small conventional entry point kept for IDEs and build tools that look for a
 * class literally named "Launcher". It does no work itself: JavaFX is started
 * through the real application class below.
 */
public class Launcher {
    /**
     * Hands control to the JavaFX runtime, which then calls
     * {@link MediaPlayerApplication#start(javafx.stage.Stage)}.
     */
    public static void main(String[] args) {
        Application.launch(MediaPlayerApplication.class, args);
    }
}
