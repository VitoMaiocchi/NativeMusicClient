package ch.vitomaiocchi.navidromeclient.interfaces.types

/*
trackList is an abstract representation of any list of tracks that can be
provided by MediaLibrary. It does not store the list it is only a kind of pointer.
it may point to for example a playlist that is not loaded or cached by MediaSource
 */
sealed class TrackList {
    //TODO: types of tracklist, ie album, playlist, tracks by sort order and type etc
}