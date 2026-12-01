package com.example.firstassigment.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * Tests for the two immutable model records: defensive copying of a category's
 * movie list, and URL construction from a YouTube video id.
 */
class MovieCategoryTest {
    /** A mutable source list must not be able to change a category after construction. */
    @Test
    void categoryCopiesItsMovieListDefensively() {
        List<Movie> source = new ArrayList<>();
        source.add(sampleMovie());

        MovieCategory category = new MovieCategory("Sci-Fi", "Description", "#8d7aff", source);
        source.clear();

        assertEquals(1, category.movies().size());
        assertThrows(UnsupportedOperationException.class, () -> category.movies().clear());
    }

    /** The poster and hero endpoints must both be derived from the same video id. */
    @Test
    void movieBuildsPosterAndHeroUrlsFromItsVideoId() {
        Movie movie = sampleMovie();

        assertEquals("https://img.youtube.com/vi/abcdefghijk/mqdefault.jpg", movie.thumbnailUrl());
        assertEquals("https://img.youtube.com/vi/abcdefghijk/maxresdefault.jpg", movie.heroImageUrl());
    }

    /** Small fixture so the tests do not depend on the real catalogue data. */
    private static Movie sampleMovie() {
        return new Movie("Sample", "2024", "Sci-Fi", "A short synopsis.", "abcdefghijk", "");
    }
}
