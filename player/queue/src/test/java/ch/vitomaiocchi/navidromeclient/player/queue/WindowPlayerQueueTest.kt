/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Unit tests for WindowPlayerQueue covering the operations described in the module README.
*/

package ch.vitomaiocchi.navidromeclient.player.queue

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration

class WindowPlayerQueueTest {
    private fun track(id: String): Track = Track(
        id = id,
        coverArt = "cover-$id",
        title = "title-$id",
        artist = "artist-$id",
        artistId = "artistId-$id",
        albumId = "albumId-$id",
        userRating = 0,
        duration = Duration.ZERO,
    )

    private fun album(id: String): TrackList = TrackList.Album(id)

    private fun uids(queue: WindowPlayerQueue): Pair<List<Long>, List<Long>> =
        queue.queue.active.map { it.uid } to queue.queue.passive.map { it.uid }

    @Test
    fun initialQueueIsEmptyAndCached() {
        val queue = WindowPlayerQueue()

        assertNull(queue.queue.current)
        assertEquals(TrackList.Empty, queue.queue.context)
        assertTrue(queue.queue.active.isEmpty())
        assertTrue(queue.queue.passive.isEmpty())
        assertFalse(queue.queue.passiveHasMore)
        assertEquals(0, queue.contextNext)
        assertNull(queue.contextAnchor)
        assertSame(queue.queue, queue.queue)
    }

    @Test
    fun playSetsCurrentPassiveAndContext() {
        val queue = WindowPlayerQueue()
        val start = track("start")
        val upcoming = listOf(track("u1"), track("u2"), track("u3"))

        queue.play(album("a1"), 4, start, upcoming, true)

        assertEquals(album("a1"), queue.queue.context)
        assertEquals("start", queue.queue.current?.track?.id)
        assertEquals(listOf("u1", "u2", "u3"), queue.queue.passive.map { it.track.id })
        assertTrue(queue.queue.active.isEmpty())
        assertEquals(8, queue.contextNext)
        assertEquals("u3", queue.contextAnchor)
        assertTrue(queue.queue.passiveHasMore)
    }

