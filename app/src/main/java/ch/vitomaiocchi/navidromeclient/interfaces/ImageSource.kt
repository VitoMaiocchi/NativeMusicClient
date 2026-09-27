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
    //TODO: implement
    //functionality: returns a cached image from Track, Album, Artist and Playlist
}