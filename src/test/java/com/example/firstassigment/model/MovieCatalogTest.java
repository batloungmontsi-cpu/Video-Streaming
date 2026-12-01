package com.example.firstassigment.model;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for the hard-coded catalogue. These protect the assignment rules
 * (3+ categories, 8+ films each, unique valid YouTube ids) from regressions.
 */
class MovieCatalogTest {
    /** Guarantees the "at least three categories of at least eight videos" requirement. */
    @Test
    void catalogHasAtLeastThreeCategoriesWithEightMoviesEach() {
        var categories = MovieCatalog.categories();

        assertTrue(categories.size() >= 3, "The catalog needs at least three categories");
        categories.forEach(category ->
                assertTrue(category.movies().size() >= 8,
                        () -> category.name() + " needs at least eight movies"));
    }

    /**
     * Checks that every movie has the fields the UI needs, that badges are
     * limited to NEW/TOP 10, and that no two films share a trailer id.
     */
    @Test
    void everyMovieHasCompleteDisplayDetailsAndAValidYoutubeVideoId() {
        Set<String> videoIds = new HashSet<>();

        MovieCatalog.categories().forEach(category -> category.movies().forEach(movie -> {
            assertFalse(movie.title().isBlank(), "Movie title must not be blank");
            assertFalse(movie.year().isBlank(), movie.title() + " needs a year");
            assertFalse(movie.genre().isBlank(), movie.title() + " needs a genre");
            assertFalse(movie.synopsis().isBlank(), movie.title() + " needs a synopsis");
            assertTrue(movie.badge().isBlank() || movie.badge().equals("NEW") || movie.badge().equals("TOP 10"),
                    movie.title() + " should only use a badge when it adds useful information");
            assertTrue(movie.youtubeId().matches("[A-Za-z0-9_-]{11}"),
                    movie.title() + " must have an 11-character YouTube video ID");
            assertTrue(videoIds.add(movie.youtubeId()),
                    movie.title() + " must not reuse another movie's trailer ID");
            assertTrue(movie.thumbnailUrl().contains("/" + movie.youtubeId() + "/"),
                    movie.title() + " thumbnail must use its YouTube trailer ID");
            assertTrue(movie.thumbnailUrl().endsWith("/mqdefault.jpg"),
                    movie.title() + " thumbnail should use a 16:9 image");
        }));

        assertEquals(24, videoIds.size(), "Expected 24 unique movie trailer IDs");
    }
}
