package com.example.firstassigment.controller;

import com.example.firstassigment.model.Movie;
import com.example.firstassigment.model.MovieCatalog;
import com.example.firstassigment.util.SoundManager;
import com.example.firstassigment.view.MovieStreamingView;
import com.sun.net.httpserver.HttpServer;
import javafx.animation.KeyFrame;
import javafx.animation.PauseTransition;
import javafx.animation.Timeline;
import javafx.application.HostServices;
import javafx.beans.value.ChangeListener;
import javafx.concurrent.Worker;
import javafx.scene.Scene;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * Mediates between the UI and the trailer playback engine (the "C" in MVC).
 *
 * <p>The view never talks to YouTube. It only reports user actions through
 * callbacks such as {@code onPlayerToggle}; this class translates those into
 * JavaScript calls on the embedded YouTube IFrame player.</p>
 *
 * <p>Trailers are never downloaded. Instead a tiny loopback {@link HttpServer}
 * serves a page that embeds the YouTube IFrame player API, and the page reports
 * its state back through {@code document.title}. The controller translates those
 * title messages into play/pause, progress, volume and error updates for the
 * view.</p>
 */
public final class MovieStreamingController {
    // The view is built from the catalogue immediately; it does not know this controller exists yet.
    private final MovieStreamingView view = new MovieStreamingView(MovieCatalog.categories(), this::playMovie);
    private final SoundManager soundManager;

    // Playback state: the WebEngine, its listeners and the timers that drive polling.
    private WebEngine activeEngine;
    private ChangeListener<String> titleListener;
    private ChangeListener<Worker.State> loadListener;
    private PauseTransition loadTimeout;
    private Timeline progressPoll;
    private HttpServer playerServer;
    private Movie currentMovie;
    private boolean trailerPlaying;

    /**
     * Wires every callback the view exposes to a behaviour in this class.
     *
     * @param hostServices JavaFX service used to open a trailer on youtube.com
     * @param soundManager shared generator/player for the interface blips
     */
    public MovieStreamingController(HostServices hostServices, SoundManager soundManager) {
        this.soundManager = soundManager;
        view.setOnPlayerToggle(this::togglePlayer);
        view.setOnPlayerClose(this::closePlayer);
        // Retry simply re-runs playMovie with the film that was already selected.
        view.setOnPlayerRetry(() -> {
            if (currentMovie != null) playMovie(currentMovie);
        });
        // "Watch on YouTube" hands the video id to the browser via HostServices.
        view.setOnOpenYouTube(() -> {
            if (currentMovie != null) {
                hostServices.showDocument("https://www.youtube.com/watch?v=" + currentMovie.youtubeId());
            }
        });
        view.setOnPlayerSeek(this::seekPlayer);
        view.setOnPlayerMute(this::toggleMute);
        view.setOnPlayerVolume(this::setVolume);
        view.setOnPlayerFullscreen(this::toggleFullscreen);
        // The header sound toggle flips the model flag and mirrors it in the view.
        view.setOnSoundToggle(() -> {
            view.setMuted(soundManager.toggleMuted());
            soundManager.play(SoundManager.Effect.CLICK);
        });
        view.setOnSoundEffect(soundManager::play);
        view.setOnSignIn(() -> soundManager.play(SoundManager.Effect.OPEN));
        view.setMuted(soundManager.isMuted());
    }

    /** Builds the scene for the stage and attaches the single shared stylesheet. */
    public Scene createScene() {
        String stylesheet = getClass().getResource("/com/example/firstassigment/MediaPlayer.css").toExternalForm();
        Scene scene = new Scene(view.getRoot(), 1440, 960);
        scene.getStylesheets().add(stylesheet);
        return scene;
    }

