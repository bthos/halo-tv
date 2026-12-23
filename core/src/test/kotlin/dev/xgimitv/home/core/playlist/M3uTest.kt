package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.shelf.ShelfLink
import kotlin.test.Test
import kotlin.test.assertEquals

/** media-shelf AC-8, AC-10 (entry cap), AC-11 (no torrent addresses). */
class M3uTest {
    private fun parse(text: String) = M3uParser.parse(text.lineSequence())

    @Test
    fun parsesAMessyPlaylist() {
        val text = "\uFEFF#EXTM3U\r\n" +
            "#EXTINF:-1 tvg-name=\"La 1\" tvg-logo=\"http://logo/1.png\" group-title=\"Generalistas\",La 1 HD\r\n" +
            "http://host/1.m3u8\r\n" +
            "\r\n" +
            "junk line\r\n" +
            "#EXTINF:-1 group-title=\"Кино, сериалы\",Канал, второй\r\n" +
            "#EXTVLCOPT:http-user-agent=x\r\n" +
            "https://host/2.m3u8\r\n" +
            "#EXTINF:-1,Третий\r\n" +
            "rtsp://host/3\r\n" +
            "#EXTINF:-1,orphan without an address\r\n" +
            "#EXTINF:-1 tvg-logo=\"file:///sdcard/x.png\",Четвёртый\r\n" +
            "udp://@239.0.0.1:1234\r\n"

        assertEquals(
            listOf(
                Channel("La 1", "Generalistas", "http://logo/1.png", "http://host/1.m3u8"),
                Channel("Канал, второй", "Кино, сериалы", null, "https://host/2.m3u8"),
                Channel("Третий", "Без группы", null, "rtsp://host/3"),
                Channel("Четвёртый", "Без группы", null, "udp://@239.0.0.1:1234"),
            ),
            parse(text),
        )
    }

    @Test
    fun torrentAndFileAddressesAreDropped() {
        val addresses = listOf(
            "magnet:?xt=urn:btih:abc", "acestream://abc", "file:///system/etc/hosts",
            "intent://x#Intent;end", "content://media/1", "javascript:alert(1)",
        )
        assertEquals(emptyList(), parse(addresses.joinToString("\n") { "#EXTINF:-1,x\n$it" }))
    }

    @Test
    fun aHugePlaylistIsCapped() {
        // Endless input: the parser must stop reading at the limit, not collect everything first.
        val endless = generateSequence(0) { it + 1 }.flatMap { sequenceOf("#EXTINF:-1,c$it", "http://host/$it") }
        assertEquals(5000, M3uParser.parse(endless).size)
        assertEquals(listOf("c0", "c1", "c2"), M3uParser.parse(endless, limit = 3).map { it.name })
    }

    @Test
    fun groupsMergeAcrossSources() {
        val a = Channel("A", "Новости", null, "http://a")
        val b = Channel("B", "Детям", null, "http://b")
        val c = Channel("C", "Новости", null, "http://c")
        assertEquals(
            listOf("Новости" to listOf(a, c, a), "Детям" to listOf(b)),
            ChannelGroups.group(listOf(listOf(a, b), listOf(c, a))),
        )
    }

    @Test
    fun aStreamOpensInAnExternalPlayer() {
        val channel = Channel("La 1", "Generalistas", null, "https://host/1.m3u8")
        assertEquals(ShelfLink("https://host/1.m3u8", packageName = null, mimeType = "video/*"), StreamLink.of(channel))
    }
}
