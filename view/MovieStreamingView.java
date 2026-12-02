package com.example.firstassigment.view;

import com.example.firstassigment.model.Movie;
import com.example.firstassigment.model.MovieCategory;
import com.example.firstassigment.util.MovieListStore;
import com.example.firstassigment.util.SoundManager;
import com.example.firstassigment.util.UserSessionStore;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.PauseTransition;
import javafx.animation.ScaleTransition;
import javafx.animation.SequentialTransition;
import javafx.animation.Timeline;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.AccessibleRole;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Slider;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Circle;
import javafx.scene.web.WebView;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

/**
 * The entire Netflix-style user interface: header, hero carousel, Top 10 row,
 * genre rows, hover previews, My List overlay and the custom trailer player.
 *
 * <p>This class owns presentation only. It never talks to YouTube directly;
 * every interactive element reports back to the controller through the
 * {@code setOn...} callbacks so behaviour stays in {@code MovieStreamingController}.</p>
 *
 * <p><b>Guided tour of this class.</b> Reading top to bottom reveals the four
 * building blocks that every JavaFX view of this kind needs:</p>
 * <ol>
 *   <li><b>Configuration</b> - the {@code static final} constants below fix the
 *       layout metrics (card width, gap and how many cards fit in a row) and
 *       the timing values used by animations and input throttling. A constant
 *       declared here takes effect everywhere it is referenced.</li>
 *   <li><b>State</b> - the instance fields are grouped by feature: the scene
 *       graph skeleton, the catalogue/search model, the hero carousel, the
 *       trailer player, the global overlays, and finally the callback hooks
 *       through which the controller injects behaviour.</li>
 *   <li><b>Construction and event wiring</b> - the constructor builds the UI
 *       in stages (header, catalogue, scrolling wrapper, filters) and installs
 *       the keyboard/mouse/scroll filters that enforce the interaction rules.</li>
 *   <li><b>Feature methods</b> - each remaining method is a small, focused unit:
 *       builders ({@code build...}), mutators ({@code set...}, {@code show...},
 *       {@code hide...}), and helpers ({@code ...To...}, {@code format...},
 *       {@code clamp}, {@code within}). They are ordered roughly by first use,
 *       but every one can be studied independently.</li>
 * </ol>
 *
 * <p>Two recurring design decisions are worth calling out. First, no JavaFX
 * {@code Button} is ever instantiated - every clickable thing is a {@link Label}
 * upgraded with an accessible role by {@link #makeActionable}. Second, the
 * player is deliberately "headless": {@link #openPlayer} creates and returns a
 * bare {@link WebView}; the controller loads the trailer into it and calls back
 * into the {@code setPlayer...} methods to keep this UI in sync.</p>
 */
public final class MovieStreamingView {
    // ---------------------------------------------------------------------
    // Layout / timing constants.
    // These are the only shared "magic numbers". Keeping them together makes
    // it obvious which values control the look and which control the pacing
    // of animations and input throttling.
    // ---------------------------------------------------------------------
    /** Widest a poster card is allowed to grow, keeping rows readable on 4K screens. */
    private static final double MAX_CARD_WIDTH = 240;
    /** Horizontal space between two posters, also used when fitting five cards. */
    private static final double CARD_GAP = 14;
    /** Number of posters shown at once before the user scrolls a row (assignment rule). */
    private static final int VISIBLE_CARDS = 5;
    /** How long each featured film remains on screen before the carousel advances itself. */
    private static final Duration HERO_DISPLAY_DURATION = Duration.seconds(3);
    /** A hover blip only fires when the cursor itself moved, not when a row scrolls under it. */
    private static final long HOVER_MOVE_WINDOW_NANOS = 250_000_000L;
    /** Hover sounds stay quiet briefly after any scroll gesture. */
    private static final long QUIET_AFTER_SCROLL_NANOS = 300_000_000L;
    /** Up/Down arrows change trailer volume by this many percent per press. */
    private static final double VOLUME_STEP = 5;
    /** Left/Right arrows skip this many seconds through the trailer. */
    private static final double SEEK_STEP_SECONDS = 5;

    // --- Scene-graph skeleton ------------------------------------------------
    // root is the outer StackPane: shell holds the real UI, while overlays and
    // the hover-preview layer are stacked *above* it so they can cover the page.
    private final StackPane root = new StackPane();
    private final BorderPane shell = new BorderPane();
    private final VBox catalog = new VBox(30);

    // --- Search, persistence and catalogue model ----------------------------
    // The two stores are view-side caches of data the controller also uses;
    // allMovies is a flat index of every film, used by My List and search.
    private final TextField searchField = new TextField();
    private final MovieListStore movieListStore = new MovieListStore();
    private final UserSessionStore session = new UserSessionStore();
    private final List<MovieCategory> categories;
    private final List<Movie> allMovies = new ArrayList<>();
    private final Map<String, Node> categorySections = new LinkedHashMap<>();
    private final Map<String, Label> navigationLabels = new LinkedHashMap<>();
    private final List<CategoryRow> categoryRows = new ArrayList<>();
    private final Label noResults = new Label("No titles found. Try another search.");
    private final Consumer<Movie> onMovieSelected;

    // --- Catalogue / scroll state -------------------------------------------
    private ScrollPane mainScroll;
    private List<Movie> featuredMovies = List.of();

    // --- Hero carousel state -------------------------------------------------
    // Two ImageViews are kept and cross-faded: while one is visible the other
    // is being prepared with the next film's backdrop.
    private final List<ImageView> heroBackgrounds = new ArrayList<>();
    private final List<Label> heroDots = new ArrayList<>();
    private StackPane featuredCopy;
    private Label featuredKicker;
    private Label featuredTitle;
    private Label featuredSummary;
    private HBox featuredDetails;
    private Label featuredIndexLabel;
    private int featuredIndex;
    private int heroImageIndex;
    private Timeline heroTransition;
    private Timeline heroAutoAdvance;

    // --- Trailer player state ------------------------------------------------
    // Every player widget is nullable because the whole overlay is created on
    // demand and destroyed again by closePlayer(). syncingPlayerControls guards
    // against feedback loops when a slider is updated from the controller.
    private StackPane playerOverlay;
    private StackPane myListOverlay;
    private StackPane signInOverlay;
    private StackPane loadingOverlay;
    private Label playerToggle;
    private Label playerError;
    private Label playerTime;
    private Label playerMute;
    private Slider playerProgress;
    private Slider playerVolume;
    private boolean syncingPlayerControls;
    private boolean playerDurationKnown;
    private long lastMouseMoveNanos;
    private long lastScrollNanos;
    private VBox playerErrorPanel;
    private VBox playerControls;
    private PauseTransition playerControlsTimeout;

    // --- Global UI overlays and hover-preview state -------------------------
    private Label soundToggle;
    private Label myListLink;
    private Label profileChip;
    private StackPane hoverLayer;
    private PauseTransition previewOpen;
    private VBox moviePreview;
    private VBox pendingPreviewCard;
    private Movie pendingPreviewMovie;
    private Timeline loadingAnimation;

    // --- Controller callbacks ------------------------------------------------
    // No-op defaults mean a widget is safe to wire up even if the controller
    // never registers a handler; setOn... replaces a default with real logic.
    private Runnable onPlayerRetry = () -> {};
    private Runnable onOpenYouTube = () -> {};
    private Runnable onPlayerToggle = () -> {};
    private Runnable onPlayerClose = () -> {};
    private Runnable onPlayerMute = () -> {};
    private Runnable onPlayerFullscreen = () -> {};
    private DoubleConsumer onPlayerSeek = value -> {};
    private DoubleConsumer onPlayerVolume = value -> {};
    private Runnable onSoundToggle = () -> {};
    private Runnable onSignIn = () -> {};
    private Consumer<SoundManager.Effect> onSoundEffect = effect -> {};
    private boolean muted;