    /**
     * Opens the custom player and starts streaming the chosen film's trailer.
     *
     * <p>Steps: tear down any previous player, ask the view for a fresh WebView,
     * start the loopback server, install the title listeners that receive player
     * messages, then load the generated page. A 25-second timeout covers the
     * case where YouTube never calls back.</p>
     */
    private void playMovie(Movie movie) {
        closePlayer(); // release the previous server/timers before starting another trailer
        currentMovie = movie;
        soundManager.play(SoundManager.Effect.OPEN);
        WebView webView = view.openPlayer(movie);
        activeEngine = webView.getEngine();
        URI playerUri;
        try {
            playerUri = startPlayerServer(movie.youtubeId());
        } catch (IOException exception) {
            view.setPlayerLoading(false);
            view.setPlayerError("The local trailer player could not start: " + exception.getMessage());
            return;
        }
        trailerPlaying = false;
        view.setPlayerToggleText(false);

        // The HTML page writes document.title = "STREAM_..." to send messages
        // back to Java. Watching titleProperty is a simple cross-boundary channel.
        titleListener = (observable, oldTitle, newTitle) -> {
            if ("STREAM_READY".equals(newTitle)) {
                view.setPlayerLoading(false);
                view.setPlayerToggleEnabled(true);
                activeEngine.executeScript("window.streamPlayer.setVolume(80);");
                startProgressPolling();
                soundManager.play(SoundManager.Effect.LOAD);
                stopLoadTimeout();
            } else if (newTitle != null && newTitle.startsWith("STREAM_STATE:")) {
                updatePlaybackState(newTitle.substring("STREAM_STATE:".length()));
            } else if (newTitle != null && newTitle.startsWith("STREAM_ERROR:")) {
                view.setPlayerLoading(false);
                view.setPlayerError("YouTube could not play this trailer (error " + newTitle.substring("STREAM_ERROR:".length()) + "). Please try another film.");
                stopLoadTimeout();
            }
        };
        // A network-level load failure is different from a YouTube player error.
        loadListener = (observable, oldState, newState) -> {
            if (newState == Worker.State.FAILED) {
                view.setPlayerLoading(false);
                view.setPlayerError("The trailer could not be loaded. Check your internet connection and try again.");
                stopLoadTimeout();
            }
        };
        activeEngine.titleProperty().addListener(titleListener);
        activeEngine.getLoadWorker().stateProperty().addListener(loadListener);
        loadTimeout = new PauseTransition(Duration.seconds(25));
        loadTimeout.setOnFinished(event -> {
            view.setPlayerLoading(false);
            view.setPlayerError("This trailer is taking too long to load. Check your internet connection and try again.");
            loadTimeout = null;
        });
        loadTimeout.play();
        activeEngine.load(playerUri.toString());
    }

    /** Sends playVideo or pauseVideo to the iframe, based on the last known state. */
    private void togglePlayer() {
        if (activeEngine == null) return;
        String command = trailerPlaying ? "pauseVideo" : "playVideo";
        activeEngine.executeScript(
                "if (window.streamPlayer && window.streamPlayer.getPlayerState) {"
                        + "window.streamPlayer." + command + "();}"
        );
    }

    /** Jumps to a position in seconds; the boolean argument enables seeking. */
    private void seekPlayer(double seconds) {
        if (activeEngine != null) {
            activeEngine.executeScript("if(window.streamPlayer) window.streamPlayer.seekTo("
                    + Math.max(0, seconds) + ", true);");
        }
    }

    /** Flips YouTube's mute flag (independent of the header interface-sound toggle). */
    private void toggleMute() {
        if (activeEngine == null) return;
        activeEngine.executeScript("if(window.streamPlayer) {"
                + "if(window.streamPlayer.isMuted()) window.streamPlayer.unMute();"
                + "else window.streamPlayer.mute();}");
    }

    /** Sets trailer volume, clamped to the 0-100 range the IFrame API expects. */
    private void setVolume(double volume) {
        if (activeEngine != null) {
            activeEngine.executeScript("if(window.streamPlayer) window.streamPlayer.setVolume("
                    + Math.max(0, Math.min(100, volume)) + ");");
        }
    }

    /** Toggles the native Stage full-screen mode used by the player's FULL SCREEN control. */
    private void toggleFullscreen() {
        if (view.getRoot().getScene() != null
                && view.getRoot().getScene().getWindow() instanceof Stage stage) {
            stage.setFullScreen(!stage.isFullScreen());
        }
    }

    /** Starts a half-second timeline that continuously mirrors player state into the view. */
    private void startProgressPolling() {
        if (progressPoll != null) progressPoll.stop();
        progressPoll = new Timeline(new KeyFrame(Duration.millis(500), event -> refreshPlayerProgress()));
        progressPoll.setCycleCount(Timeline.INDEFINITE);
        progressPoll.play();
    }

    /**
     * Reads current time, duration, mute and volume from JavaScript in one call.
     * The values are joined with "|" to avoid four separate JS round-trips.
     */
    private void refreshPlayerProgress() {
        if (activeEngine == null) return;
        Object result = activeEngine.executeScript("""
                if (!window.streamPlayer || !window.streamPlayer.getDuration) {
                  '0|0|0|80';
                } else {
                  [window.streamPlayer.getCurrentTime(), window.streamPlayer.getDuration(),
                   window.streamPlayer.isMuted() ? 1 : 0, window.streamPlayer.getVolume()].join('|');
                }
                """);
        if (!(result instanceof String value)) return;
        String[] parts = value.split("\\|");
        if (parts.length != 4) return;
        double current = Double.parseDouble(parts[0]);
        double duration = Double.parseDouble(parts[1]);
        boolean muted = "1".equals(parts[2]);
        view.setPlayerProgress(current, duration);
        view.setPlayerVolume(Double.parseDouble(parts[3]), muted);
    }

