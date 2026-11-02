/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.ui

import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.ui.util.coverPixels
import kotlin.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test

class AlbumArtTest {

    @Test
    fun `a playlist cover is fetched at one size whatever the slot asks for`() {
        val playlist = Playlist("pl1", "playlist-cover", "Playlist", 3, Duration.ZERO)

        assertEquals(listOf(1024, 1024), listOf(coverPixels(playlist, 48), coverPixels(playlist, 600)))
    }

    @Test
    fun `other items fetch their cover at the slot size`() {
        val track = testTrack(1)

        assertEquals(listOf(48, 600), listOf(coverPixels(track, 48), coverPixels(track, 600)))
    }
}
