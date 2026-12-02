/**
 * Declares the project as a named JavaFX module.
 *
 * <p>The "requires" clauses list the JDK/JavaFX modules this app depends on;
 * without them the modular compiler refuses to resolve the imports used by the
 * model, view, controller and utility classes.</p>
 */
module com.example.firstassigment {
    requires javafx.controls;   // Label, layouts, Slider and ScrollPane widgets
    requires javafx.media;      // AudioClip used by the generated sound effects
    requires java.prefs;        // java.util.prefs for My List and the demo session
    requires javafx.web;        // WebView/WebEngine that host the YouTube iframe
    requires jdk.httpserver;    // temporary loopback server that serves the embed page

    // The JavaFX launcher needs to reflectively reach the Application subclass.
    exports com.example.firstassigment;
}
