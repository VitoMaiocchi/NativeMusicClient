/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests cache-first emission, revalidation, snapshot immutability, optimistic starring and the offline planner.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import android.content.ContextWrapper
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlin.time.Duration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class CachedMediaLibraryTest {
    private val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")

    private fun library(
        cache: FakeCache,
        remote: FakeRemote,
        covers: FakeCovers = FakeCovers(),
        offline: FakeOfflineAudio = FakeOfflineAudio(),
    ): CachedMediaLibrary = CachedMediaLibrary(ContextWrapper(null), remote, cache, covers, offline)

    private fun testKey(list: TrackList.Library): String =
        "${list.sortType}-${list.sortOrder}-${list.query}"

    @Test
    fun firstEmissionComesFromCache() = runBlocking {
        val cache = FakeCache().seedTrack(libTrack("t1", "cached")).seedTrack(libTrack("t2", "cached"))
        cache.seedList(list, listOf("t1", "t2"))
        val remote = FakeRemote().apply {
            trackPages[testKey(list)] = listOf(libTrack("t1", "server"), libTrack("t2", "server")) to 2
        }

        val snapshot = withTimeout(5_000) {
            library(cache, remote).getList(list).first()
        }

        assertEquals(2, snapshot.size)
        assertEquals("cached", snapshot[0].peek()?.title)
        assertEquals("cached", snapshot[1].peek()?.title)
    }

    @Test
    fun revalidationProducesANewSnapshot() = runBlocking {
        val cache = FakeCache().seedTrack(libTrack("t1", "cached")).seedTrack(libTrack("t2", "cached"))
        cache.seedList(list, listOf("t1", "t2"))
        val remote = FakeRemote().apply {
            trackPages[testKey(list)] = listOf(libTrack("t1", "server"), libTrack("t2", "server")) to 2
        }
        val library = library(cache, remote)
        val first = withTimeout(5_000) { library.getList(list).first() }

        remote.trackPages[testKey(list)] =
            listOf(libTrack("t1", "server"), libTrack("t2", "server"), libTrack("t3", "server")) to 3
        assertTrue(library.refresh(list))

        val updated = withTimeout(10_000) {
            library.getList(list).first { it.size == 3 && it[2].peek()?.title == "server" }
        }
        assertEquals(3, updated.size)
        assertNotEquals(first.size, updated.size)
    }

    @Test
    fun oldSnapshotsStayImmutableAfterAChange() = runBlocking {
        val cache = FakeCache().seedTrack(libTrack("t1", "old"))
        cache.seedList(list, listOf("t1"))
        val remote = FakeRemote().apply { trackPages[testKey(list)] = listOf(libTrack("t1", "old")) to 1 }
        val library = library(cache, remote)
        val old = withTimeout(5_000) { library.getList(list).first() }

        remote.trackPages[testKey(list)] = listOf(libTrack("t1", "new")) to 1
        library.refresh(list)
        val updated = withTimeout(10_000) {
            library.getList(list).first { it[0].peek()?.title == "new" }
        }

        assertEquals("old", old[0].peek()?.title)
        assertEquals("new", updated[0].peek()?.title)
    }

    @Test
    fun setStarredIsOptimisticAndRevertsOnFailure() = runBlocking {
        val cache = FakeCache().seedTrack(libTrack("t1"))
        val remote = FakeRemote().apply { failSetStarred = true }
        val library = library(cache, remote)
        val item = Track(
            id = "t1",
            coverArt = "c-t1",
            title = "t1",
            artist = "artist",
            artistId = "artist-1",
            albumId = "album-1",
            userRating = 0,
            duration = Duration.parse("3m"),
        )

        try {
            library.setStarred(item, true)
            fail("expected failure")
        } catch (e: IllegalStateException) {
            Unit
        }

        assertEquals(listOf("t1" to true, "t1" to false), cache.starredWrites)
        assertNull(cache.tracksById["t1"]?.starredAt)
    }

    @Test
    fun plannerFollowsOrderAndDeduplicates() = runBlocking {
        val firstList = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "a")
        val secondList = TrackList.Library(SortType.TOP_RATED, SortOrder.DESCENDING, "b")
        val cache = FakeCache()
        listOf("t1", "t2", "t3", "t4", "t5").forEach { cache.seedTrack(libTrack(it)) }
        cache.seedList(firstList, listOf("t1", "t2", "t3"))
        cache.seedList(secondList, listOf("t3", "t4", "t5"))
        val remote = FakeRemote().apply {
            trackPages[testKey(firstList)] = listOf(libTrack("t1"), libTrack("t2"), libTrack("t3")) to 3
            trackPages[testKey(secondList)] = listOf(libTrack("t3"), libTrack("t4"), libTrack("t5")) to 3
        }
        val covers = FakeCovers()
        val offline = FakeOfflineAudio()
        val library = library(cache, remote, covers, offline)

        library.setOfflineCacheSize(listOf(firstList to 3, secondList to 3), 42)

        withTimeout(10_000) {
            while (offline.planned == null) delay(20)
        }

        assertEquals(listOf("t1", "t2", "t3", "t4", "t5"), offline.planned)
        assertEquals(42, offline.plannedMax)
        assertNotNull(covers.pinned.lastOrNull())
        assertTrue(covers.pinned.last().containsAll(listOf("c-t1", "c-t2", "c-t3", "c-t4", "c-t5")))
    }
}