    @Test
    fun playReplacesPassiveAndKeepsActive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("s1"), listOf(track("p1")), false)
        queue.add(track("user"))
        queue.play(album("a2"), 2, track("s2"), listOf(track("n1"), track("n2")), true)

        assertEquals(listOf("user"), queue.queue.active.map { it.track.id })
        assertEquals(listOf("n1", "n2"), queue.queue.passive.map { it.track.id })
        assertEquals("s2", queue.queue.current?.track?.id)
        assertEquals(album("a2"), queue.queue.context)
        assertEquals(5, queue.contextNext)
        assertEquals("n2", queue.contextAnchor)
        assertTrue(queue.queue.passiveHasMore)
    }

    @Test
    fun playUsesStartAsAnchorWhenNoUpcoming() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 7, track("s1"), emptyList(), false)

        assertEquals(8, queue.contextNext)
        assertEquals("s1", queue.contextAnchor)
        assertTrue(queue.queue.passive.isEmpty())
    }

    @Test
    fun addAppendsToActive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)

        queue.add(track("x"))
        queue.add(track("y"))

        assertEquals(listOf("x", "y"), queue.queue.active.map { it.track.id })
        assertEquals("start", queue.queue.current?.track?.id)
    }

    @Test
    fun addBecomesCurrentWhenCurrentIsNull() {
        val queue = WindowPlayerQueue()

        queue.add(track("x"))

        assertEquals("x", queue.queue.current?.track?.id)
        assertTrue(queue.queue.active.isEmpty())
    }

    @Test
    fun moveWithinActiveAfterItem() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        queue.add(track("a"))
        queue.add(track("b"))
        queue.add(track("c"))
        val activeUids = queue.queue.active.map { it.uid }

        queue.move(activeUids[2], true, activeUids[0])

        assertEquals(listOf("a", "c", "b"), queue.queue.active.map { it.track.id })
        assertEquals(activeUids.toSet(), queue.queue.active.map { it.uid }.toSet())
    }

    @Test
    fun moveToFrontWithinActive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        queue.add(track("a"))
        queue.add(track("b"))
        queue.add(track("c"))
        val activeUids = queue.queue.active.map { it.uid }

        queue.move(activeUids[1], true, null)

        assertEquals(listOf("b", "a", "c"), queue.queue.active.map { it.track.id })
    }

    @Test
    fun moveBetweenActiveAndPassive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1"), track("p2")), false)
        queue.add(track("a"))
        val activeUids = queue.queue.active.map { it.uid }
        val passiveUids = queue.queue.passive.map { it.uid }

        queue.move(activeUids[0], false, passiveUids[0])

        assertEquals(emptyList<String>(), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p1", "a", "p2"), queue.queue.passive.map { it.track.id })

        val movedToActive = queue.queue.passive.last().uid
        queue.move(movedToActive, true, null)

        assertEquals(listOf("p2"), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p1", "a"), queue.queue.passive.map { it.track.id })
    }

    @Test
    fun moveUnknownUidDoesNothing() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val before = queue.queue

        queue.move(999L, true, null)

        assertSame(before, queue.queue)
    }

    @Test
    fun moveUnknownAfterDoesNothing() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val before = queue.queue
        val uid = queue.queue.active.first().uid

        queue.move(uid, true, 999L)

        assertSame(before, queue.queue)
        assertEquals(listOf("a"), queue.queue.active.map { it.track.id })
    }

    @Test
    fun moveKeepsCurrentUntouched() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        queue.add(track("a"))
        val currentUid = queue.queue.current?.uid

        queue.move(queue.queue.active.first().uid, false, null)

        assertEquals(currentUid, queue.queue.current?.uid)
    }

    @Test
    fun removeFromActiveAndPassive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1"), track("p2")), false)
        queue.add(track("a"))
        val activeUids = queue.queue.active.map { it.uid }
        val passiveUids = queue.queue.passive.map { it.uid }

        queue.remove(activeUids[0])
        queue.remove(passiveUids[0])

        assertEquals(emptyList<String>(), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p2"), queue.queue.passive.map { it.track.id })
    }

    @Test
    fun removeUnknownAndCurrentDoNothing() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val before = queue.queue

        queue.remove(999L)
        queue.remove(queue.queue.current!!.uid)

        assertSame(before, queue.queue)
    }

    @Test
    fun skipToActiveDropsEarlierItemsAndMovesCurrentToHistory() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        queue.add(track("a"))
        queue.add(track("b"))
        queue.add(track("c"))
        val activeUids = queue.queue.active.map { it.uid }

        val result = queue.skipTo(activeUids[2])

        assertTrue(result)
        assertEquals("c", queue.queue.current?.track?.id)
        assertEquals(emptyList<String>(), queue.queue.active.map { it.track.id })

        assertTrue(queue.previous())
        assertEquals("start", queue.queue.current?.track?.id)
        assertEquals(listOf("c"), queue.queue.active.map { it.track.id })
    }

    @Test
    fun skipToPassiveKeepsActiveAndDropsEarlierPassive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1"), track("p2"), track("p3")), false)
        queue.add(track("a"))
        val passiveUids = queue.queue.passive.map { it.uid }

        val result = queue.skipTo(passiveUids[1])

        assertTrue(result)
        assertEquals("p2", queue.queue.current?.track?.id)
        assertEquals(listOf("a"), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p3"), queue.queue.passive.map { it.track.id })
    }

    @Test
    fun skipToUnknownReturnsFalseAndChangesNothing() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val before = queue.queue

        assertFalse(queue.skipTo(999L))
        assertSame(before, queue.queue)
    }

    @Test
    fun advanceSkipsUnplayableItemsAndLeavesThem() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        queue.add(track("b"))

        assertTrue(queue.advance { t -> t.id == "b" })

        assertEquals("b", queue.queue.current?.track?.id)
        assertEquals(listOf("a"), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p1"), queue.queue.passive.map { it.track.id })
    }

    @Test
    fun advanceLeavesUnplayablePassiveItemInPlace() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1"), track("p2")), false)
        queue.add(track("a"))

        assertTrue(queue.advance { t -> t.id == "p2" })

        assertEquals("p2", queue.queue.current?.track?.id)
        assertEquals(listOf("a"), queue.queue.active.map { it.track.id })
        assertEquals(listOf("p1"), queue.queue.passive.map { it.track.id })
    }

    @Test
    fun advancePrefersActiveOverPassive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        queue.add(track("b"))

        assertTrue(queue.advance { true })
        assertEquals("a", queue.queue.current?.track?.id)

        assertTrue(queue.advance { true })
        assertEquals("b", queue.queue.current?.track?.id)

        assertTrue(queue.advance { true })
        assertEquals("p1", queue.queue.current?.track?.id)
    }

    @Test
    fun advanceReturnsFalseWhenNothingIsPlayable() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val before = queue.queue

        assertFalse(queue.advance { false })
        assertSame(before, queue.queue)
    }

    @Test
    fun advanceWhenEmptyReturnsFalse() {
        val queue = WindowPlayerQueue()

        assertFalse(queue.advance { true })
        assertNull(queue.queue.current)
    }

    @Test
    fun previousRestoresActiveCurrentToActive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        queue.add(track("a"))
        val activeUid = queue.queue.active.first().uid
        assertTrue(queue.skipTo(activeUid))

        assertTrue(queue.previous())

        assertEquals("start", queue.queue.current?.track?.id)
        assertEquals(listOf("a"), queue.queue.active.map { it.track.id })
    }

    @Test
    fun previousRestoresPassiveCurrentToPassive() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        val passiveUid = queue.queue.passive.first().uid
        assertTrue(queue.skipTo(passiveUid))

        assertTrue(queue.previous())

        assertEquals("start", queue.queue.current?.track?.id)
        assertEquals(listOf("p1"), queue.queue.passive.map { it.track.id })
        assertTrue(queue.queue.active.isEmpty())
    }

    @Test
    fun previousWithEmptyHistoryReturnsFalse() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        val before = queue.queue

        assertFalse(queue.previous())
        assertSame(before, queue.queue)
    }

    @Test
    fun previousKeepsOnlyFiftyHistoryEntries() {
        val queue = WindowPlayerQueue()
        repeat(60) { i ->
            queue.play(album("a$i"), 0, track("s$i"), emptyList(), false)
        }

        repeat(50) { assertTrue(queue.previous()) }
        assertFalse(queue.previous())
    }

    @Test
    fun appendContextAppendsAndUpdatesMetadata() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 5, track("start"), listOf(track("u1"), track("u2")), false)

        queue.appendContext(listOf(track("u3"), track("u4")), true)

        assertEquals(listOf("u1", "u2", "u3", "u4"), queue.queue.passive.map { it.track.id })
        assertEquals(10, queue.contextNext)
        assertEquals("u4", queue.contextAnchor)
        assertTrue(queue.queue.passiveHasMore)
    }

    @Test
    fun appendContextKeepsAnchorWhenEmpty() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("u1")), true)

        queue.appendContext(emptyList(), false)

        assertEquals(2, queue.contextNext)
        assertEquals("u1", queue.contextAnchor)
        assertFalse(queue.queue.passiveHasMore)
    }

    @Test
    fun upcomingMatchesRepeatedAdvance() {
        val queue = WindowPlayerQueue()
        queue.play(
            album("a1"),
            0,
            track("start"),
            listOf(track("p1"), track("p2"), track("p3"), track("p4")),
            true,
        )
        queue.add(track("a1x"))
        queue.add(track("a2x"))
        val playable = { t: Track -> t.id != "p2" && t.id != "a2x" }

        val expected = queue.upcoming(3, playable)
        assertEquals(
            listOf("a1x", "p1", "p3"),
            expected.map { item -> item.track.id },
        )

        for (item in expected) {
            assertTrue(queue.advance(playable))
            assertEquals(item.uid, queue.queue.current?.uid)
        }
    }

    @Test
    fun upcomingZeroAndEmpty() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)

        assertTrue(queue.upcoming(0) { true }.isEmpty())
        assertTrue(queue.upcoming(5) { true }.isEmpty())
    }

    @Test
    fun upcomingDoesNotExceedCountAndKeepsOrder() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1"), track("p2")), true)
        queue.add(track("a"))

        val result = queue.upcoming(10) { true }

        assertEquals(listOf("a", "p1", "p2"), result.map { it.track.id })
    }

    @Test
    fun saveRestoreRoundTrip() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 3, track("start"), listOf(track("p1"), track("p2")), true)
        queue.add(track("a"))
        queue.skipTo(queue.queue.passive.first().uid)
        queue.appendContext(listOf(track("p3")), false)
        val saved = queue.save()

        val restored = WindowPlayerQueue()
        restored.restore(saved)

        assertEquals(saved.context, restored.queue.context)
        assertEquals(saved.current, restored.queue.current)
        assertEquals(saved.active, restored.queue.active)
        assertEquals(saved.passive, restored.queue.passive)
        assertEquals(saved.contextHasMore, restored.queue.passiveHasMore)
        assertEquals(saved.contextNext, restored.contextNext)
        assertEquals(saved.contextAnchor, restored.contextAnchor)
    }

    @Test
    fun restoreTreatsHistoryAsPassiveAndContinuesUid() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        val passiveUid = queue.queue.passive.first().uid
        queue.skipTo(passiveUid)
        val saved = queue.save()

        val restored = WindowPlayerQueue()
        restored.restore(saved)

        assertTrue(restored.previous())
        assertEquals("start", restored.queue.current?.track?.id)
        assertEquals(listOf("p1"), restored.queue.passive.map { it.track.id })

        restored.add(track("new"))
        val newUid = restored.queue.active.single().uid
        assertEquals(saved.nextUid, newUid)
    }

    @Test
    fun queueReturnsSameInstanceUntilMutation() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), emptyList(), false)
        val first = queue.queue
        assertSame(first, queue.queue)

        queue.add(track("a"))
        val second = queue.queue
        assertNotSame(first, second)
        assertSame(second, queue.queue)

        queue.remove(999L)
        assertSame(second, queue.queue)
    }

    @Test
    fun nextUidIsUniqueAcrossOperations() {
        val queue = WindowPlayerQueue()
        queue.play(album("a1"), 0, track("start"), listOf(track("p1")), false)
        queue.add(track("a"))
        val uid1 = queue.queue.current!!.uid
        val uid2 = queue.queue.passive.single().uid
        val uid3 = queue.queue.active.single().uid

        assertEquals(3, setOf(uid1, uid2, uid3).size)
        assertTrue(uid1 < uid2 && uid2 < uid3)
    }
}
