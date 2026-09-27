package ch.vitomaiocchi.navidromeclient.interfaces.types

/*
Points at one item in the MediaLibrary without carrying it: which kind of item,
and that item's id. Each id is the server's id for that item, the same one the
loaded Track, Album, Artist or Playlist carries.

Named a reference rather than an item, because it holds no item data - it only
says which one is meant. Called MediaRef rather than MediaItem to stay clear of
androidx.media3.common.MediaItem, which :player already works with.
 */
sealed interface MediaRef {
    data class Track(val trackId: String) : MediaRef
    data class Album(val albumId: String) : MediaRef
    data class Artist(val artistId: String) : MediaRef
    data class Playlist(val playlistId: String) : MediaRef
}
