package com.applemusicktv.data.model

/** A shelf on the artist page that opens as a full "see all" page. [view] is Apple's catalog view name. */
enum class ArtistSection(val view: String, val title: String) {
    TOP_SONGS("top-songs", "Top Songs"),
    MUSIC_VIDEOS("top-music-videos", "Music Videos"),
    ALBUMS("full-albums", "Albums"),
    SINGLES("singles", "Singles & EPs"),
    FEATURED("featured-albums", "Featured"),
    PLAYLISTS("playlists", "Playlists"),
    SIMILAR_ARTISTS("similar-artists", "Similar Artists");

    companion object {
        fun fromView(view: String?): ArtistSection? = entries.firstOrNull { it.view == view }
    }
}

/** One page of an [ArtistSection]. Only the list matching the section's type is filled. */
data class ArtistSectionPage(
    val songs:   List<Song>   = emptyList(),
    val albums:  List<Album>  = emptyList(),
    val artists: List<Artist> = emptyList(),
    /** Offset of the next page, or null when this was the last one. */
    val nextOffset: Int? = null,
)
