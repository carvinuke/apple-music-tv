package com.applemusicktv.data

import com.applemusicktv.data.datasource.AppleJson
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppleJsonTest {

    private fun parse(json: String): Map<String, Any> = Moshi.Builder().build()
        .adapter<Map<String, Any>>(Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java))
        .fromJson(json)!!

    private fun item(type: String, id: String, attrs: String) = """{"id":"$id","type":"$type","attributes":{$attrs}}"""

    private val song = item("songs", "1", """"name":"Song","artistName":"Band","albumName":"LP","durationInMillis":200040""")
    private val album = item("albums", "2", """"name":"LP","artistName":"Band","releaseDate":"2020-03-20","trackCount":14""")
    private val artist = item("artists", "3", """"name":"Band","artwork":{"url":"https://a/{w}x{h}bb.{f}"}""")
    private val playlist = item("playlists", "pl.4", """"name":"Hits","curatorName":"Apple Music"""")
    private val multiroom = item(
        "editorial-items", "99",
        """"link":{"feature":"multirooms","url":"https://music.apple.com/us/multi-room/555"},"editorialNotes":{"name":"The Sounds of F1"}""",
    )
    private val curator = item("curators", "6", """"name":"Formula 1"""")

    @Test
    fun `bubble search is mapped with Apple's order kept`() {
        val r = AppleJson.search(parse("""{"results":{
            "top":{"data":[$song,$artist,$album,$playlist]},
            "song":{"data":[$song]}, "album":{"data":[$album]},
            "artist":{"data":[$artist]}, "playlist":{"data":[$playlist]}
        }}"""))

        assertEquals("Song", r.top[0].song?.title)
        assertEquals("Band", r.top[1].artist?.name)
        assertEquals("LP", r.top[2].album?.title)
        assertEquals("Hits", r.top[3].playlist?.name)
        assertEquals(200040L, r.songs.single().durationMs)
        assertEquals(14, r.albums.single().trackCount)
        assertEquals("pl.4", r.playlists.single().id)
        assertEquals("3", r.artists.single().id)
    }

    @Test
    fun `editorial pages are collected from any bubble, multirooms first and once each`() {
        val r = AppleJson.search(parse("""{"results":{
            "top":{"data":[$multiroom,$curator]}, "curator":{"data":[$curator]}, "category":{"data":[$multiroom]}
        }}"""))

        assertEquals(listOf("multiroom" to "555", "curator" to "6"), r.curators.map { it.kind to it.id })
        assertEquals("The Sounds of F1", r.curators.first().name)
    }

    @Test
    fun `entries the app can't show, or that are malformed or repeated, are skipped`() {
        val station = item("stations", "ra.1", """"name":"Radio"""")
        val article = item("editorial-items", "7", """"link":{"feature":"article","url":"https://x/1"}""")
        val r = AppleJson.search(parse("""{"results":{
            "top":{"data":[$station,$article,{"id":"8","type":"songs"},"junk",$song]},
            "song":{"data":[$song,$song]}
        }}"""))

        assertEquals("1", r.top.single().song?.id)
        assertEquals(1, r.songs.size)
        assertTrue(r.curators.isEmpty())
    }

    @Test
    fun `no results maps to an empty response`() {
        assertTrue(AppleJson.search(parse("""{"results":{}}""")).songs.isEmpty())
        assertTrue(AppleJson.items(null).isEmpty())
    }

    @Test
    fun `playlists used as album cards take the curator as subtitle`() {
        val dto = AppleJson.album(AppleJson.items(parse("""{"data":[$playlist]}""")).single())!!
        assertEquals("Apple Music", dto.artistName)
        assertEquals("playlists", dto.type)
        assertNull(dto.releaseDate)
    }
}
