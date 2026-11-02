/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import ch.vitomaiocchi.navidromeclient.interfaces.types.MediaItem
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.ui.util.cover
import kotlin.time.Duration
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CoverModelTest {

    private class RecordingLibrary : FakeMediaLibrary() {
        val requests = mutableListOf<Pair<String, Int>>()

        override fun coverArt(item: MediaItem, size: Int): Flow<CoverArt> {
            requests += item.coverArt to size
            return flowOf(CoverArt.Missing)
        }
    }

    @Test
    fun `a playlist cover is fetched at one size whatever the slot asks for`() = runBlocking {
        val library = RecordingLibrary()
        val playlist = Playlist("pl1", "playlist-cover", "Playlist", 3, Duration.ZERO)

        playlist.cover.flow(library, 48).first()
        playlist.cover.flow(library, 600).first()

        assertEquals(listOf("playlist-cover" to 1024, "playlist-cover" to 1024), library.requests)
    }
}
