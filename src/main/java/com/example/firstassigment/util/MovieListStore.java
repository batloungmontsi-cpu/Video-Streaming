package com.example.firstassigment.util;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.prefs.Preferences;

/**
 * Persists the user's "My List" between runs using the JDK {@link Preferences}
 * store (a small platform-provided key/value database, no external library).
 *
 * <p>Only YouTube ids are written, so the catalogue stays the single source of
 * truth for titles, posters and trailers. A {@link LinkedHashSet} is used in
 * memory so insertion order is preserved when the list is displayed.</p>
 */
public final class MovieListStore {
    // One comma-separated preference holds all ids, e.g. "id1,id2,id3".
    private static final String PREFERENCE_KEY = "saved-movie-ids";
    private final Preferences preferences = Preferences.userNodeForPackage(MovieListStore.class);
    private final Set<String> movieIds = new LinkedHashSet<>();

    /**
     * Loads any previously saved ids, ignoring blank entries from old saves.
     * Splitting an empty string yields one empty token, hence the isBlank check.
     */
    public MovieListStore() {
        String stored = preferences.get(PREFERENCE_KEY, "");
        for (String id : stored.split(",")) {
            if (!id.isBlank()) movieIds.add(id);
        }
    }

    /**
     * Adds the id if absent, removes it if present, then flushes to preferences.
     * The boolean result tells the caller whether the film is now saved, so the
     * preview label can immediately flip between "MY LIST" and "IN MY LIST".
     */
    public boolean toggle(String movieId) {
        if (!movieIds.remove(movieId)) movieIds.add(movieId);
        preferences.put(PREFERENCE_KEY, String.join(",", movieIds));
        return movieIds.contains(movieId);
    }

    /** Returns true when this trailer id is currently in the saved list. */
    public boolean contains(String movieId) {
        return movieIds.contains(movieId);
    }

    /** Returns an unmodifiable snapshot so callers cannot edit internal state. */
    public Set<String> movieIds() {
        return Set.copyOf(movieIds);
    }
}
