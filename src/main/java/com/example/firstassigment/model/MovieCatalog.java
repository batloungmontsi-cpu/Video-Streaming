package com.example.firstassigment.model;

import java.util.List;

/**
 * Hard-coded demo catalogue supplied with the assignment. It contains three
 * genres with eight films each, satisfying the "3+ categories, 8+ videos" rule.
 *
 * <p>Making this a small factory keeps the data out of the UI and means the
 * view can be rebuilt from any source (file, API) later without changes. The
 * private {@link #movie} helper removes repetition from the long data list.</p>
 */
public final class MovieCatalog {
    // Utility class: prevent instantiation with a private constructor.
    private MovieCatalog() {}

    /**
     * Returns the three genre categories in display order.
     *
     * @return an immutable list of categories, each holding eight movies
     */
    public static List<MovieCategory> categories() {
        return List.of(
                new MovieCategory("Sci-Fi & Fantasy", "Worlds beyond the ordinary.", "#8d7aff", List.of(
                        movie("Dune", "2021", "Sci-Fi", "On a desert planet, a gifted young heir is drawn into a destiny bigger than himself.", "n9xhJrPXop4", "TOP 10"),
                        movie("Interstellar", "2014", "Sci-Fi", "A team of explorers ventures beyond this galaxy to secure a future for humanity.", "zSWdZVtXT7E", ""),
                        movie("Inception", "2010", "Sci-Fi", "A skilled thief enters the world of dreams for one impossible final job.", "YoHD9XEInc0", ""),
                        movie("The Matrix", "1999", "Sci-Fi", "A programmer discovers the reality he knows is only the beginning of the story.", "vKQi3bBA1y8", ""),
                        movie("Avatar: The Way of Water", "2022", "Fantasy", "The Sully family finds a new home and a new ocean world to protect.", "d9MyW72ELq0", "NEW"),
                        movie("Across the Spider-Verse", "2023", "Fantasy", "Miles Morales swings into a multiverse-spanning adventure.", "shW9i6k8cB0", ""),
                        movie("Everything Everywhere All at Once", "2022", "Fantasy", "An unlikely hero explores countless lives to save the one she loves.", "wxN1T1uxQ2g", ""),
                        movie("Blade Runner 2049", "2017", "Sci-Fi", "A new blade runner uncovers a secret that could change the future.", "gCcx85zbxz4", "")
                )),
                new MovieCategory("Action & Adventure", "Big-screen thrills and bold escapes.", "#ff7d67", List.of(
                        movie("The Batman", "2022", "Action", "A young Batman follows a trail of clues through a city that has lost its way.", "mqqft2x_Aa4", ""),
                        movie("Spider-Man: No Way Home", "2021", "Action", "Peter Parker's world turns upside down when the multiverse opens.", "JfVOs4VSpmA", "TOP 10"),
                        movie("John Wick: Chapter 4", "2023", "Action", "John Wick faces his most formidable opponents across the globe.", "qEVUtrk8_B4", ""),
                        movie("Mission: Impossible – Dead Reckoning", "2023", "Action", "Ethan Hunt races to stop a powerful new threat from changing the world.", "avz06PDqDbM", ""),
                        movie("Black Panther: Wakanda Forever", "2022", "Adventure", "Wakanda comes together to protect its people and write a new chapter.", "RlOB3UALvrQ", ""),
                        movie("The Dark Knight", "2008", "Action", "Batman faces a brilliant adversary who brings chaos to Gotham.", "EXeTwQWrcwY", ""),
                        movie("Top Gun: Maverick", "2022", "Action", "Maverick returns to train a new generation for a mission unlike any other.", "qSqVVswa420", "NEW"),
                        movie("Gladiator", "2000", "Adventure", "A betrayed general rises from the arena to challenge an empire.", "owK1qxDselE", "")
                )),
                new MovieCategory("Drama & Romance", "Stories that stay with you.", "#42c6a5", List.of(
                        movie("La La Land", "2016", "Drama", "An aspiring actor and a jazz musician chase their dreams in Los Angeles.", "0pdqf4P9MB8", ""),
                        movie("Little Women", "2019", "Drama", "The March sisters grow up, fall in love and find their own way forward.", "AST2-4db4ic", ""),
                        movie("The Pursuit of Happyness", "2006", "Drama", "A devoted father keeps moving forward against impossible odds.", "DMOBlEcRuw8", ""),
                        movie("A Star Is Born", "2018", "Drama", "A musician helps a rising singer find her voice and face the spotlight.", "nSbzyEJ8X9E", ""),
                        movie("The Shawshank Redemption", "1994", "Drama", "An unlikely friendship offers hope inside the walls of Shawshank.", "6hB3S9bIaco", "TOP 10"),
                        movie("Titanic", "1997", "Romance", "Two young people meet aboard a ship on its unforgettable maiden voyage.", "2e-eXJ6HgkQ", ""),
                        movie("Oppenheimer", "2023", "Drama", "A brilliant physicist faces the consequences of changing the course of history.", "uYPbbksJxIg", "NEW"),
                        movie("The Notebook", "2004", "Romance", "A lifelong love story is remembered through a handwritten journal.", "yDJIcYE32NU", "")
                ))
        );
    }

    /** Convenience factory so each catalogue line stays short and readable. */
    private static Movie movie(String title, String year, String genre, String synopsis, String youtubeId, String badge) {
        return new Movie(title, year, genre, synopsis, youtubeId, badge);
    }
}
