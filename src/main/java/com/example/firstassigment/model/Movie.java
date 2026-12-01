package com.example.firstassigment.model;

/**
 * Immutable description of a single film in the catalogue.
 *
 * <p>A record is used deliberately: {@code title}, {@code year}, {@code genre},
 * {@code synopsis}, {@code youtubeId} and {@code badge} are final component
 * accessors, so a movie cannot be changed after it is created. This keeps the
 * catalogue thread-safe and makes it clear that the YouTube id is the only
 * piece of data needed to reach both the artwork and the trailer.</p>
 *
 * <p>No poster or video bytes are stored in the project: both images and the
 * trailer itself are streamed from YouTube using {@link #youtubeId()}.</p>
 */
public record Movie(
        String title,
        String year,
        String genre,
        String synopsis,
        String youtubeId,
        String badge
) {
    /**
     * Builds the thumbnail URL from the video id. The {@code mqdefault.jpg}
     * variant is a 320x180 (16:9) still, which is exactly the shape of a poster
     * card, so no letterboxing is needed.
     */
    public String thumbnailUrl() {
        return "https://img.youtube.com/vi/" + youtubeId + "/mqdefault.jpg";
    }

    /**
     * Builds the large backdrop URL used behind the hero banner. If the
     * maximum-resolution image is unavailable, the view falls back to the
     * thumbnail URL above.
     */
    public String heroImageUrl() {
        return "https://img.youtube.com/vi/" + youtubeId + "/maxresdefault.jpg";
    }
}
