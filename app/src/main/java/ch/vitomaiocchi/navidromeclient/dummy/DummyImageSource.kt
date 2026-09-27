package ch.vitomaiocchi.navidromeclient.dummy

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Draws its own cover art: a pastel square with the first letters of the name,
 * in a colour derived from the id, so items are told apart at a glance. The
 * delay in front of it is there so the ui exercises [CoverArt.Loading] too.
 */
class DummyImageSource : ImageSource {

    override fun coverArt(track: Track, size: Int): Flow<CoverArt> = art(track.coverArt, track.title, size)
    override fun coverArt(album: Album, size: Int): Flow<CoverArt> = art(album.coverArt, album.name, size)
    override fun coverArt(artist: Artist, size: Int): Flow<CoverArt> = art(artist.coverArt, artist.name, size)
    override fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt> = art(playlist.coverArt, playlist.name, size)

    private fun art(coverArtId: String, label: String, size: Int): Flow<CoverArt> = flow {
        emit(CoverArt.Loading)
        delay(60)
        emit(
            if (coverArtId.isBlank()) CoverArt.Missing
            else CoverArt.Ready(bitmap(coverArtId, label, size))
        )
    }

    private fun bitmap(coverArtId: String, label: String, size: Int): Bitmap {
        val edge = size.coerceIn(1, 1024)
        val hue = ((coverArtId.hashCode() % 360) + 360) % 360f
        val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.HSVToColor(floatArrayOf(hue, 0.30f, 0.92f)))

        if (edge >= 24) {
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.HSVToColor(floatArrayOf(hue, 0.55f, 0.35f))
                textAlign = Paint.Align.CENTER
                textSize = edge * 0.42f
                isFakeBoldText = true
            }
            val baseline = edge / 2f - (paint.descent() + paint.ascent()) / 2f
            canvas.drawText(initials(label), edge / 2f, baseline, paint)
        }
        return bitmap
    }

    private fun initials(label: String): String = label.trim()
        .split(' ')
        .filter { it.isNotEmpty() }
        .take(2)
        .map { it.first().uppercaseChar() }
        .joinToString("")
        .ifEmpty { "?" }
}
