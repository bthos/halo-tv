package dev.xgimitv.home.core.playlist

import dev.xgimitv.home.core.home.Spot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

/** Channels have no id: the record names one by group, name and a digest of its address (AC-12, AC-24). */
class ChannelKeyTest {
    private fun channel(name: String, group: String = "News", url: String = "http://tv.example/$group/$name") =
        Channel(name, group, logoUrl = null, url = url)

    private val list = listOf(channel("One"), channel("Two"), channel("Three"))

    private fun spotOn(channel: Channel, index: Int) = Spot(id = ChannelKey.of(channel), index = index)

    @Test
    fun theChannelIsFoundAfterTheListShifts() {
        val shifted = listOf(channel("Zero"), channel("Half")) + list
        assertEquals(3, ChannelKey.find(shifted, spotOn(list[1], 1)))
        // Two entries of one name in one group are told apart by their address.
        val twins = listOf(channel("One", url = "http://a.example/sd"), channel("One", url = "http://a.example/hd"))
        assertEquals(1, ChannelKey.find(twins, spotOn(twins[1], 0)))
    }

    @Test
    fun aDuplicateInAnotherGroupIsNotTaken() {
        val url = "http://tv.example/same"
        val news = channel("24h", "News", url)
        val favourite = channel("24h", "Favourites", url)
        assertEquals(1, ChannelKey.find(listOf(favourite, news), spotOn(news, 0)))
        assertNull(ChannelKey.find(listOf(favourite, channel("One")), spotOn(news, 0)))
    }

    @Test
    fun aChangedAddressStillFindsTheChannel() {
        val before = channel("One", url = "http://tv.example/one?token=old")
        val after = channel("One", url = "http://tv.example/one?token=new")
        assertEquals(1, ChannelKey.find(listOf(channel("Two"), after), spotOn(before, 0)))
        // Of several by that name, the one nearest to where the user was.
        val three = listOf(after, channel("Two"), channel("Three"), channel("Four"), after.copy(url = "http://tv.example/b"))
        assertEquals(4, ChannelKey.find(three, spotOn(before, 3)))
        assertEquals(0, ChannelKey.find(three, spotOn(before, 1)))
    }

    @Test
    fun theKeyHoldsNoStreamAddress() {
        val secret = channel("One", url = "http://user:hunter2@tv.example:8080/live/one.m3u8?token=s3cr3t")
        val key = ChannelKey.of(secret)
        for (part in listOf("hunter2", "s3cr3t", "tv.example", "one.m3u8", "http")) {
            assertFalse(part in key, "the key holds $part")
        }
    }
}
