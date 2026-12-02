package com.example.firstassigment;

import com.example.firstassigment.controller.MovieStreamingController;
import javafx.application.Application;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.input.KeyCombination;
import javafx.stage.Screen;
import javafx.stage.Stage;
import com.example.firstassigment.util.SoundManager;

import java.io.IOException;

/**
 * JavaFX entry point: the one place where the layers are wired together.
 *
 * <p>It creates the controller (which internally builds the view and reads the
 * catalogue), asks it for a fully styled Scene, and configures the native
 * window. All button clicks and keyboard shortcuts are handled further down in
 * the controller/view; this class only deals with application lifecycle.</p>
 */
public class MediaPlayerApplication extends Application {
    /**
     * Called once by JavaFX on the FX application thread after launch.
     *
     * @param stage the primary native window supplied by JavaFX
     */
    @Override
    public void start(Stage stage) throws IOException {
        // Controller owns behaviour; the SoundManager generates all audio at runtime.
        MovieStreamingController controller = new MovieStreamingController(getHostServices(), new SoundManager());
        Scene scene = controller.createScene();

        stage.setTitle("VELVET | Cinema Club");
        stage.setScene(scene);
        stage.setResizable(true);
        // Escape is handled by the view instead: first it leaves full screen,
        // then a second press closes the player overlay.
        stage.setFullScreenExitKeyCombination(KeyCombination.NO_MATCH);

        // Fit the window inside the visible desktop instead of forcing a
        // 1440x960 frame onto smaller laptop screens (which pushed the page
        // off-screen and made the app look like it kept growing).
        Rectangle2D screen = Screen.getPrimary().getVisualBounds();
        double windowWidth = Math.min(1440, screen.getWidth() - 48);
        double windowHeight = Math.min(960, screen.getHeight() - 72);
        stage.setWidth(windowWidth);
        stage.setHeight(windowHeight);
        stage.setMinWidth(Math.min(960, windowWidth));
        stage.setMinHeight(Math.min(600, windowHeight));

        // Release HTTP server threads, animation timers and audio files on exit.
        stage.setOnHidden(event -> controller.close());
        stage.centerOnScreen();
        stage.show();
    }

    /** Allows the class to be launched directly from the command line as well. */
    public static void main(String[] args) {
        launch(args);
    }
}
