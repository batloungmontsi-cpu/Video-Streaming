package com.example.firstassigment.model;

import java.util.List;

/**
 * A labelled row of films (a genre) plus the accent colour used to theme its
 * posters and hover effects.
 *
 * <p>The record groups the four values the view needs for one horizontal row:
 * the visible name, a short description, a CSS colour string and the movies.
 * It is part of the model layer, so it knows nothing about JavaFX controls.</p>
 */
public record MovieCategory(String name, String description, String accent, List<Movie> movies) {
    /**
     * Compact constructor: copies the incoming list so a caller cannot later
     * mutate the catalogue through the list it passed in. This is a defensive
     * copy, a standard immutable-object technique.
     */
    public MovieCategory {
        movies = List.copyOf(movies);
    }
}
