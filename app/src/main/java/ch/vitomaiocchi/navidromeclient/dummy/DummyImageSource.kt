package ch.vitomaiocchi.navidromeclient.dummy

import android.graphics.Bitmap
import android.graphics.Color
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** Answers every request with a flat colour derived from the id, so each item looks distinct. */
class DummyImageSource : ImageSource {

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = art(track.coverArt, size)
    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = art(album.coverArt, size)
    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = art(artist.coverArt, size)
    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = art(playlist.coverArt, size)

    private fun art(coverArtId: String, size: Int): Flow<CoverArt> = flow {
        emit(CoverArt.Loading)
        delay(60)
        emit(CoverArt.Ready(bitmap(coverArtId, size)))
    }

    private fun bitmap(coverArtId: String, size: Int): Bitmap {
        val edge = size.coerceIn(1, 1024)
        val hue = ((coverArtId.hashCode() % 360) + 360) % 360f
        return Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
            .apply { eraseColor(Color.HSVToColor(floatArrayOf(hue, 0.35f, 0.90f))) }
    }
}
