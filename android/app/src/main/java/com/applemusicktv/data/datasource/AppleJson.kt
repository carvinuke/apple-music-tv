package com.applemusicktv.data.datasource

import com.applemusicktv.data.network.AlbumDto
import com.applemusicktv.data.network.ArtistDto
import com.applemusicktv.data.network.CuratorDto
import com.applemusicktv.data.network.PlaylistDto
import com.applemusicktv.data.network.SearchHitDto
import com.applemusicktv.data.network.SearchResponse
import com.applemusicktv.data.network.SongDto

/**
 * Maps Apple's untyped resource JSON (`{ id, type, attributes, relationships }`) onto the app's DTOs.
 *
 * Artist `views` and bubble search both return lists that MIX resource types, and one odd field on one
 * item would sink a whole typed Moshi parse. Reading the raw maps means a bad item is skipped instead.
 */
internal object AppleJson {

    /** The well-formed entries of a `{ "data": [...] }` node, without repeats (ids key the UI's lists,
     *  where a duplicate would crash); empty when the node is absent. */
    fun items(node: Any?): List<Map<*, *>> =
        ((node as? Map<*, *>)?.get("data") as? List<*>)?.filterIsInstance<Map<*, *>>().orEmpty()
            .distinctBy { it["type"] to it["id"] }

    private fun Map<*, *>.map(key: String) = this[key] as? Map<*, *>
    private fun Map<*, *>.str(key: String) = this[key] as? String
    private fun Map<*, *>.attrs() = map("attributes")
    private fun Map<*, *>.relId(rel: String) = items(map("relationships")?.get(rel)).firstOrNull()?.str("id")

    private fun resolved(url: String?, size: Int): String? = url
        ?.replace("{w}", "$size")?.replace("{h}", "$size")?.replace("{f}", "jpg")

    fun song(n: Map<*, *>): SongDto? {
        val a = n.attrs() ?: return null
        return SongDto(
            id             = n.str("id") ?: return null,
            type           = n.str("type") ?: "songs",
            title          = a.str("name") ?: "",
            artistName     = a.str("artistName") ?: "",
            artistId       = n.relId("artists"),
            albumId        = n.relId("albums"),
            albumName      = a.str("albumName") ?: "",
            durationMs     = (a["durationInMillis"] as? Number)?.toLong() ?: 0L,
            popularity     = (a["popularity"] as? Number)?.toDouble(),
            artworkUrl     = a.map("artwork")?.str("url"),
            artworkBgColor = a.map("artwork")?.str("bgColor"),
            previewUrl     = ((a["previews"] as? List<*>)?.firstOrNull() as? Map<*, *>)?.str("url"),
            previewHlsUrl  = null,
            hasLyrics      = a["hasLyrics"] as? Boolean ?: false,
            trackNumber    = (a["trackNumber"] as? Number)?.toInt(),
            genreNames     = (a["genreNames"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
            isVocalAttenuationAllowed = a["isVocalAttenuationAllowed"] as? Boolean ?: true,
        )
    }

    /** Albums, and playlists where the caller renders them as album cards (curator as the subtitle). */
    fun album(n: Map<*, *>): AlbumDto? {
        val a = n.attrs() ?: return null
        return AlbumDto(
            id             = n.str("id") ?: return null,
            title          = a.str("name") ?: "",
            artistName     = a.str("artistName") ?: a.str("curatorName") ?: "",
            artworkUrl     = a.map("artwork")?.str("url"),
            type           = n.str("type") ?: "albums",
            artworkBgColor = a.map("artwork")?.str("bgColor"),
            releaseDate    = a.str("releaseDate"),
            trackCount     = (a["trackCount"] as? Number)?.toInt() ?: 0,
            genreNames     = (a["genreNames"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
        )
    }

    fun artist(n: Map<*, *>): ArtistDto? {
        val a = n.attrs() ?: return null
        return ArtistDto(
            id         = n.str("id") ?: return null,
            name       = a.str("name") ?: "",
            artworkUrl = a.map("artwork")?.str("url"),
            genreNames = (a["genreNames"] as? List<*>)?.filterIsInstance<String>().orEmpty(),
        )
    }

    fun playlist(n: Map<*, *>): PlaylistDto? {
        val a = n.attrs() ?: return null
        return PlaylistDto(
            id             = n.str("id") ?: return null,
            name           = a.str("name") ?: "",
            curatorName    = a.str("curatorName") ?: "",
            artworkUrl     = resolved(a.map("artwork")?.str("url"), 500),
            artworkBgColor = a.map("artwork")?.str("bgColor"),
            description    = a.map("description")?.str("short"),
            playlistType   = a.str("playlistType"),
        )
    }

    private val MULTIROOM_ID = Regex("""multi-?rooms?/(\d+)""")

    /** Curators, plus the editorial items that link to a multiroom (the only kind we have a page for). */
    fun curator(n: Map<*, *>): CuratorDto? {
        val a = n.attrs() ?: return null
        val type = n.str("type")
        if (type == "editorial-items") {
            val link = a.map("link")
            if (link?.str("feature") != "multirooms") return null
            val art = a.map("editorialArtwork")
            return CuratorDto(
                id         = MULTIROOM_ID.find(link.str("url") ?: a.str("url") ?: "")?.groupValues?.get(1) ?: return null,
                name       = a.map("editorialNotes")?.str("name") ?: a.str("name") ?: "Unknown",
                kind       = "multiroom",
                isApple    = false,
                artworkUrl = resolved((art?.map("subscriptionCover") ?: art?.map("brandLogo"))?.str("url"), 400),
            )
        }
        val isApple = type == "apple-curators"
        return CuratorDto(
            id         = n.str("id") ?: return null,
            name       = a.str("name") ?: "Unknown",
            kind       = if (isApple) "apple-curator" else "curator",
            isApple    = isApple,
            artworkUrl = resolved(a.map("artwork")?.str("url"), 400),
        )
    }

    /** One entry of the mixed "top" bubble; null for types the app has no page or player for. */
    private fun hit(n: Map<*, *>): SearchHitDto? = when (n.str("type")) {
        "songs", "music-videos" -> song(n)?.let { SearchHitDto(song = it) }
        "albums"                -> album(n)?.let { SearchHitDto(album = it) }
        "artists"               -> artist(n)?.let { SearchHitDto(artist = it) }
        "playlists"             -> playlist(n)?.let { SearchHitDto(playlist = it) }
        "curators", "apple-curators", "editorial-items" -> curator(n)?.let { SearchHitDto(curator = it) }
        else -> null
    }

    /**
     * A `with=serverBubbles` search payload. Groups are keyed in the singular (`song`, `album`, …) and
     * each is already ranked by Apple, so order is preserved throughout.
     */
    fun search(raw: Map<*, *>): SearchResponse {
        val r = raw.map("results") ?: emptyMap<String, Any>()
        // Editorial pages turn up under several bubbles (curator, category, top…), so collect by type.
        val curators = r.values.flatMap(::items)
            .filter { it.str("type") in setOf("curators", "apple-curators", "editorial-items") }
            .mapNotNull(::curator)
            .distinctBy { it.kind to it.id }
            .sortedByDescending { it.kind == "multiroom" }
        return SearchResponse(
            top       = items(r["top"]).mapNotNull(::hit),
            songs     = items(r["song"]).mapNotNull(::song),
            albums    = items(r["album"]).mapNotNull(::album),
            artists   = items(r["artist"]).mapNotNull(::artist),
            playlists = items(r["playlist"]).mapNotNull(::playlist),
            curators  = curators,
        )
    }
}
