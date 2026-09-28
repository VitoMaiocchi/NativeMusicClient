package ch.vitomaiocchi.navidromeclient.dummy

import org.junit.Test

/** Playback must stay a no-op here, because the unit tests run on a bare JVM. */
class PlaceholderAudioTest {

    private val track = DummyData.tracks.first()

    @Test
    fun `plays, pauses and stops without an audio device or an exception`() {
        val audio = PlaceholderAudio()

        audio.play(track)
        audio.pause()
        audio.play(track)
        audio.stop()
        audio.play(track)
        audio.stop()
    }
}
