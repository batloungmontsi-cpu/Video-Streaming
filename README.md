# VELVET | Cinema Club

A JavaFX movie-streaming demo with a searchable catalog, genre-led collections,
responsive film rows, expandable movie previews, a persistent My List, sound feedback,
and an in-app YouTube trailer player with custom playback controls.

## Run

Use Java 21 and run the project with:

```shell
./mvnw javafx:run
```

On Windows, use `mvnw.cmd javafx:run`.

In IntelliJ IDEA, select **VELVET Cinema Club** in the run-configuration menu and
click **Run**. This shared Application configuration launches the JavaFX main class.

Trailer playback and poster thumbnails require an internet connection. The app serves
the embedded player page from a temporary loopback HTTP server so YouTube receives a
valid player origin; trailers are not stored in the project. The player supports
seeking, volume, mute, full screen, retry, and opening a trailer on YouTube. Press
Escape to leave full screen (or close the player when not full screen), or click
outside the player to close it, Space to play or pause, Left/Right
arrows to seek 5 seconds and Up/Down arrows to change volume by 5% while a trailer is
open, M to mute or unmute, arrow keys to move between movie cards, and `/` to focus search. Use the header sound toggle to mute
the interface sounds. Hover over a movie to preview its details or save it to My List.
