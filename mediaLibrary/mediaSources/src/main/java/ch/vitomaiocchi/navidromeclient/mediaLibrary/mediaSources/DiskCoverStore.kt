/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
CoverStore implementation: fetches, decodes and caches cover art in memory and on disk.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.CoverStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary

class DiskCoverStore(context: Context, remote: RemoteLibrary) : CoverStore {
    override fun coverArt(coverArtId: String, size: Int): Entry<CoverArt> = TODO()
    override fun pin(coverArtIds: Set<String>): Unit = TODO()
}
