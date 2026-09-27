package ch.vitomaiocchi.navidromeclient.interfaces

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
    //TODO: implement. Design agreed, no code yet.
    /*
    The ui must not see a url, an ImageLoader or any Coil type - it asks for an
    image and gets something it can draw. Intended shape:

        sealed interface CoverArt {
            data object Loading : CoverArt          // request in flight
            data object Missing : CoverArt          // server has no art for this id
            data class Ready(val bitmap: Bitmap) : CoverArt
        }

        fun coverArt(track: Track, size: Int): Flow<CoverArt>     // + album/artist/playlist

    The three states are the point: the ui has to tell "still loading" from "no
    art exists" from "load failed", and a nullable Bitmap collapses all three
    into null. Errors travel as flow exceptions, so Error is not a state here.

    Bitmap, not ImageBitmap: :interfaces carries no Compose dependency, so each
    consumer pays only the one-line asImageBitmap() conversion at its own edge.

    :imageSource implements this on top of Coil, which owns the memory cache,
    the disk cache, downsampling to size and request cancellation. None of that
    is hand-rolled. Coil needs no auth plumbing for these urls - the Subsonic
    urls already carry u/p/v/c/f in the query string.

    :imageSource also owns the ImageLoader config and any bulk prefetch for the
    "full offline cache of all images" above. That is not free: a disk cache is
    only permanent if it is pointed at filesDir rather than cacheDir, and a
    complete cover cache is unbounded real user storage.

    Still undecided: whether size is a caller-supplied Int or a small enum
    (THUMB/FULL), four per-type overloads vs a single coverArt(coverArtId, size),
    and filesDir (permanent) vs cacheDir (best-effort).
     */
}