    /**
     * Maps YouTube's numeric player states to the toggle label:
     * 1 = playing, -1/0/2/5 = stopped/paused/buffering/ended, 3 = loading.
     */
    private void updatePlaybackState(String value) {
        switch (value) {
            case "1" -> {
                trailerPlaying = true;
                view.setPlayerToggleText(true);
            }
            case "-1", "0", "2", "5" -> {
                trailerPlaying = false;
                view.setPlayerToggleText(false);
            }
            case "3" -> { }
            default -> view.setPlayerError("YouTube reported an unexpected trailer playback state.");
        }
    }

    /**
     * Full teardown: stop animations, shut the HTTP server, detach listeners,
     * blank the WebView and remove the overlay from the view.
     */
    private void closePlayer() {
        stopLoadTimeout();
        if (progressPoll != null) {
            progressPoll.stop();
            progressPoll = null;
        }
        if (playerServer != null) {
            playerServer.stop(0);
            playerServer = null;
        }
        if (activeEngine != null) {
            if (titleListener != null) activeEngine.titleProperty().removeListener(titleListener);
            if (loadListener != null) activeEngine.getLoadWorker().stateProperty().removeListener(loadListener);
            activeEngine.getLoadWorker().cancel();
            activeEngine.load("about:blank");
        }
        activeEngine = null;
        titleListener = null;
        loadListener = null;
        trailerPlaying = false;
        view.closePlayer();
    }

    /** Called when the window closes: release player resources and audio files. */
    public void close() {
        closePlayer();
        soundManager.close();
    }

    /** Cancels the pending "trailer took too long" timer, if one is running. */
    private void stopLoadTimeout() {
        if (loadTimeout != null) {
            loadTimeout.stop();
            loadTimeout = null;
        }
    }

    /**
     * Spins up a throw-away HTTP server on a random loopback port. YouTube only
     * accepts an embed request that comes from a real origin, so the iframe page
     * is served from {@code http://127.0.0.1:<port>} rather than a data URL.
     *
     * <p>The id is validated with a regex before being inserted into HTML, which
     * also prevents a malformed value from breaking the generated page.</p>
     */
    private URI startPlayerServer(String youtubeId) throws IOException {
        if (!youtubeId.matches("[A-Za-z0-9_-]{11}")) {
            throw new IllegalArgumentException("Invalid YouTube video ID.");
        }
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        int port = server.getAddress().getPort();
        String origin = "http://127.0.0.1:" + port;
        byte[] page = playerPage(youtubeId, origin).getBytes(StandardCharsets.UTF_8);
        // Serve exactly one page; reject non-GET requests and disable caching.
        server.createContext("/player.html", exchange -> {
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                exchange.close();
                return;
            }
            exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
            exchange.getResponseHeaders().set("Cache-Control", "no-store");
            exchange.getResponseHeaders().set("X-Content-Type-Options", "nosniff");
            exchange.sendResponseHeaders(200, page.length);
            exchange.getResponseBody().write(page);
            exchange.close();
        });
        server.start();
        playerServer = server;
        return URI.create(origin + "/player.html");
    }

    /**
     * Builds the HTML that loads YouTube's IFrame API with our custom player.
     *
     * <p>Native YouTube controls are switched off ({@code controls: 0}) because
     * the assignment requires our own label-based controls. The three event
     * callbacks write to {@code document.title}, which is the message channel
     * described in the class Javadoc.</p>
     */
    private static String playerPage(String youtubeId, String origin) {
        return """
                <!doctype html>
                <html>
                <head>
                  <meta charset="utf-8">
                  <meta name="viewport" content="width=device-width, initial-scale=1">
                  <style>
                    html, body, #player { width:100%%; height:100%%; margin:0; overflow:hidden; background:#080910; }
                  </style>
                </head>
                <body>
                  <div id="player"></div>
                  <script>
                    var streamPlayer;
                    function onYouTubeIframeAPIReady() {
                      streamPlayer = new YT.Player('player', {
                        videoId: '%s',
                        playerVars: { autoplay: 1, controls: 0, rel: 0, playsinline: 1, modestbranding: 1, origin: '%s' },
                        events: {
                          onReady: function(event) {
                            document.title = 'STREAM_READY';
                            event.target.playVideo();
                          },
                          onStateChange: function(event) {
                            document.title = 'STREAM_STATE:' + event.data;
                          },
                          onError: function(event) {
                            document.title = 'STREAM_ERROR:' + event.data;
                          }
                        }
                      });
                    }
                  </script>
                  <script src="https://www.youtube.com/iframe_api"></script>
                </body>
                </html>
                """.formatted(youtubeId, origin);
    }
}
