/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Tests that tracks exposed by the repository carry the current offline state from the media sources seam.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineFlagTest {

    private val list = TrackList.Library(SortType.RECENTLY_ADDED, SortOrder.DESCENDING, "")

    @Test
    fun `list rows follow offline changes from the media sources`() = runBlocking {
        val offline = mutableSetOf<String>()
        val sources = FakeMediaSources({ it.id in offline })
        val repository = MediaRepositoryImpl(
            FakeRemoteLibrary().apply { online = false },
            FakeLocalLibrary().apply { seedTracks(libTrack("t1")) },
            sources,
            sources.updates,
        )
        val rows = repository.getList(list).firstWhere { it.size == 1 }

        assertFalse(rows[0].observe().last()!!.offline)

        val downloaded = async { withTimeout(10_000) { rows[0].observe().first { it?.offline == true } } }
        yield()
        offline += "t1"
        sources.updates.emit(Unit)
        assertTrue(downloaded.await()!!.offline)

        val removed = async { withTimeout(10_000) { rows[0].observe().first { it?.offline == false } } }
        yield()
        offline -= "t1"
        sources.updates.emit(Unit)
        assertFalse(removed.await()!!.offline)
    }

    @Test
    fun `single track reads follow offline changes from the media sources`() = runBlocking {
        val offline = mutableSetOf<String>()
        val sources = FakeMediaSources({ it.id in offline })
        val repository = MediaRepositoryImpl(
            FakeRemoteLibrary().apply { online = false },
            FakeLocalLibrary().apply { seedTracks(libTrack("t1")) },
            sources,
            sources.updates,
        )

        assertFalse(repository.getItem<Track>("t1").first()!!.offline)

        val downloaded = async { withTimeout(10_000) { repository.getItem<Track>("t1").first { it?.offline == true } } }
        yield()
        offline += "t1"
        sources.updates.emit(Unit)
        assertTrue(downloaded.await()!!.offline)

        val removed = async { withTimeout(10_000) { repository.getItem<Track>("t1").first { it?.offline == false } } }
        yield()
        offline -= "t1"
        sources.updates.emit(Unit)
        assertFalse(removed.await()!!.offline)
    }

    @Test
    fun `a replayed offline change does not make an item read return null`() = runBlocking {
        val updates = MutableSharedFlow<Unit>(replay = 1)
        updates.tryEmit(Unit)
        val repository = MediaRepositoryImpl(
            FakeRemoteLibrary().apply { online = false },
            SlowLocalLibrary(FakeLocalLibrary().apply { seedTracks(libTrack("t1")) }),
            FakeMediaSources(),
            updates,
        )

        assertEquals("t1", withTimeout(10_000) { repository.getItem<Track>("t1").first() }?.id)
    }

    @Test
    fun `a replayed offline change does not make a list read return an empty list`() = runBlocking {
        val updates = MutableSharedFlow<Unit>(replay = 1)
        updates.tryEmit(Unit)
        val repository = MediaRepositoryImpl(
            FakeRemoteLibrary().apply { online = false },
            FakeLocalLibrary().apply { seedTracks(libTrack("t1")) },
            FakeMediaSources(),
            updates,
        )

        assertEquals(1, withTimeout(10_000) { repository.getList(list).first() }.size)
    }

    @Test
    fun `a track that cannot be downloaded is exposed as not offline`() = runBlocking {
        val repository = MediaRepositoryImpl(
            FakeRemoteLibrary().apply { online = false },
            FakeLocalLibrary().apply { seedTracks(libTrack("t1")) },
            FakeMediaSources(),
        )

        assertFalse(repository.getItem<Track>("t1").first()!!.offline)
        assertFalse(repository.getList(list).firstWhere { it.size == 1 }[0].observe().last()!!.offline)
    }
}