    /**
     * Builds the whole view and wires its input filters.
     *
     * <p>The construction is deliberately staged:</p>
     * <ol>
     *   <li>remember the injected model and callback, and flatten the categories
     *       into {@link #allMovies} for quick lookup;</li>
     *   <li>build the header and put it at the top of the {@link BorderPane};</li>
     *   <li>fill the {@link #catalog} column: hero, Top 10, one row per genre,
     *       then the (initially hidden) "no results" label;</li>
     *   <li>wrap the catalogue in the page {@link ScrollPane} and place it in
     *       the centre of the shell;</li>
     *   <li>add the transparent hover layer, then install listeners/filters and
     *       finally kick off the entrance animation and the hero timer.</li>
     * </ol>
     *
     * @param categories     the genre sections supplied by the controller; the
     *                       first three also provide the featured films
     * @param onMovieSelected callback fired whenever a poster is chosen
     */
    public MovieStreamingView(List<MovieCategory> categories, Consumer<Movie> onMovieSelected) {
        // Stage 1: keep references to the injected model and selection callback,
        // then flatten the genre lists into one index used by search/My List.
        this.categories = categories;
        this.onMovieSelected = onMovieSelected;
        categories.forEach(category -> allMovies.addAll(category.movies()));

        // Stage 2: the header is the top region of the BorderPane.
        shell.getStyleClass().add("app-shell");
        shell.setTop(buildHeader(categories));

        // Stage 3: assemble the vertically scrolling catalogue.
        catalog.getStyleClass().add("catalog");
        catalog.setPadding(new Insets(30, 52, 48, 52));
        // The first film of each of the three genres becomes a hero slide.
        featuredMovies = List.of(
                categories.get(0).movies().get(0),
                categories.get(1).movies().get(0),
                categories.get(2).movies().get(0)
        );
        catalog.getChildren().add(buildHero());
        // Top 10 is a presentational extra; it is registered like any other row
        // so search and arrow navigation treat it uniformly.
        CategoryRow topTen = buildTopTenRow();
        categoryRows.add(topTen);
        catalog.getChildren().add(topTen.section);

        for (MovieCategory category : categories) {
            CategoryRow row = buildCategoryRow(category);
            categoryRows.add(row);
            // The section map powers "jump to category" links from the header;
            // categoryRows is the parallel list used for resizing and search.
            categorySections.put(category.name(), row.section);
            catalog.getChildren().add(row.section);
        }

        // Hidden but still part of the column, so it can appear in place when a
        // search matches nothing. setManaged(false) removes it from layout.
        noResults.getStyleClass().add("no-results");
        noResults.setVisible(false);
        noResults.setManaged(false);
        catalog.getChildren().add(noResults);

        // Stage 4: one page-level vertical scroller; horizontal scrolling is
        // handled by each row's own ScrollPane further down.
        mainScroll = new ScrollPane(catalog);
        mainScroll.setFitToWidth(true);
        mainScroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        mainScroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        mainScroll.getStyleClass().add("main-scroll");
        shell.setCenter(mainScroll);
        root.getChildren().add(shell);
        // Stage 5: the hover preview floats in a transparent layer stacked over
        // everything. pickOnBounds(false) means empty parts of the layer do not
        // swallow clicks meant for the catalogue underneath.
        hoverLayer = new StackPane();
        hoverLayer.setPickOnBounds(false);
        hoverLayer.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
        StackPane.setAlignment(hoverLayer, Pos.TOP_LEFT);
        root.getChildren().add(hoverLayer);
        // A short pause gives the cursor time to settle on a card before the
        // preview pops up; showMoviePreview is the delayed action.
        previewOpen = new PauseTransition(Duration.millis(300));
        previewOpen.setOnFinished(event -> showMoviePreview());
        // Page scrolling changes which nav link is highlighted and invalidates
        // any open preview. Recording the time also suppresses hover sounds.
        mainScroll.vvalueProperty().addListener((observable, oldValue, newValue) -> {
            lastScrollNanos = System.nanoTime();
            updateNavigationSelection();
            hideMoviePreview();
        });

        // Global keyboard shortcuts. The if/else chain is an explicit priority
        // order: Escape is handled innermost-first (full screen, then player,
        // then overlays, then preview) and only one branch may consume a key.
        root.addEventFilter(javafx.scene.input.KeyEvent.KEY_PRESSED, event -> {
            // Escape #1: leave full screen first, so the player stays open.
            if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE && isFullscreen()) {
                onPlayerFullscreen.run();
                event.consume();
            // Escape #2: close the trailer overlay via the controller, which
            // also tells the WebView to stop playback.
            } else if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE && playerOverlay != null) {
                onPlayerClose.run();
                event.consume();
            // Escape #3-#5: dismiss the local panels, innermost first.
            } else if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE && myListOverlay != null) {
                hideMyList();
                event.consume();
            } else if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE && signInOverlay != null) {
                hideSignIn();
                event.consume();
            } else if (event.getCode() == javafx.scene.input.KeyCode.ESCAPE && moviePreview != null) {
                hideMoviePreview();
                event.consume();
            // Space toggles play/pause, but not while a slider or text field has
            // focus (those controls need Space for their own behaviour).
            } else if (event.getCode() == javafx.scene.input.KeyCode.SPACE && playerOverlay != null
                    && !(event.getTarget() instanceof Slider)
                    && !(event.getTarget() instanceof TextField)) {
                onPlayerToggle.run();
                event.consume();
            // M mutes/unmutes; any TextInputControl keeps M for typing.
            } else if (event.getCode() == javafx.scene.input.KeyCode.M && playerOverlay != null
                    && !(event.getTarget() instanceof javafx.scene.control.TextInputControl)) {
                onPlayerMute.run();
                event.consume();
            // Arrow keys are only trailer shortcuts when no text control is
            // focused; they go through the slider helpers so slider listeners
            // and sound/seek logic stay in one place.
            } else if (playerOverlay != null
                    && !(event.getTarget() instanceof javafx.scene.control.TextInputControl)) {
                switch (event.getCode()) {
                    case UP -> {
                        nudgeVolume(VOLUME_STEP);
                        event.consume();
                    }
                    case DOWN -> {
                        nudgeVolume(-VOLUME_STEP);
                        event.consume();
                    }
                    case RIGHT -> {
                        nudgeTime(SEEK_STEP_SECONDS);
                        event.consume();
                    }
                    case LEFT -> {
                        nudgeTime(-SEEK_STEP_SECONDS);
                        event.consume();
                    }
                    default -> { }
                }
            // "/" is the classic "focus the search box" shortcut, available
            // only outside the player and outside an already-focused field.
            } else if (event.getText().equals("/") && playerOverlay == null
                    && !(event.getTarget() instanceof TextField)) {
                searchField.requestFocus();
                event.consume();
            }
        });
        // Mouse movement has two jobs: keep the player toolbar visible, and
        // switch an open quick-look preview to the card now under the cursor.
        root.addEventFilter(MouseEvent.MOUSE_MOVED, event -> {
            lastMouseMoveNanos = System.nanoTime();
            revealPlayerControls();
            if (moviePreview != null) {
                MovieCard hovered = cardAt(event.getSceneX(), event.getSceneY());
                // Re-schedule only when the cursor reached a *different* card;
                // otherwise moving inside the preview would retrigger it.
                if (hovered != null && hovered.container != pendingPreviewCard) {
                    hideMoviePreview();
                    scheduleMoviePreview(hovered.movie, hovered.container);
                }
            }
        });
        // Any wheel/touchpad gesture starts the quiet period that prevents
        // accidental hover sounds from cards sliding beneath a still cursor.
        root.addEventFilter(ScrollEvent.SCROLL, event -> lastScrollNanos = System.nanoTime());
        // A click outside both the preview and its originating card dismisses
        // the preview; clicks inside must be allowed to reach its buttons.
        root.addEventFilter(MouseEvent.MOUSE_PRESSED, event -> {
            revealPlayerControls();
            if (moviePreview != null && !within(moviePreview, event.getTarget())
                    && !within(pendingPreviewCard, event.getTarget())) {
                hideMoviePreview();
            }
        });
        // Three listeners that keep derived state in sync: search text, row
        // sizing after a window resize, and the active nav link after a resize.
        searchField.textProperty().addListener((observable, oldValue, newValue) -> filterMovies(newValue));
        catalog.widthProperty().addListener((observable, oldValue, newValue) -> resizeRows(newValue.doubleValue()));
        catalog.heightProperty().addListener((observable, oldValue, newValue) -> updateNavigationSelection());
        // Final flourish: stagger the rows in, then start the carousel clock.
        animateCatalogIn();
        restartHeroAutoAdvance();
    }

    /**
     * Staggers a short fade-and-rise on every row so the catalogue feels alive on launch.
     *
     * <p>Each visible row gets its own {@link Timeline} with an increasing
     * start delay: the first frame pins it at opacity 0 / 18px down, the second
     * frame eases it to its final position. Invisible rows (e.g. the "no
     * results" label) are skipped so they do not animate into view.</p>
     */
    private void animateCatalogIn() {
        int delay = 60;
        for (Node child : catalog.getChildren()) {
            if (!child.isVisible()) continue;
            child.setOpacity(0);
            child.setTranslateY(18);
            Timeline reveal = new Timeline(
                    new KeyFrame(Duration.millis(delay),
                            new KeyValue(child.opacityProperty(), 0),
                            new KeyValue(child.translateYProperty(), 18)),
                    new KeyFrame(Duration.millis(delay + 420),
                            // EASE_OUT makes the rows settle softly instead of
                            // stopping abruptly at the end of the 420ms tween.
                            new KeyValue(child.opacityProperty(), 1, Interpolator.EASE_OUT),
                            new KeyValue(child.translateYProperty(), 0, Interpolator.EASE_OUT))
            );
            reveal.play();
            delay += 70; // next row starts 70ms later: the stagger
        }
    }

    /** Returns the outer node the controller should add to the scene graph. */
    public StackPane getRoot() {
        return root;
    }

    /** Registers the controller action for the play/pause button and Space key. */
    public void setOnPlayerToggle(Runnable action) {
        onPlayerToggle = action;
    }

    /** Registers the controller action that closes and stops the trailer. */
    public void setOnPlayerClose(Runnable action) {
        onPlayerClose = action;
    }

    /** Registers the controller action used by the RETRY button after an error. */
    public void setOnPlayerRetry(Runnable action) {
        onPlayerRetry = action;
    }

    /** Registers the controller action that opens the trailer on YouTube. */
    public void setOnOpenYouTube(Runnable action) {
        onOpenYouTube = action;
    }

    /** Registers the controller action receiving a new playback position in seconds. */
    public void setOnPlayerSeek(DoubleConsumer action) {
        onPlayerSeek = action;
    }

    /** Registers the controller action that toggles trailer mute. */
    public void setOnPlayerMute(Runnable action) {
        onPlayerMute = action;
    }

    /** Registers the controller action receiving a new volume from the slider. */
    public void setOnPlayerVolume(DoubleConsumer action) {
        onPlayerVolume = action;
    }

    /** Registers the controller action that toggles full-screen mode. */
    public void setOnPlayerFullscreen(Runnable action) {
        onPlayerFullscreen = action;
    }

    /** Registers the controller action that toggles all UI sound effects. */
    public void setOnSoundToggle(Runnable action) {
        onSoundToggle = action;
    }

    /** Registers the controller action run after a successful demo sign-in. */
    public void setOnSignIn(Runnable action) {
        onSignIn = action;
    }

    /** Registers the controller action that plays a named UI sound effect. */
    public void setOnSoundEffect(Consumer<SoundManager.Effect> action) {
        onSoundEffect = action;
    }

    /**
     * Reflects the global sound preference in the header toggle.
     *
     * <p>The text and the accessible text describe the <i>next</i> action, not
     * the current state: when muted the label invites the user to turn sounds
     * on. The null guard allows this to be called while the header is still
     * being constructed.</p>
     */
    public void setMuted(boolean muted) {
        this.muted = muted;
        if (soundToggle != null) {
            soundToggle.setText(muted ? "SOUND OFF" : "SOUND ON");
            soundToggle.setAccessibleText(muted ? "Turn sounds on" : "Mute sounds");
        }
    }

    /**
     * Creates the trailer overlay and returns the raw {@link WebView} for the
     * controller to load a trailer into.
     *
     * <p>Build order matters: any previous player is removed first; then the
     * video frame with its loading/error layers, then the transport controls,
     * then the surrounding card and finally the scrim/overlay. The returned
     * WebView is intentionally not configured with a URL here - this class has
     * no knowledge of YouTube.</p>
     *
     * @param movie the film whose trailer is being shown (title/genre/synopsis
     *              populate the surrounding labels)
     * @return the newly created WebView, owned by the controller from here on
     */
    public WebView openPlayer(Movie movie) {
        closePlayer(); // only one player may exist at a time
        WebView webView = new WebView();
        webView.setContextMenuEnabled(false); // no browser menu inside the trailer
        webView.getStyleClass().add("trailer-web-view");

        // Top line: genre eyebrow, flexible spacer, close action.
        Label eyebrow = new Label("NOW SCREENING  /  " + movie.genre().toUpperCase(Locale.ROOT));
        eyebrow.getStyleClass().add("player-eyebrow");
        Label title = new Label(movie.title());
        title.getStyleClass().add("player-title");
        Label close = actionLabel("CLOSE  ×", "player-close");
        makeActionable(close, "Close trailer", onPlayerClose);
        HBox topLine = new HBox(18, eyebrow, spacer(), close);
        topLine.setAlignment(Pos.CENTER_LEFT);

        // Video frame: width/height are capped but also shrink with the window;
        // the subtractions (112 / 420) leave room for padding and the footer.
        StackPane videoFrame = new StackPane(webView);
        videoFrame.getStyleClass().add("video-frame");
        videoFrame.setMinSize(320, 180);
        videoFrame.prefWidthProperty().bind(Bindings.min(1100, root.widthProperty().subtract(112)));
        videoFrame.prefHeightProperty().bind(Bindings.min(620, root.heightProperty().subtract(420)));
        webView.prefWidthProperty().bind(videoFrame.widthProperty());
        webView.prefHeightProperty().bind(videoFrame.heightProperty());
        // Transparent click surface above the WebView: clicking the picture
        // toggles playback without interfering with the embedded controls.
        Region clickSurface = new Region();
        clickSurface.setAccessibleRole(AccessibleRole.BUTTON);
        clickSurface.setAccessibleText("Toggle trailer playback");
        clickSurface.setOnMouseClicked(event -> onPlayerToggle.run());
        videoFrame.getChildren().add(clickSurface);

        // Error panel: hidden and unmanaged until the controller reports a
        // failure with setPlayerError(message). RETRY delegates to the controller.
        playerError = new Label();
        playerError.getStyleClass().add("player-error");
        playerError.setWrapText(true);
        playerError.setMaxWidth(620);
        Label retry = actionLabel("RETRY", "player-control");
        makeActionable(retry, "Retry trailer", onPlayerRetry);
        HBox errorActions = new HBox(12, retry);
        errorActions.setAlignment(Pos.CENTER);
        playerErrorPanel = new VBox(14, playerError, errorActions);
        playerErrorPanel.getStyleClass().add("player-error-panel");
        playerErrorPanel.setAlignment(Pos.CENTER);
        playerErrorPanel.setMaxWidth(650);
        playerErrorPanel.setVisible(false);
        playerErrorPanel.setManaged(false);

        // Loading spinner is three circles (two counter-rotating orbits and a
        // pulsing core). Its animation is stored in a field so closePlayer can
        // stop it even if the overlay is removed early.
        Label loadingMessage = new Label("TUNING INTO THE TRAILER");
        loadingMessage.getStyleClass().add("loading-message");
        Circle orbitA = new Circle(33);
        orbitA.getStyleClass().addAll("loading-orbit", "loading-orbit-a");
        Circle orbitB = new Circle(22);
        orbitB.getStyleClass().addAll("loading-orbit", "loading-orbit-b");
        Circle core = new Circle(7);
        core.getStyleClass().add("loading-core");
        VBox loadingContents = new VBox(22, new StackPane(orbitA, orbitB, core), loadingMessage);
        loadingContents.setAlignment(Pos.CENTER);
        loadingOverlay = new StackPane(loadingContents);
        loadingOverlay.getStyleClass().add("loading-overlay");
        // Added after the click surface so both layers sit above the WebView.
        videoFrame.getChildren().addAll(loadingOverlay, playerErrorPanel);
        startLoadingAnimation(orbitA, orbitB, core);

        // Footer: metadata, play button, scrubber, clock, volume and full screen.
        Label synopsis = new Label(movie.synopsis());
        synopsis.getStyleClass().add("player-synopsis");
        synopsis.setWrapText(true);
        Label meta = new Label(movie.year() + "   •   " + movie.genre() + "   •   TRAILER");
        meta.getStyleClass().add("player-meta");
        Label watchOnYoutube = actionLabel("WATCH ON YOUTUBE  ↗", "player-link");
        makeActionable(watchOnYoutube, "Open trailer on YouTube", onOpenYouTube);
        HBox metaLine = new HBox(14, meta, watchOnYoutube);
        metaLine.setAlignment(Pos.CENTER_LEFT);

        // The play button starts disabled: nothing can be toggled before the
        // WebView has finished its initial load and the controller enables it.
        playerToggle = actionLabel("▶  PLAY", "player-toggle");
        setPlayerToggleEnabled(false);
        makeActionable(playerToggle, "Play trailer", onPlayerToggle);

        // Progress slider. Two listeners cover two user gestures: a normal
        // click/keyboard change fires valueProperty, while a drag fires
        // valueChangingProperty on release. syncingPlayerControls prevents an
        // update coming from setPlayerProgress from bouncing back to the engine.
        playerProgress = new Slider(0, 100, 0);
        playerProgress.getStyleClass().add("player-progress");
        playerProgress.setAccessibleText("Trailer progress");
        playerProgress.setMaxWidth(Double.MAX_VALUE);
        playerProgress.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (!syncingPlayerControls && !playerProgress.isValueChanging()) {
                onPlayerSeek.accept(newValue.doubleValue());
            }
        });
        playerProgress.valueChangingProperty().addListener((observable, wasChanging, isChanging) -> {
            if (wasChanging && !isChanging && !syncingPlayerControls) {
                onPlayerSeek.accept(playerProgress.getValue());
            }
        });
        playerTime = new Label("00:00 / 00:00");
        playerTime.getStyleClass().add("player-time");

        // Mute and volume mirror the progress pair: the label action delegates
        // to the controller, while the slider reports numeric volume.
        playerMute = actionLabel("MUTE  (M)", "player-control");
        makeActionable(playerMute, "Mute trailer (M)", onPlayerMute);
        playerVolume = new Slider(0, 100, 80);
        playerVolume.getStyleClass().add("player-volume");
        playerVolume.setAccessibleText("Trailer volume");
        playerVolume.setPrefWidth(115);
        playerVolume.valueProperty().addListener((observable, oldValue, newValue) -> {
            if (!syncingPlayerControls && !playerVolume.isValueChanging()) {
                onPlayerVolume.accept(newValue.doubleValue());
            }
        });
        playerVolume.valueChangingProperty().addListener((observable, wasChanging, isChanging) -> {
            if (wasChanging && !isChanging && !syncingPlayerControls) {
                onPlayerVolume.accept(playerVolume.getValue());
            }
        });
        Label fullscreen = actionLabel("FULL SCREEN", "player-control");
        makeActionable(fullscreen, "Toggle full screen", onPlayerFullscreen);

        // Grouping: scrubber+time on one line, transport buttons on the next;
        // both lines fade out together after a few seconds of inactivity.
        HBox progressLine = new HBox(12, playerProgress, playerTime);
        progressLine.setAlignment(Pos.CENTER_LEFT);
        HBox transport = new HBox(14, playerToggle, playerMute, playerVolume, fullscreen);
        transport.setAlignment(Pos.CENTER_LEFT);
        playerControls = new VBox(10, progressLine, transport);
        VBox footer = new VBox(11, playerControls, new VBox(7, metaLine, synopsis));
        footer.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(playerProgress, Priority.ALWAYS); // scrubber absorbs extra width

        // Card + dimming scrim. Clicking the scrim (outside the card) closes
        // the player just like the CLOSE label or Escape.
        VBox playerCard = new VBox(18, topLine, title, videoFrame, footer);
        playerCard.getStyleClass().add("player-card");
        playerCard.setAlignment(Pos.CENTER_LEFT);
        playerCard.setMaxSize(1160, 900);
        playerCard.setPadding(new Insets(24, 30, 28, 30));

        Region scrim = new Region();
        scrim.getStyleClass().add("player-scrim");
        scrim.setOnMouseClicked(event -> onPlayerClose.run());
        playerOverlay = new StackPane(scrim, playerCard);
        playerOverlay.getStyleClass().add("player-overlay");
        root.getChildren().add(playerOverlay);
        StackPane.setMargin(playerCard, new Insets(24));
        // A brief fade-in avoids a jarring pop when the overlay appears.
        FadeTransition fade = new FadeTransition(Duration.millis(230), playerOverlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
        return webView;
    }

    /**
     * Tears down every piece of player state created by {@link #openPlayer}.
     *
     * <p>Timelines are stopped explicitly: a running {@link Timeline} would
     * otherwise keep mutating nodes that have been detached from the scene.
     * Nulling the widget fields lets the keyboard filters recognise that no
     * player is present, and lets every setter below safely no-op.</p>
     */
    public void closePlayer() {
        if (loadingAnimation != null) {
            loadingAnimation.stop();
            loadingAnimation = null;
        }
        if (playerOverlay != null) {
            root.getChildren().remove(playerOverlay);
            playerOverlay = null;
        }
        loadingOverlay = null;
        playerToggle = null;
        playerError = null;
        playerErrorPanel = null;
        if (playerControlsTimeout != null) {
            playerControlsTimeout.stop();
            playerControlsTimeout = null;
        }
        playerControls = null;
        playerProgress = null;
        playerTime = null;
        playerMute = null;
        playerVolume = null;
        playerDurationKnown = false; // a new player has no known duration yet
    }

    /**
     * Shows or hides the loading spinner.
     *
     * <p>Hiding fades the spinner out and only then unmanages it; the null
     * check on completion matters because the player may have been closed
     * while the 360ms fade was still running.</p>
     */
    public void setPlayerLoading(boolean loading) {
        if (loadingOverlay == null) return;
        loadingOverlay.setVisible(loading);
        loadingOverlay.setManaged(loading);
        if (loading) {
            loadingOverlay.setOpacity(1);
        } else {
            FadeTransition fade = new FadeTransition(Duration.millis(360), loadingOverlay);
            fade.setFromValue(1);
            fade.setToValue(0);
            fade.setOnFinished(event -> {
                if (loadingOverlay != null) {
                    loadingOverlay.setVisible(false);
                    loadingOverlay.setManaged(false);
                }
            });
            fade.play();
        }
    }

    /**
     * Displays a trailer failure and disables playback until the user retries.
     * Called by the controller when its embed/player reports an error.
     */
    public void setPlayerError(String message) {
        if (playerErrorPanel == null) return;
        playerError.setText(message);
        playerErrorPanel.setVisible(true);
        playerErrorPanel.setManaged(true);
        setPlayerToggleEnabled(false);
    }

    /**
     * Enables or disables the play/pause control.
     *
     * <p>Disabling is more than a visual change: mouse-transparency and
     * focus-traversability are removed so the label cannot be activated at all,
     * and the auto-hide timer is stopped so a disabled control cannot fade back
     * in unexpectedly. Enabling also reveals the toolbar immediately.</p>
     */
    public void setPlayerToggleEnabled(boolean enabled) {
        if (playerToggle == null) return;
        playerToggle.setMouseTransparent(!enabled);
        playerToggle.setFocusTraversable(enabled);
        playerToggle.setOpacity(enabled ? 1 : 0.55);
        if (enabled) {
            revealPlayerControls();
        } else if (playerControlsTimeout != null) {
            playerControlsTimeout.stop();
        }
    }

    /** Switches the play button's glyph/accessible name to match playback state. */
    public void setPlayerToggleText(boolean playing) {
        if (playerToggle != null) {
            playerToggle.setText(playing ? "Ⅱ  PAUSE" : "▶  PLAY");
            playerToggle.setAccessibleText(playing ? "Pause trailer" : "Play trailer");
        }
    }

    /**
     * Pushes playback time from the controller into the scrubber and clock.
     *
     * <p>The slider starts with a placeholder range of 0-100; once a real
     * duration arrives it becomes the slider max and {@link #playerDurationKnown}
     * is set, which is what allows arrow-key seeking. The guard flag suppresses
     * the slider's seek listeners while this code writes the value.</p>
     */
    public void setPlayerProgress(double currentSeconds, double durationSeconds) {
        if (playerProgress == null || playerTime == null) return;
        syncingPlayerControls = true;
        if (durationSeconds > 0) {
            playerProgress.setMax(durationSeconds);
            playerProgress.setValue(Math.min(currentSeconds, durationSeconds));
            playerDurationKnown = true;
        }
        playerTime.setText(formatTime(currentSeconds) + " / " + formatTime(durationSeconds));
        syncingPlayerControls = false;
    }

    /**
     * Pushes volume/mute state from the controller into the UI.
     *
     * <p>Again the guard flag avoids a feedback loop: without it, setting the
     * slider value would fire its listener and call straight back into the
     * controller's volume method.</p>
     */
    public void setPlayerVolume(double volume, boolean muted) {
        if (playerVolume != null) {
            syncingPlayerControls = true;
            playerVolume.setValue(volume);
            syncingPlayerControls = false;
        }
        if (playerMute != null) {
            playerMute.setText(muted ? "UNMUTE  (M)" : "MUTE  (M)");
            playerMute.setAccessibleText(muted ? "Unmute trailer (M)" : "Mute trailer (M)");
        }
    }

    /**
     * True while the window is in full screen, so Escape can leave it before closing the player.
     *
     * <p>All three checks are needed: a root without a scene (not yet shown), a
     * scene without a window (not yet in a stage), and a window that is not a
     * {@link Stage} must all be treated as "not full screen".</p>
     */
    private boolean isFullscreen() {
        return root.getScene() != null
                && root.getScene().getWindow() instanceof Stage stage
                && stage.isFullScreen();
    }

    /**
     * Applies an arrow-key volume change through the same path as the volume slider.
     *
     * <p>Setting the slider value fires the same listener a mouse drag does, so
     * there is a single source of truth. {@link #clamp} keeps the result inside
     * the slider's range after repeated presses.</p>
     */
    private void nudgeVolume(double delta) {
        if (playerVolume == null) return;
        playerVolume.setValue(clamp(playerVolume.getValue() + delta,
                playerVolume.getMin(), playerVolume.getMax()));
        revealPlayerControls();
    }

    /**
     * Applies an arrow-key seek through the same path as the progress slider.
     *
     * <p>Seeking is refused until the real duration is known; otherwise the
     * placeholder 0-100 range would mean "percent", not seconds.</p>
     */
    private void nudgeTime(double deltaSeconds) {
        if (playerProgress == null || !playerDurationKnown) return;
        playerProgress.setValue(clamp(playerProgress.getValue() + deltaSeconds,
                playerProgress.getMin(), playerProgress.getMax()));
        revealPlayerControls();
    }

    /**
     * Formats seconds as {@code MM:SS}; negative input is treated as zero.
     * Locale.ROOT keeps the digits stable regardless of the user's locale.
     */
    private static String formatTime(double seconds) {
        int total = (int) Math.max(0, seconds);
        return String.format(Locale.ROOT, "%02d:%02d", total / 60, total % 60);
    }

    /**
     * Shows the player toolbar and restarts the 3-second auto-hide countdown.
     *
     * <p>The timeout is created lazily and reused; every mouse move or key press
     * calls {@code playFromStart()} to push it back. After it fires, the toolbar
     * fades out and is made mouse-transparent so it cannot block clicks on the
     * WebView; opacity alone would still intercept pointer events.</p>
     */
    private void revealPlayerControls() {
        if (playerOverlay == null || playerControls == null) return;
        playerControls.setOpacity(1);
        playerControls.setMouseTransparent(false);
        if (playerControlsTimeout == null) {
            playerControlsTimeout = new PauseTransition(Duration.seconds(3));
            playerControlsTimeout.setOnFinished(event -> {
                if (playerControls != null) {
                    FadeTransition fade = new FadeTransition(Duration.millis(250), playerControls);
                    fade.setToValue(0);
                    fade.setOnFinished(fadeEvent -> {
                        if (playerControls != null) playerControls.setMouseTransparent(true);
                    });
                    fade.play();
                }
            });
        }
        playerControlsTimeout.playFromStart();
    }

    /**
     * Builds the top bar: brand mark, navigation, and the right-hand controls.
     *
     * <p>Navigation labels are stored in {@link #navigationLabels} keyed by the
     * category name (with "DISCOVER" as a synthetic key) so
     * {@link #applyNavSelection} can highlight exactly one of them later. Each
     * link plays a click sound, updates the highlight and then scrolls the page
     * - Discover goes to the very top, category links jump to their section.</p>
     *
     * @param categories the genre sections used to create one nav link each
     * @return the finished header node for the top of the shell
     */
    private Node buildHeader(List<MovieCategory> categories) {
        // Brand block: the "V" tile plus the two-line wordmark.
        StackPane mark = new StackPane(new Label("V"));
        mark.getStyleClass().add("brand-mark");
        Label brandName = new Label("VELVET");
        brandName.getStyleClass().add("brand-name");
        Label brandSub = new Label("CINEMA CLUB");
        brandSub.getStyleClass().add("brand-subtitle");
        VBox brandWords = new VBox(1, brandName, brandSub);
        HBox brand = new HBox(11, mark, brandWords);
        brand.setAlignment(Pos.CENTER_LEFT);

        // Discover is the default selection and scrolls to vvalue 0.
        Label discover = navLabel("DISCOVER", true);
        navigationLabels.put("DISCOVER", discover);
        makeActionable(discover, "Go to discover", () -> {
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            applyNavSelection("DISCOVER");
            mainScroll.setVvalue(0);
        });
        HBox nav = new HBox(18);
        nav.getChildren().add(discover);
        for (MovieCategory category : categories) {
            // Category names are shortened to one of three fixed nav labels.
            String navText = category.name().startsWith("Sci-Fi") ? "SCI-FI"
                    : category.name().startsWith("Action") ? "ACTION" : "DRAMA";
            Label link = navLabel(navText, false);
            navigationLabels.put(category.name(), link);
            makeActionable(link, "Go to " + category.name(), () -> {
                onSoundEffect.accept(SoundManager.Effect.CLICK);
                applyNavSelection(category.name());
                scrollToCategory(category.name());
            });
            nav.getChildren().add(link);
        }
        nav.setAlignment(Pos.CENTER);

        // Right-hand cluster: search, saved list, global sound and profile.
        searchField.setPromptText("Search films...");
        searchField.getStyleClass().add("search-field");
        searchField.setPrefWidth(218);
        searchField.setMaxWidth(250);
        soundToggle = actionLabel("SOUND ON", "sound-toggle");
        makeActionable(soundToggle, "Mute sounds", () -> onSoundToggle.run());
        setMuted(muted); // apply any preference the controller set before build
        myListLink = actionLabel("", "sound-toggle");
        updateMyListLabel(); // supplies the count, e.g. "MY LIST (2)"
        makeActionable(myListLink, "Open My List", () -> {
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            showMyList();
        });
        profileChip = actionLabel("", "profile-chip");
        makeActionable(profileChip, "Sign in", this::openProfile);
        updateProfileChip(); // shows SIGN IN or the current user's initial
        HBox right = new HBox(12, searchField, myListLink, soundToggle, profileChip);
        right.setAlignment(Pos.CENTER_RIGHT);

        // spacer() pushes the right cluster to the edge of the header.
        HBox header = new HBox(20, brand, nav, spacer(), right);
        header.getStyleClass().add("app-header");
        header.setAlignment(Pos.CENTER_LEFT);
        header.setPadding(new Insets(16, 36, 16, 36));
        return header;
    }

    /**
     * Builds the hero carousel: two stacked backdrops, a text overlay and the
     * previous/next/dot/count controls.
     *
     * <p>The second backdrop starts transparent. {@link #showFeaturedFilm}
     * loads the upcoming film into it and cross-fades the two layers, which is
     * why the carousel needs exactly two ImageViews no matter how many films it
     * cycles through. The play action reads {@link #featuredIndex} at click time
     * rather than capturing a film, so it always plays what is on screen.</p>
     */
    private Node buildHero() {
        Movie movie = featuredMovies.getFirst();
        // Two image layers: one currently visible, one prepared for the next slide.
        ImageView background = createHeroImage(movie);
        ImageView nextBackground = createHeroImage(featuredMovies.get(1));
        background.setOpacity(0.65);
        nextBackground.setOpacity(0);
        heroBackgrounds.add(background);
        heroBackgrounds.add(nextBackground);

        // Gradient keeps the text readable over the full-bleed backdrop.
        Region gradient = new Region();
        gradient.getStyleClass().add("hero-gradient");
        VBox copy = new VBox(15);
        copy.setMaxWidth(560);
        copy.setAlignment(Pos.CENTER_LEFT);
        featuredKicker = new Label();
        featuredKicker.getStyleClass().add("hero-kicker");
        featuredTitle = new Label();
        featuredTitle.getStyleClass().add("hero-title");
        featuredTitle.setWrapText(true);
        featuredTitle.setMaxWidth(520);
        featuredSummary = new Label();
        featuredSummary.getStyleClass().add("hero-summary");
        featuredSummary.setWrapText(true);
        Label watch = actionLabel("▶   PLAY TRAILER", "hero-action");
        makeActionable(watch, "Play featured trailer",
                () -> onMovieSelected.accept(featuredMovies.get(featuredIndex)));
        featuredDetails = new HBox(12);
        featuredDetails.setAlignment(Pos.CENTER_LEFT);
        copy.getChildren().addAll(featuredKicker, featuredTitle, featuredSummary, featuredDetails, watch);
        featuredCopy = new StackPane(copy);
        featuredCopy.setAlignment(Pos.CENTER_LEFT);
        featuredCopy.setMaxWidth(580);

        // Dot indicators. targetIndex must be effectively final for the lambda;
        // each dot keeps its own index so the callback knows where to jump.
        HBox indicators = new HBox(10);
        indicators.setAlignment(Pos.CENTER);
        for (int i = 0; i < featuredMovies.size(); i++) {
            int targetIndex = i;
            Label dot = actionLabel("●", "hero-dot");
            makeActionable(dot, "Show featured film " + (i + 1),
                    () -> selectFeaturedFilm(targetIndex));
            heroDots.add(dot);
            indicators.getChildren().add(dot);
        }
        // Arithmetic with the list size wraps past either end (modulo).
        Label previous = actionLabel("‹", "hero-arrow");
        makeActionable(previous, "Previous featured film",
                () -> selectFeaturedFilm((featuredIndex + featuredMovies.size() - 1) % featuredMovies.size()));
        Label next = actionLabel("›", "hero-arrow");
        makeActionable(next, "Next featured film",
                () -> selectFeaturedFilm((featuredIndex + 1) % featuredMovies.size()));
        featuredIndexLabel = new Label();
        featuredIndexLabel.getStyleClass().add("hero-index");
        HBox controls = new HBox(12, previous, indicators, next, featuredIndexLabel);
        controls.setAlignment(Pos.CENTER);
        updateFeaturedCopy(movie); // initialise all labels for film #1

        // z-order: backdrops, gradient, copy, controls.
        StackPane hero = new StackPane(background, nextBackground, gradient, featuredCopy, controls);
        hero.getStyleClass().add("hero");
        background.fitWidthProperty().bind(hero.widthProperty());
        background.fitHeightProperty().bind(hero.heightProperty());
        nextBackground.fitWidthProperty().bind(hero.widthProperty());
        nextBackground.fitHeightProperty().bind(hero.heightProperty());
        // Rounded clip with a width/height bound to the hero gives the poster
        // its soft corners without hard-coding the hero's eventual size.
        javafx.scene.shape.Rectangle heroClip = new javafx.scene.shape.Rectangle();
        heroClip.widthProperty().bind(hero.widthProperty());
        heroClip.heightProperty().bind(hero.heightProperty());
        heroClip.setArcWidth(32);
        heroClip.setArcHeight(32);
        hero.setClip(heroClip);
        StackPane.setAlignment(featuredCopy, Pos.CENTER_LEFT);
        StackPane.setMargin(featuredCopy, new Insets(28, 36, 54, 44));
        StackPane.setAlignment(controls, Pos.BOTTOM_RIGHT);
        StackPane.setMargin(controls, new Insets(0, 24, 19, 0));
        hero.setMinHeight(288);
        // 29% of catalogue width keeps the hero proportional on any display.
        hero.prefHeightProperty().bind(catalog.widthProperty().multiply(0.29));
        hero.maxHeightProperty().bind(catalog.widthProperty().multiply(0.29));
        return hero;
    }

    /**
     * Handles a manual carousel selection and gives the user a fresh full
     * display interval before auto-advance resumes.
     */
    private void selectFeaturedFilm(int index) {
        showFeaturedFilm(index);
        restartHeroAutoAdvance();
    }

    /**
     * Restarts (or creates once) the timeline that cycles the hero every
     * {@link #HERO_DISPLAY_DURATION}. Resetting it on manual selection prevents
     * an immediate automatic jump right after a user click.
     */
    private void restartHeroAutoAdvance() {
        if (heroAutoAdvance == null) {
            heroAutoAdvance = new Timeline(new KeyFrame(HERO_DISPLAY_DURATION,
                    event -> showFeaturedFilm((featuredIndex + 1) % featuredMovies.size())));
            heroAutoAdvance.setCycleCount(Timeline.INDEFINITE);
        }
        heroAutoAdvance.stop();
        heroAutoAdvance.playFromStart();
    }

    /**
     * Cross-fades to a different featured film.
     *
     * <p>The two ImageView slots are flipped by {@code 1 - previousImageIndex}.
     * The incoming image is loaded into the hidden slot, then the timeline
     * fades the text out at 200ms, swaps the copy at 210ms (while it is
     * invisible, so the change cannot be seen) and fades it back in by 430ms.
     * An in-flight transition is stopped first to avoid two timelines fighting
     * over the same opacity properties.</p>
     */
    private void showFeaturedFilm(int index) {
        if (index == featuredIndex) return;
        if (heroTransition != null) {
            heroTransition.stop();
            featuredCopy.setOpacity(1);
        }

        Movie movie = featuredMovies.get(index);
        int previousImageIndex = heroImageIndex;
        int nextImageIndex = 1 - previousImageIndex; // toggles between 0 and 1
        ImageView previousImage = heroBackgrounds.get(previousImageIndex);
        ImageView nextImage = heroBackgrounds.get(nextImageIndex);
        setHeroImage(nextImage, movie);
        nextImage.setOpacity(0);
        featuredIndex = index;
        heroImageIndex = nextImageIndex;
        updateHeroIndicators();

        Timeline transition = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(featuredCopy.opacityProperty(), 1),
                        new KeyValue(previousImage.opacityProperty(), 0.65),
                        new KeyValue(nextImage.opacityProperty(), 0)),
                new KeyFrame(Duration.millis(200),
                        new KeyValue(featuredCopy.opacityProperty(), 0),
                        new KeyValue(previousImage.opacityProperty(), 0),
                        new KeyValue(nextImage.opacityProperty(), 0.65)),
                new KeyFrame(Duration.millis(210), event -> updateFeaturedCopy(movie)),
                new KeyFrame(Duration.millis(430),
                        new KeyValue(featuredCopy.opacityProperty(), 1))
        );
        heroTransition = transition;
        // Only clear the field if this is still the newest transition.
        transition.setOnFinished(event -> {
            if (heroTransition == transition) heroTransition = null;
        });
        transition.play();
    }

    /** Replaces the hero's text, chips and "02 / 03" counter for the given film. */
    private void updateFeaturedCopy(Movie movie) {
        featuredKicker.setText(movie.badge().isBlank() ? "VELVET PICKS" : "VELVET PICKS  /  " + movie.badge());
        featuredTitle.setText(movie.title());
        featuredSummary.setText(movie.synopsis());
        featuredDetails.getChildren().setAll(
                detailChip(movie.year()),
                detailChip(movie.genre().toUpperCase(Locale.ROOT)),
                detailChip("OFFICIAL TRAILER")
        );
        // +1 because index is zero-based but the display is one-based.
        featuredIndexLabel.setText(String.format(Locale.ROOT, "%02d  /  %02d",
                featuredIndex + 1, featuredMovies.size()));
        updateHeroIndicators();
    }

    /** Moves the "hero-dot-active" style to the dot matching the current film. */
    private void updateHeroIndicators() {
        for (int i = 0; i < heroDots.size(); i++) {
            heroDots.get(i).getStyleClass().remove("hero-dot-active");
            if (i == featuredIndex) heroDots.get(i).getStyleClass().add("hero-dot-active");
        }
    }

    /** Creates one full-bleed hero backdrop ImageView for a film. */
    private ImageView createHeroImage(Movie movie) {
        ImageView imageView = new ImageView();
        setHeroImage(imageView, movie);
        imageView.setOpacity(0.65);
        imageView.setPreserveRatio(false);
        imageView.setSmooth(true);
        // The backdrop is full-bleed decoration: keep it out of layout so its
        // size can never feed back into the catalogue's minimum width.
        imageView.setManaged(false);
        return imageView;
    }

    /**
     * Loads the hero image and installs a fallback to the smaller thumbnail.
     *
     * <p>The identity check ({@code imageView.getImage() == image}) avoids
     * overwriting a newer image if an older one reports an error after the
     * carousel already moved on.</p>
     */
    private static void setHeroImage(ImageView imageView, Movie movie) {
        Image image = new Image(movie.heroImageUrl(), true);
        image.errorProperty().addListener((observable, oldValue, isError) -> {
            if (isError && imageView.getImage() == image) {
                imageView.setImage(new Image(movie.thumbnailUrl(), true));
            }
        });
        imageView.setImage(image);
    }

    /**
     * Builds the "Top 10 Today" row. It is a presentational extra on top of the
     * three required genres and draws one film from each genre in turn so the
     * ranking looks diverse instead of clustering a single genre.
     */
    private CategoryRow buildTopTenRow() {
        // Round-robin selection: take film 0 from each genre, then film 1, and
        // so on, so the ranking is not just one genre's first ten films. depth
        // is the longest genre list; the size guard stops at exactly ten.
        List<Movie> picks = new ArrayList<>();
        int depth = categories.stream().mapToInt(category -> category.movies().size()).max().orElse(0);
        for (int i = 0; i < depth && picks.size() < 10; i++) {
            for (MovieCategory category : categories) {
                if (i < category.movies().size()) {
                    picks.add(category.movies().get(i));
                    if (picks.size() == 10) break;
                }
            }
        }

        // Heading block with title, "updated" badge and subtitle.
        Label title = new Label("Top 10 Today");
        title.getStyleClass().add("category-title");
        Label count = new Label("UPDATED WEEKLY");
        count.getStyleClass().add("category-count");
        Label subhead = new Label("The most-watched films on VELVET right now.");
        subhead.getStyleClass().add("category-subtitle");
        HBox titleRow = new HBox(10, title, count);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        VBox heading = new VBox(4, titleRow, subhead);

        // Arrows share one line with the heading; spacer pushes them right.
        Label left = actionLabel("‹", "row-arrow");
        Label right = actionLabel("›", "row-arrow");
        HBox arrows = new HBox(7, left, right);
        arrows.setAlignment(Pos.CENTER_RIGHT);
        HBox titleLine = new HBox(14, heading, spacer(), arrows);
        titleLine.setAlignment(Pos.CENTER_LEFT);

        // rank = i + 1 feeds the large number drawn on each Top 10 poster.
        HBox cards = new HBox(CARD_GAP);
        cards.getStyleClass().add("movie-row");
        List<MovieCard> movieCards = new ArrayList<>();
        for (int i = 0; i < picks.size(); i++) {
            MovieCard card = createMovieCard(picks.get(i), "#f0c987", i + 1);
            movieCards.add(card);
            cards.getChildren().add(card.container);
        }

        ScrollPane scroll = buildRowScroll(cards);
        // Both arrows hide any open preview first, then advance by one card.
        makeActionable(left, "Scroll Top 10 left", () -> {
            hideMoviePreview();
            scrollByCard(scroll, cards, -1);
        });
        makeActionable(right, "Scroll Top 10 right", () -> {
            hideMoviePreview();
            scrollByCard(scroll, cards, 1);
        });

        VBox section = new VBox(15, titleLine, scroll);
        section.getStyleClass().add("category-section");
        section.setId("top-ten"); // used for CSS hooks / identification
        return new CategoryRow(section, scroll, movieCards);
    }

    /**
     * Shared scroll behaviour for every horizontal movie row.
     *
     * <p>Vertical wheel input is forwarded to the page's own {@link ScrollPane}
     * so it scrolls natively (same feel and speed as any other desktop app),
     * instead of the old manual {@code vvalue} maths that made the page jump.
     * Only Shift+wheel (or a horizontal trackpad gesture) scrolls a row
     * sideways.</p>
     */
    private ScrollPane buildRowScroll(HBox cards) {
        // One horizontal scroller per row; vertical scrolling is delegated to
        // the page scroller by the filter below.
        ScrollPane scroll = new ScrollPane(cards);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setPannable(true);
        scroll.setFitToHeight(true);
        scroll.getStyleClass().add("movie-scroll");
        scroll.setPrefHeight(232);
        scroll.setMinWidth(0); // allows resizeRows() to shrink it freely
        // Register horizontal scrolling too, so hover sounds stay quiet.
        scroll.hvalueProperty().addListener((observable, oldValue, newValue) ->
                lastScrollNanos = System.nanoTime());
        scroll.addEventFilter(ScrollEvent.SCROLL, event -> {
            hideMoviePreview(); // a moving row makes the anchored preview stale

            // Shift+wheel or a genuinely horizontal gesture means "scroll the
            // row". A plain vertical wheel means "scroll the page".
            boolean horizontalIntent = event.isShiftDown()
                    || Math.abs(event.getDeltaX()) > Math.abs(event.getDeltaY());
            if (horizontalIntent) {
                // Only Shift+vertical wheel needs manual conversion: JavaFX does
                // not automatically turn deltaY into an hvalue change. Native
                // horizontal deltas are left to the ScrollPane itself.
                if (event.isShiftDown() && event.getDeltaY() != 0) {
                    double range = cards.getBoundsInLocal().getWidth()
                            - scroll.getViewportBounds().getWidth();
                    if (range > 0) {
                        scroll.setHvalue(clamp(scroll.getHvalue() - event.getDeltaY() / range, 0, 1));
                    }
                    event.consume();
                }
                return;
            }

            // Vertical intent: forward the gesture to the page scroller, scaling
            // pixel deltas into the vvalue range. Consuming it prevents the row
            // from also trying to scroll (it has no vertical bar anyway).
            if (event.getDeltaY() != 0 && mainScroll != null) {
                double vRange = mainScroll.getVmax() - mainScroll.getVmin();
                double range = catalog.getBoundsInLocal().getHeight()
                        - mainScroll.getViewportBounds().getHeight();
                if (range > 0) {
                    double newValue = mainScroll.getVvalue() - event.getDeltaY() * (vRange / range);
                    mainScroll.setVvalue(clamp(newValue, mainScroll.getVmin(), mainScroll.getVmax()));
                    event.consume();
                }
            }
        });
        return scroll;
    }

    /**
     * Builds one genre row; structurally the same as the Top 10 row but its
     * cards come straight from the category and use the category accent colour.
     * The generated section id is also the key used by the nav links.
     */
    private CategoryRow buildCategoryRow(MovieCategory category) {
        Label title = new Label(category.name());
        title.getStyleClass().add("category-title");
        Label count = new Label(String.format(Locale.ROOT, "%02d TITLES", category.movies().size()));
        count.getStyleClass().add("category-count");
        Label subhead = new Label(category.description());
        subhead.getStyleClass().add("category-subtitle");
        HBox titleRow = new HBox(10, title, count);
        titleRow.setAlignment(Pos.CENTER_LEFT);
        VBox heading = new VBox(4, titleRow, subhead);

        Label left = actionLabel("‹", "row-arrow");
        Label right = actionLabel("›", "row-arrow");
        HBox arrows = new HBox(7, left, right);
        arrows.setAlignment(Pos.CENTER_RIGHT);
        HBox titleLine = new HBox(14, heading, spacer(), arrows);
        titleLine.setAlignment(Pos.CENTER_LEFT);

        HBox cards = new HBox(CARD_GAP);
        cards.getStyleClass().add("movie-row");
        List<MovieCard> movieCards = new ArrayList<>();
        for (Movie movie : category.movies()) {
            MovieCard card = createMovieCard(movie, category.accent());
            movieCards.add(card);
            cards.getChildren().add(card.container);
        }

        ScrollPane scroll = buildRowScroll(cards);
        makeActionable(left, "Scroll movies left", () -> {
            hideMoviePreview();
            scrollByCard(scroll, cards, -1);
        });
        makeActionable(right, "Scroll movies right", () -> {
            hideMoviePreview();
            scrollByCard(scroll, cards, 1);
        });

        VBox section = new VBox(15, titleLine, scroll);
        section.getStyleClass().add("category-section");
        // "Sci-Fi Thrillers" -> "category-sci-fi-thrillers": a CSS-friendly id.
        section.setId("category-" + category.name().replace(' ', '-').toLowerCase(Locale.ROOT));
        return new CategoryRow(section, scroll, movieCards);
    }

    /** Convenience overload for ordinary cards, which have no Top 10 rank. */
    private MovieCard createMovieCard(Movie movie, String accent) {
        return createMovieCard(movie, accent, 0); // rank 0 means "do not draw a number"
    }

    /**
     * Creates one clickable poster card: clipped poster with a shimmering
     * placeholder, optional badge and Top 10 rank, title/meta text, keyboard
     * navigation, click-to-play and hover behaviour.
     *
     * @param movie  the film represented by the card
     * @param accent CSS colour injected into the poster frame for this genre
     * @param rank   display rank for Top 10 cards; 0 suppresses the number
     */
    private MovieCard createMovieCard(Movie movie, String accent, int rank) {
        // Images are loaded with backgroundLoading=true so building a row never
        // blocks the JavaFX application thread while posters download.
        Image posterImage = new Image(movie.thumbnailUrl(), true);
        ImageView poster = new ImageView(posterImage);
        poster.setPreserveRatio(true);
        poster.setFitWidth(MAX_CARD_WIDTH);
        poster.setFitHeight(MAX_CARD_WIDTH * 9 / 16); // 16:9 poster crop

        // The frame carries the genre accent and a rounded clip; resizeRows()
        // later mutates its width/height to fit five cards exactly.
        StackPane posterFrame = new StackPane();
        posterFrame.getStyleClass().add("poster-frame");
        posterFrame.setStyle("-category-accent: " + accent + ";");
        javafx.scene.shape.Rectangle posterClip = new javafx.scene.shape.Rectangle();
        posterClip.widthProperty().bind(posterFrame.widthProperty());
        posterClip.heightProperty().bind(posterFrame.heightProperty());
        posterClip.setArcWidth(18);
        posterClip.setArcHeight(18);
        posterFrame.setClip(posterClip);

        // Fallback is visible while the image is incomplete OR failed; it shows
        // a shimmer over a big first letter so empty cards never look broken.
        Region placeholder = new Region();
        placeholder.getStyleClass().add("poster-placeholder");
        Label initial = new Label(movie.title().substring(0, 1));
        initial.getStyleClass().add("poster-initial");
        StackPane fallback = new StackPane(placeholder, initial);
        fallback.visibleProperty().bind(posterImage.progressProperty().lessThan(1).or(posterImage.errorProperty()));
        Timeline skeletonShimmer = new Timeline(
                new KeyFrame(Duration.ZERO, new KeyValue(placeholder.opacityProperty(), 0.5)),
                new KeyFrame(Duration.seconds(0.9), new KeyValue(placeholder.opacityProperty(), 1))
        );
        skeletonShimmer.setAutoReverse(true);
        skeletonShimmer.setCycleCount(Timeline.INDEFINITE);
        if (posterImage.getProgress() < 1 && !posterImage.isError()) skeletonShimmer.play();
        // Stop on success and on error, so no animation leaks after loading.
        posterImage.progressProperty().addListener((observable, oldValue, progress) -> {
            if (progress.doubleValue() >= 1 && !posterImage.isError()) skeletonShimmer.stop();
        });
        posterImage.errorProperty().addListener((observable, wasError, isError) -> {
            if (isError) skeletonShimmer.stop();
        });
        Label playGlyph = new Label("▶");
        playGlyph.getStyleClass().add("poster-play");
        posterFrame.getChildren().addAll(fallback, poster, playGlyph);
        if (!movie.badge().isBlank()) {
            Label badge = new Label(movie.badge());
            badge.getStyleClass().add("movie-badge");
            StackPane.setAlignment(badge, Pos.TOP_LEFT);
            StackPane.setMargin(badge, new Insets(11, 0, 0, 10));
            posterFrame.getChildren().add(badge);
        }
        if (rank > 0) {
            Label rankLabel = new Label(String.valueOf(rank));
            rankLabel.getStyleClass().add("rank-number");
            StackPane.setAlignment(rankLabel, Pos.BOTTOM_LEFT);
            StackPane.setMargin(rankLabel, new Insets(0, 0, -12, 4));
            posterFrame.getChildren().add(rankLabel);
        }

        // Text block: long titles are ellipsised instead of widening the row.
        Label title = new Label(movie.title());
        title.getStyleClass().add("movie-title");
        title.setWrapText(false);
        title.setTextOverrun(javafx.scene.control.OverrunStyle.ELLIPSIS);
        title.setMaxWidth(MAX_CARD_WIDTH);
        title.setPrefWidth(MAX_CARD_WIDTH);
        Label meta = new Label(movie.year() + "  ·  " + movie.genre());
        meta.getStyleClass().add("movie-meta");
        VBox card = new VBox(9, posterFrame, title, meta);
        card.getStyleClass().add("movie-card");
        card.setPrefWidth(MAX_CARD_WIDTH);
        card.setMinWidth(0);
        // Cards behave like buttons for both mouse and keyboard users.
        card.setFocusTraversable(true);
        card.setAccessibleRole(AccessibleRole.BUTTON);
        card.setAccessibleText("Play trailer for " + movie.title() + ", " + movie.year());
        card.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ENTER
                    || event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                onMovieSelected.accept(movie);
                event.consume();
            } else if (event.getCode() == javafx.scene.input.KeyCode.LEFT
                    || event.getCode() == javafx.scene.input.KeyCode.RIGHT) {
                if (card.getParent() instanceof HBox row) {
                    int direction = event.getCode() == javafx.scene.input.KeyCode.RIGHT ? 1 : -1;
                    int index = row.getChildren().indexOf(card) + direction;
                    // Search filters hide cards; skip them so tabbing through a
                    // row never lands on an invisible poster.
                    while (index >= 0 && index < row.getChildren().size()
                            && !row.getChildren().get(index).isVisible()) {
                        index += direction;
                    }
                    if (index >= 0 && index < row.getChildren().size()) {
                        row.getChildren().get(index).requestFocus();
                    }
                    event.consume();
                }
            }
        });
        card.setOnMouseClicked(event -> {
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            onMovieSelected.accept(movie);
        });
        card.setOnMouseEntered(event -> {
            long now = System.nanoTime();
            // Hover blip only if the cursor *really* moved recently and no
            // scroll happened in the last 300ms, avoiding sound spam.
            if (now - lastMouseMoveNanos < HOVER_MOVE_WINDOW_NANOS
                    && now - lastScrollNanos > QUIET_AFTER_SCROLL_NANOS) {
                onSoundEffect.accept(SoundManager.Effect.HOVER);
            }
            scheduleMoviePreview(movie, card);
            card.getStyleClass().add("movie-card-hover");
            posterFrame.getStyleClass().add("poster-frame-hover");
            ScaleTransition scale = new ScaleTransition(Duration.millis(170), card);
            scale.setToX(1.06);
            scale.setToY(1.06);
            scale.setInterpolator(Interpolator.EASE_OUT);
            scale.play();
        });
        card.setOnMouseExited(event -> {
            card.getStyleClass().remove("movie-card-hover");
            posterFrame.getStyleClass().remove("poster-frame-hover");
            ScaleTransition scale = new ScaleTransition(Duration.millis(170), card);
            scale.setToX(1);
            scale.setToY(1);
            scale.setInterpolator(Interpolator.EASE_OUT);
            scale.play();
        });
        return new MovieCard(movie, card);
    }

    /**
     * Filters every row by a free-text query over title, genre and synopsis.
     *
     * <p>Matching is case-insensitive and uses {@code contains}, so a partial
     * word matches. Cards are both hidden and unmanaged while an entire section
     * disappears when it has no matches; the shared "no results" label appears
     * only when the total across all rows is zero. Closing any preview first
     * avoids an overlay anchored to a card that is about to disappear.</p>
     */
    private void filterMovies(String query) {
        hideMoviePreview();
        String term = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
        int total = 0;
        for (CategoryRow row : categoryRows) {
            int matches = 0;
            for (MovieCard card : row.cards) {
                boolean visible = term.isEmpty()
                        || card.movie.title().toLowerCase(Locale.ROOT).contains(term)
                        || card.movie.genre().toLowerCase(Locale.ROOT).contains(term)
                        || card.movie.synopsis().toLowerCase(Locale.ROOT).contains(term);
                card.container.setVisible(visible);
                card.container.setManaged(visible);
                if (visible) matches++;
            }
            row.section.setVisible(matches > 0);
            row.section.setManaged(matches > 0);
            total += matches;
        }
        noResults.setVisible(total == 0);
        noResults.setManaged(total == 0);
    }

    /**
     * Remembers which card was hovered and opens the preview after 300ms.
     * Restarting the pause on every hover means a quick sweep across cards
     * never produces a flicker of previews.
     */
    private void scheduleMoviePreview(Movie movie, VBox card) {
        if (moviePreview != null) hideMoviePreview();
        pendingPreviewMovie = movie;
        pendingPreviewCard = card;
        previewOpen.playFromStart();
    }

    /**
     * Builds and positions the "quick look" card next to the hovered poster.
     *
     * <p>Positioning is the non-obvious part: the card's bounds are converted
     * from scene to root coordinates, then the preview is tried on the left of
     * the card (preferred when the card is near the right edge), then on the
     * right, then left again, and finally centred over the card. Every result
     * is clamped so the preview stays fully inside the root with a 10px margin.
     * applyCss()/autosize() force a layout pass so the measured width/height
     * are available before the position is computed.</p>
     */
    private void showMoviePreview() {
        if (pendingPreviewMovie == null || pendingPreviewCard == null
                || pendingPreviewCard.getScene() == null) return;

        Movie movie = pendingPreviewMovie;
        // Cropped banner: the image is taller than the clip so only its top
        // portion shows, leaving room for the kicker and close overlay labels.
        ImageView poster = new ImageView(new Image(movie.thumbnailUrl(), true));
        poster.setFitWidth(286);
        poster.setFitHeight(161);
        poster.setPreserveRatio(true);
        poster.setSmooth(true);
        StackPane posterFrame = new StackPane(poster);
        posterFrame.setAlignment(Pos.TOP_CENTER);
        posterFrame.setClip(new javafx.scene.shape.Rectangle(286, 126));

        Label title = new Label(movie.title());
        title.getStyleClass().add("movie-preview-title");
        Label details = new Label(movie.year() + "  ·  " + movie.genre());
        details.getStyleClass().add("movie-preview-meta");
        String summary = movie.synopsis();
        // Truncate with an ellipsis so a long synopsis cannot stretch the card.
        if (summary.length() > 64) summary = summary.substring(0, 61).trim() + "...";
        Label synopsis = new Label(summary);
        synopsis.getStyleClass().add("movie-preview-summary");
        synopsis.setMaxWidth(286);

        // Play closes the preview before delegating selection upward.
        Label play = actionLabel("▶  PLAY", "preview-action");
        makeActionable(play, "Play " + movie.title(), () -> {
            hideMoviePreview();
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            onMovieSelected.accept(movie);
        });
        // The second action is a toggle: its label depends on saved state and
        // is refreshed in place after each click.
        Label addToList = actionLabel("", "preview-action");
        updateListAction(addToList, movie);
        makeActionable(addToList, "Add or remove " + movie.title() + " from My List",
                () -> {
                    movieListStore.toggle(movie.youtubeId());
                    updateListAction(addToList, movie);
                    updateMyListLabel();
                    onSoundEffect.accept(SoundManager.Effect.CLICK);
                });
        HBox actions = new HBox(10, play, addToList);
        actions.setAlignment(Pos.CENTER_LEFT);

        Label kicker = new Label("QUICK LOOK");
        kicker.getStyleClass().add("preview-kicker");
        StackPane.setAlignment(kicker, Pos.TOP_LEFT);
        StackPane.setMargin(kicker, new Insets(6));
        Label close = actionLabel("CLOSE  ×", "preview-close");
        makeActionable(close, "Close preview", this::hideMoviePreview);
        StackPane.setAlignment(close, Pos.TOP_RIGHT);
        StackPane.setMargin(close, new Insets(6));
        posterFrame.getChildren().addAll(kicker, close);

        // Replace (not append) the layer's content so only one preview exists.
        moviePreview = new VBox(5, posterFrame, title, details, synopsis, actions);
        moviePreview.getStyleClass().add("movie-preview");
        moviePreview.setPrefWidth(310);
        moviePreview.setMaxWidth(310);
        StackPane.setAlignment(moviePreview, Pos.TOP_LEFT);
        hoverLayer.getChildren().setAll(moviePreview);
        // Force CSS/layout now so getLayoutBounds() below returns real numbers.
        moviePreview.applyCss();
        moviePreview.autosize();

        // Convert the hovered card's bounds from scene space into root space;
        // the preview is translated in root coordinates because it lives in a
        // child of root, not in the scene graph directly.
        Bounds cardBounds = pendingPreviewCard.localToScene(pendingPreviewCard.getBoundsInLocal());
        Bounds rootBounds = root.sceneToLocal(cardBounds);
        double width = moviePreview.getLayoutBounds().getWidth();
        double height = moviePreview.getLayoutBounds().getHeight();
        double margin = 10;
        double gap = 14;
        double maxX = Math.max(margin, root.getWidth() - width - margin);
        double cardLeft = rootBounds.getMinX();
        double cardRight = rootBounds.getMaxX();
        double leftSpot = cardLeft - gap - width;
        double rightSpot = cardRight + gap;
        // A card in the right half of the window should show the preview on its
        // left, so the panel never runs off-screen.
        boolean cardOnRight = cardLeft + rootBounds.getWidth() / 2 > root.getWidth() * 0.5;

        // Preference order: opposite side, adjacent side, other side, centred.
        double x;
        if (cardOnRight && leftSpot >= margin) {
            x = Math.min(leftSpot, maxX);
        } else if (rightSpot <= maxX) {
            x = rightSpot;
        } else if (leftSpot >= margin) {
            x = leftSpot;
        } else {
            x = clamp(cardLeft + (rootBounds.getWidth() - width) / 2, margin, maxX);
        }
        // Vertically centred on the card, then clamped between the margins.
        double y = clamp(rootBounds.getMinY() + (rootBounds.getHeight() - height) / 2,
                margin, Math.max(margin, root.getHeight() - height - margin));
        moviePreview.setTranslateX(x);
        moviePreview.setTranslateY(y);
    }

    /** Clears the delayed opener, the layer and all pending-preview references. */
    private void hideMoviePreview() {
        previewOpen.stop();
        if (hoverLayer != null) hoverLayer.getChildren().clear();
        moviePreview = null;
        pendingPreviewCard = null;
        pendingPreviewMovie = null;
    }

    /** Keeps the preview's add/remove label in sync with the saved-films store. */
    private void updateListAction(Label action, Movie movie) {
        boolean saved = movieListStore.contains(movie.youtubeId());
        action.setText(saved ? "✓  IN MY LIST" : "＋  MY LIST");
        action.setAccessibleText((saved ? "Remove " : "Add ") + movie.title() + " from My List");
    }

    /** Refreshes the header link with the current count, e.g. "MY LIST (3)". */
    private void updateMyListLabel() {
        if (myListLink == null) return;
        myListLink.setText("MY LIST (" + movieListStore.movieIds().size() + ")");
    }

    /**
     * Opens the My List panel. Everything here is built from labels and layout
     * containers, so the app never instantiates the forbidden {@code Button} class.
     */
    private void showMyList() {
        if (myListOverlay != null) return;

        Label kicker = new Label("YOUR COLLECTION");
        kicker.getStyleClass().add("player-eyebrow");
        Label heading = new Label("MY LIST");
        heading.getStyleClass().add("mylist-heading");
        // The store keeps YouTube ids, so resolve them back to Movie objects
        // from the flattened catalogue index to render the posters/details.
        List<Movie> saved = allMovies.stream()
                .filter(movie -> movieListStore.contains(movie.youtubeId()))
                .toList();
        Label count = new Label(String.format(Locale.ROOT, "%02d SAVED", saved.size()));
        count.getStyleClass().add("mylist-count");
        Label close = actionLabel("CLOSE  ×", "player-close");
        makeActionable(close, "Close My List", this::hideMyList);
        HBox header = new HBox(14, new VBox(4, kicker, heading), spacer(), count, close);
        header.setAlignment(Pos.CENTER_LEFT);

        VBox items = new VBox(10);
        // Empty state gives the user a hint instead of showing a blank panel.
        if (saved.isEmpty()) {
            Label empty = new Label("Your list is empty. Hover a film and tap  ＋ MY LIST to save it for later.");
            empty.getStyleClass().add("mylist-empty");
            empty.setWrapText(true);
            items.getChildren().add(empty);
        } else {
            for (Movie movie : saved) {
                items.getChildren().add(buildMyListRow(movie));
            }
        }

        // The list itself scrolls vertically; fitToWidth keeps rows full width.
        ScrollPane scroll = new ScrollPane(items);
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        scroll.getStyleClass().add("mylist-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS); // fill the panel's leftover height

        VBox panel = new VBox(18, header, scroll);
        panel.getStyleClass().add("mylist-card");
        panel.setPadding(new Insets(26, 30, 30, 30));
        panel.setMaxWidth(780);
        panel.setMaxHeight(760);

        // Clicking outside the panel dismisses the overlay.
        Region scrim = new Region();
        scrim.getStyleClass().add("player-scrim");
        scrim.setOnMouseClicked(event -> hideMyList());
        myListOverlay = new StackPane(scrim, panel);
        myListOverlay.getStyleClass().add("player-overlay");
        StackPane.setMargin(panel, new Insets(40));
        root.getChildren().add(myListOverlay);
        FadeTransition fade = new FadeTransition(Duration.millis(200), myListOverlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    /**
     * One saved film row: poster, details, play and remove actions.
     *
     * <p>Removing re-renders the whole panel (hide + show) rather than removing
     * just this row, so the "NN SAVED" count and the empty state stay correct.</p>
     */
    private Node buildMyListRow(Movie movie) {
        ImageView poster = new ImageView(new Image(movie.thumbnailUrl(), true));
        poster.setFitWidth(150);
        poster.setFitHeight(84);
        poster.setPreserveRatio(false);
        poster.setSmooth(true);
        StackPane thumb = new StackPane(poster);
        thumb.getStyleClass().add("mylist-thumb");
        // Fixed 150x84 rectangle with rounded corners clips the thumbnail.
        javafx.scene.shape.Rectangle thumbClip = new javafx.scene.shape.Rectangle(150, 84);
        thumbClip.setArcWidth(16);
        thumbClip.setArcHeight(16);
        thumb.setClip(thumbClip);

        Label title = new Label(movie.title());
        title.getStyleClass().add("mylist-row-title");
        Label meta = new Label(movie.year() + "  ·  " + movie.genre() + "  ·  TRAILER");
        meta.getStyleClass().add("mylist-row-meta");
        VBox details = new VBox(5, title, meta);
        HBox.setHgrow(details, Priority.ALWAYS); // push the actions to the right

        // Play closes My List first so the player overlay is unobstructed.
        Label play = actionLabel("▶  PLAY", "preview-action");
        makeActionable(play, "Play trailer for " + movie.title(), () -> {
            hideMyList();
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            onMovieSelected.accept(movie);
        });
        Label remove = actionLabel("REMOVE", "preview-action");
        makeActionable(remove, "Remove " + movie.title() + " from My List", () -> {
            movieListStore.toggle(movie.youtubeId());
            updateMyListLabel();
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            // Rebuild the panel so the saved count and any empty state update.
            hideMyList();
            showMyList();
        });
        HBox actions = new HBox(10, play, remove);
        actions.setAlignment(Pos.CENTER_RIGHT);

        HBox row = new HBox(16, thumb, details, actions);
        row.getStyleClass().add("mylist-row");
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    /** Removes the My List overlay; the null guard makes repeated closes safe. */
    private void hideMyList() {
        if (myListOverlay == null) return;
        root.getChildren().remove(myListOverlay);
        myListOverlay = null;
    }

    /**
     * Renders the profile chip from the session store: signed-out users get a
     * "SIGN IN" prompt, signed-in users get their initial and a distinct style.
     */
    private void updateProfileChip() {
        if (profileChip == null) return;
        String user = session.currentUser();
        if (user == null) {
            // Null means no demo session; the chip invites the user to sign in.
            profileChip.setText("◉  SIGN IN");
            profileChip.getStyleClass().remove("profile-chip-signed-in");
            profileChip.setAccessibleText("Sign in");
        } else {
            String initial = user.substring(0, 1).toUpperCase(Locale.ROOT);
            profileChip.setText(initial + "  " + user);
            profileChip.getStyleClass().add("profile-chip-signed-in");
            profileChip.setAccessibleText("Account for " + user);
        }
    }

    /** Routes the profile click to either the account panel or the sign-in form. */
    private void openProfile() {
        onSoundEffect.accept(SoundManager.Effect.CLICK);
        if (session.isSignedIn()) {
            showAccount();
        } else {
            showSignIn();
        }
    }

    /**
     * Demo sign-in: any non-blank credentials are accepted; no real accounts exist.
     *
     * <p>The submit logic is captured in a Runnable so both the label and the
     * PasswordField's Enter key can invoke exactly the same validation path.
     * An email address is shortened to the part before '@' for display only.</p>
     */
    private void showSignIn() {
        if (signInOverlay != null) return; // never stack two auth panels

        Label kicker = new Label("MEMBER ACCESS");
        kicker.getStyleClass().add("player-eyebrow");
        Label heading = new Label("SIGN IN");
        heading.getStyleClass().add("mylist-heading");
        Label close = actionLabel("CLOSE  ×", "player-close");
        makeActionable(close, "Close sign in", this::hideSignIn);
        HBox header = new HBox(14, new VBox(4, kicker, heading), spacer(), close);
        header.setAlignment(Pos.CENTER_LEFT);

        TextField username = new TextField();
        username.getStyleClass().add("auth-field");
        username.setPromptText("Email or username");
        PasswordField password = new PasswordField();
        password.getStyleClass().add("auth-field");
        password.setPromptText("Password");

        // Error label is hidden and unmanaged until validation actually fails.
        Label error = new Label();
        error.getStyleClass().add("auth-error");
        error.setVisible(false);
        error.setManaged(false);

        Runnable attemptSignIn = () -> {
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            String name = username.getText().trim();
            if (name.isEmpty() || password.getText().isEmpty()) {
                error.setText("Enter both a username and a password to continue.");
                error.setVisible(true);
                error.setManaged(true);
                return; // stop here; no session change on invalid input
            }
            // Demo only: take the local part of an email as the display name.
            String displayName = name.contains("@") ? name.substring(0, name.indexOf('@')) : name;
            session.signIn(displayName);
            updateProfileChip();
            hideSignIn();
            onSignIn.run(); // notify the controller
            showToast("Welcome back, " + displayName + "!");
        };
        Label submit = actionLabel("SIGN IN", "auth-submit");
        makeActionable(submit, "Sign in", attemptSignIn);
        password.setOnAction(event -> attemptSignIn.run()); // Enter key shortcut

        Label hint = new Label("DEMO ACCESS  ·  Use any email and password, e.g. demo@velvet.tv / velvet123");
        hint.getStyleClass().add("auth-hint");
        hint.setWrapText(true);

        VBox panel = new VBox(18,
                header,
                // authField pairs a caption Label with the actual input control.
                new VBox(14,
                        authField("EMAIL OR USERNAME", username),
                        authField("PASSWORD", password)),
                error, submit, hint);
        styleAuthPanel(panel);
        showAuthPanel(panel);
        username.requestFocus(); // users can type immediately
    }

    /** Shows the signed-in account panel, or falls back to sign-in if no user. */
    private void showAccount() {
        if (signInOverlay != null) return;
        String user = session.currentUser();
        if (user == null) {
            showSignIn();
            return;
        }

        Label kicker = new Label("YOUR ACCOUNT");
        kicker.getStyleClass().add("player-eyebrow");
        Label heading = new Label("SIGNED IN");
        heading.getStyleClass().add("mylist-heading");
        Label close = actionLabel("CLOSE  ×", "player-close");
        makeActionable(close, "Close account", this::hideSignIn);
        HBox header = new HBox(14, new VBox(4, kicker, heading), spacer(), close);
        header.setAlignment(Pos.CENTER_LEFT);

        Label name = new Label(user);
        name.getStyleClass().add("account-name");
        Label detail = new Label("VIP MEMBER  ·  DEMO SESSION — your favourites stay saved on this device.");
        detail.getStyleClass().add("auth-hint");
        detail.setWrapText(true);

        Label signOut = actionLabel("SIGN OUT", "auth-submit");
        makeActionable(signOut, "Sign out", () -> {
            onSoundEffect.accept(SoundManager.Effect.CLICK);
            session.signOut();
            updateProfileChip(); // chip returns to "SIGN IN"
            hideSignIn();
            showToast("You have signed out.");
        });

        VBox panel = new VBox(18, header, name, detail, signOut);
        styleAuthPanel(panel);
        showAuthPanel(panel);
    }

    /** Applies the shared size/padding styling used by both auth panels. */
    private static void styleAuthPanel(VBox panel) {
        panel.getStyleClass().add("mylist-card");
        panel.setPadding(new Insets(26, 30, 30, 30));
        panel.setPrefWidth(440);
        panel.setMaxWidth(460);
        panel.setAlignment(Pos.CENTER_LEFT);
    }

    /** Wraps an auth panel in a dismissible scrim and fades it onto the root. */
    private void showAuthPanel(VBox panel) {
        Region scrim = new Region();
        scrim.getStyleClass().add("player-scrim");
        scrim.setOnMouseClicked(event -> hideSignIn());
        signInOverlay = new StackPane(scrim, panel);
        signInOverlay.getStyleClass().add("player-overlay");
        StackPane.setMargin(panel, new Insets(30));
        root.getChildren().add(signInOverlay);
        FadeTransition fade = new FadeTransition(Duration.millis(200), signInOverlay);
        fade.setFromValue(0);
        fade.setToValue(1);
        fade.play();
    }

    /** Removes the sign-in/account overlay; safe to call when it is absent. */
    private void hideSignIn() {
        if (signInOverlay == null) return;
        root.getChildren().remove(signInOverlay);
        signInOverlay = null;
    }

    /**
     * Displays a transient bottom-centred notification.
     *
     * <p>A {@link SequentialTransition} runs fade-in (180ms), hold (2.4s) and
     * fade-out (320ms) in order; the toast box removes itself from the root
     * when the last step finishes.</p>
     */
    private void showToast(String message) {
        Label toast = new Label(message);
        toast.getStyleClass().add("auth-toast");
        StackPane toastBox = new StackPane(toast);
        // Transparent to the mouse so it cannot block clicks while visible.
        toastBox.setPickOnBounds(false);
        StackPane.setAlignment(toastBox, Pos.BOTTOM_CENTER);
        StackPane.setMargin(toastBox, new Insets(0, 0, 42, 0));
        root.getChildren().add(toastBox);

        FadeTransition fadeIn = new FadeTransition(Duration.millis(180), toastBox);
        fadeIn.setFromValue(0);
        fadeIn.setToValue(1);
        PauseTransition hold = new PauseTransition(Duration.seconds(2.4));
        FadeTransition fadeOut = new FadeTransition(Duration.millis(320), toastBox);
        fadeOut.setFromValue(1);
        fadeOut.setToValue(0);
        fadeOut.setOnFinished(event -> root.getChildren().remove(toastBox));
        new SequentialTransition(fadeIn, hold, fadeOut).play();
    }

    /** Pairs a caption label with a text input (works for TextField/PasswordField). */
    private static VBox authField(String caption, javafx.scene.control.TextInputControl field) {
        Label label = new Label(caption);
        label.getStyleClass().add("auth-caption");
        return new VBox(7, label, field);
    }

    /**
     * Sizes posters so exactly {@link #VISIBLE_CARDS} fit across a row. The row
     * itself stops after five cards, so a sixth thumbnail never peeks in on
     * wide screens; the remaining titles stay reachable by scrolling the row.
     */
    private void resizeRows(double catalogWidth) {
        if (catalogWidth <= 0) return; // nothing laid out yet
        // Subtract the catalogue's own padding before dividing the space.
        double available = Math.max(0, catalogWidth - catalog.getPadding().getLeft() - catalog.getPadding().getRight());
        double fullRowWidth = MAX_CARD_WIDTH * VISIBLE_CARDS + CARD_GAP * (VISIBLE_CARDS - 1);
        // Never grow past the ideal five-card width; shrink on narrow windows.
        double rowWidth = Math.min(available, fullRowWidth);
        // 112px floor prevents unreadably thin cards; gaps are removed first.
        double cardWidth = Math.max(112,
                (rowWidth - CARD_GAP * (VISIBLE_CARDS - 1)) / VISIBLE_CARDS);
        for (CategoryRow row : categoryRows) {
            row.scroll.setPrefWidth(rowWidth);
            row.scroll.setMaxWidth(rowWidth);
            for (MovieCard card : row.cards) {
                // Card children are positional: 0 = poster frame, 1 = title,
                // 2 = meta. The ImageView is found inside the frame by type
                // because badges/ranks/play glyph are also children there.
                card.container.setPrefWidth(cardWidth);
                StackPane posterFrame = (StackPane) card.container.getChildren().get(0);
                posterFrame.setPrefWidth(cardWidth);
                posterFrame.setPrefHeight(cardWidth * 9 / 16);
                Node posterNode = posterFrame.getChildren().stream()
                        .filter(ImageView.class::isInstance)
                        .findFirst().orElse(null);
                if (posterNode instanceof ImageView poster) {
                    poster.setFitWidth(cardWidth);
                    poster.setFitHeight(cardWidth * 9 / 16);
                }
                Label title = (Label) card.container.getChildren().get(1);
                title.setPrefWidth(cardWidth);
                title.setMaxWidth(cardWidth);
            }
        }
    }

    /**
     * Scrolls the page so the named category section sits at the top.
     * vvalue is a 0-1 fraction of the scrollable height, hence the division.
     */
    private void scrollToCategory(String name) {
        Node section = categorySections.get(name);
        if (section == null || mainScroll == null) return;
        double contentHeight = catalog.getBoundsInLocal().getHeight();
        if (contentHeight <= 0) return;
        double y = section.getBoundsInParent().getMinY();
        double scrollableHeight = Math.max(1, contentHeight - mainScroll.getViewportBounds().getHeight());
        mainScroll.setVvalue(clamp(y / scrollableHeight, 0, 1));
    }

    /**
     * Derives the active nav link from the page's scroll position.
     *
     * <p>Iterating the LinkedHashMap in insertion order means the last section
     * whose top has passed the viewport becomes active; the 100px tolerance
     * makes the switch happen slightly before a heading leaves the screen. At
     * the very bottom the final category is forced active, avoiding an
     * out-of-date highlight when there is not enough content below it.</p>
     */
    private void updateNavigationSelection() {
        if (mainScroll == null || categorySections.isEmpty()) return;
        double scrollableHeight = Math.max(0,
                catalog.getBoundsInLocal().getHeight() - mainScroll.getViewportBounds().getHeight());
        double visibleTop = mainScroll.getVvalue() * scrollableHeight;
        String active = "DISCOVER";
        for (Map.Entry<String, Node> entry : categorySections.entrySet()) {
            if (entry.getValue().getBoundsInParent().getMinY() <= visibleTop + 100) {
                active = entry.getKey();
            }
        }
        if (scrollableHeight > 0 && mainScroll.getVvalue() >= 0.999) {
            String last = null;
            for (String name : categorySections.keySet()) last = name;
            if (last != null) active = last;
        }
        applyNavSelection(active);
    }

    /** Applies/removes the selected style on navigation labels by name. */
    private void applyNavSelection(String name) {
        for (Map.Entry<String, Label> entry : navigationLabels.entrySet()) {
            boolean selected = entry.getKey().equals(name);
            entry.getValue().getStyleClass().remove("nav-link-selected");
            if (selected) {
                entry.getValue().getStyleClass().add("nav-link-selected");
            }
        }
    }

    /**
     * Advances a row by exactly one card by converting a pixel offset into a
     * fraction of the scrollable range (hvalue is always between 0 and 1).
     * The spacing is included so cards do not end up half-scrolled.
     */
    private static void scrollByCard(ScrollPane scroll, HBox cards, int direction) {
        double contentWidth = cards.getBoundsInLocal().getWidth();
        double viewportWidth = scroll.getViewportBounds().getWidth();
        double range = contentWidth - viewportWidth;
        if (range <= 0) return; // nothing to scroll
        double cardWidth = cards.getChildren().isEmpty()
                ? MAX_CARD_WIDTH : cards.getChildren().getFirst().getBoundsInLocal().getWidth();
        double delta = (cardWidth + cards.getSpacing()) / range;
        scroll.setHvalue(clamp(scroll.getHvalue() + direction * delta, 0, 1));
    }

    /** Creates a navigation label, optionally pre-selected. */
    private static Label navLabel(String text, boolean selected) {
        Label label = new Label(text);
        label.getStyleClass().add("nav-link");
        if (selected) label.getStyleClass().add("nav-link-selected");
        return label;
    }

    /** Creates a label with the given CSS class, used for all fake buttons. */
    private static Label actionLabel(String text, String styleClass) {
        Label label = new Label(text);
        label.getStyleClass().add(styleClass);
        return label;
    }

    /**
     * Turns a plain Label into an accessible, keyboard-operable button.
     *
     * <p>Setting AccessibleRole.BUTTON plus focus traversal gives screen-reader
     * and keyboard users the same affordance a real Button would provide; the
     * mouse handler is on MOUSE_PRESSED so a drag starting on the label does
     * not accidentally trigger the action. Enter and Space are consumed to
     * stop them bubbling to the global shortcuts in the constructor.</p>
     */
    private static void makeActionable(Label label, String accessibleText, Runnable action) {
        label.setAccessibleRole(AccessibleRole.BUTTON);
        label.setAccessibleText(accessibleText);
        label.setFocusTraversable(true);
        label.setOnMousePressed(event -> action.run());
        label.setOnKeyPressed(event -> {
            if (event.getCode() == javafx.scene.input.KeyCode.ENTER
                    || event.getCode() == javafx.scene.input.KeyCode.SPACE) {
                action.run();
                event.consume();
            }
        });
    }

    /** Small pill used for year/genre/trailer metadata in the hero. */
    private static Label detailChip(String text) {
        Label label = new Label(text);
        label.getStyleClass().add("detail-chip");
        return label;
    }

    /** Invisible HBox grower that pushes following nodes to the far side. */
    private static Region spacer() {
        Region region = new Region();
        HBox.setHgrow(region, Priority.ALWAYS);
        return region;
    }

    /**
     * True when an event target is the given container or one of its children.
     * Walking up getParent() is necessary because a click on a nested label
     * does not report the outer preview as its target.
     */
    private static boolean within(Node container, Object target) {
        if (container == null) return false;
        Node node = target instanceof Node candidate ? candidate : null;
        while (node != null) {
            if (node == container) return true;
            node = node.getParent();
        }
        return false;
    }

    /**
     * Finds the visible movie card under a scene coordinate, checking the row
     * viewport first so a card scrolled out of view cannot be picked.
     */
    private MovieCard cardAt(double sceneX, double sceneY) {
        for (CategoryRow row : categoryRows) {
            if (!row.section.isVisible()) continue; // filtered-out section
            Bounds viewport = row.scroll.localToScene(row.scroll.getBoundsInLocal());
            if (!viewport.contains(sceneX, sceneY)) continue; // outside this row
            for (MovieCard card : row.cards) {
                if (!card.container.isVisible()) continue; // filtered-out card
                Bounds bounds = card.container.localToScene(card.container.getBoundsInLocal());
                if (bounds.contains(sceneX, sceneY)) return card;
            }
        }
        return null;
    }

    /** Constrains a value to [minimum, maximum]; used by every scroll/seek helper. */
    private static double clamp(double value, double minimum, double maximum) {
        return Math.max(minimum, Math.min(maximum, value));
    }

    /**
     * Spins the two orbit circles in opposite directions while the core pulses.
     *
     * <p>LINEAR interpolator gives constant-speed rotation; the cycle count is
     * infinite, so closePlayer() must stop this timeline explicitly.</p>
     */
    private void startLoadingAnimation(Circle orbitA, Circle orbitB, Circle core) {
        orbitA.setRotate(0);
        orbitB.setRotate(0);
        // Reset angles so a re-opened player always starts from the same pose.
        loadingAnimation = new Timeline(
                new KeyFrame(Duration.ZERO,
                        new KeyValue(orbitA.rotateProperty(), 0, Interpolator.LINEAR),
                        new KeyValue(orbitB.rotateProperty(), 0, Interpolator.LINEAR),
                        new KeyValue(core.scaleXProperty(), 0.8),
                        new KeyValue(core.scaleYProperty(), 0.8)),
                new KeyFrame(Duration.seconds(2.4),
                        new KeyValue(orbitA.rotateProperty(), 360, Interpolator.LINEAR),
                        new KeyValue(orbitB.rotateProperty(), -360, Interpolator.LINEAR),
                        new KeyValue(core.scaleXProperty(), 1.3),
                        new KeyValue(core.scaleYProperty(), 1.3))
        );
        loadingAnimation.setCycleCount(Timeline.INDEFINITE);
        loadingAnimation.play();
    }

    /**
     * An immutable tuple pairing a film with its rendered card node. A record is
     * ideal here: three fields, no behaviour, and component accessors
     * ({@code movie()}, {@code container()}) replace boilerplate getters.
     */
    private record MovieCard(Movie movie, VBox container) {}

    /**
     * Groups the three pieces every movie row needs: the whole section (shown
     * or hidden by search), the row's own horizontal scroller, and its cards
     * (resized, searched and navigated by the helpers above).
     */
    private record CategoryRow(
            VBox section,
            ScrollPane scroll,
            List<MovieCard> cards
    ) {}
}
