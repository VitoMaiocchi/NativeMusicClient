package ch.vitomaiocchi.navidromeclient.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.Album
import ch.vitomaiocchi.navidromeclient.interfaces.types.Artist
import ch.vitomaiocchi.navidromeclient.interfaces.types.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.Playlist
import ch.vitomaiocchi.navidromeclient.interfaces.types.Track
import kotlinx.coroutines.flow.Flow

/*
Image Source is responsible for fetching the Image for the base types
(Track, Album, Artist, Playlist)
It gets the image url from MediaLibrary
Image Source is responsible for creating a persistent, permanent and full
offline cache of all images.
And it is responsible for fetching them from the network.
Image Source provides Images offline and online in a format that
is usable for display in UI.
 */
interface ImageSource {
    /**
     * [size] is the longest edge, in pixels, that the caller intends to draw.
     * The bitmap comes back already downsampled to it: decoding at full size and
     * scaling in the ui is what runs a cover grid out of memory.
     *
     * The Flow emits [CoverArt.Loading] while the request is in flight, then one
     * terminal [CoverArt.Missing] or [CoverArt.Ready]. Re-collecting a cached
     * image does not re-request it. Cancelling collection cancels the request.
     *
     * A failed request throws from the flow and is not retried here.
     */
    fun coverArt(track: Track, size: Int): Flow<CoverArt>
    fun coverArt(album: Album, size: Int): Flow<CoverArt>
    fun coverArt(artist: Artist, size: Int): Flow<CoverArt>
    fun coverArt(playlist: Playlist, size: Int): Flow<CoverArt>

    /*
    Implementation notes for :imageSource:

    - Backed by Coil, which owns the memory cache, the disk cache, downsampling
      and request cancellation. None of that is hand-rolled, and no Coil type
      appears in this module - the ui never sees a url or an ImageLoader.
    - It reads urls via MediaLibrary.getImageUrl and never talks to the network
      itself. That dependency is the reason :imageSource sits after
      :mediaLibrary in the wiring order.
    - It owns the process-wide ImageLoader configuration and any bulk prefetch
      behind the "persistent, permanent and full offline cache of all images"
      above. That is not free: a disk cache is only permanent when it points at
      filesDir rather than cacheDir, and caching every cover in a large library
      is unbounded real user storage.
    - The cover urls carry credentials in their query string, so the ImageLoader
      must not log them (see the note on MediaLibrary.getImageUrl).
    */
}