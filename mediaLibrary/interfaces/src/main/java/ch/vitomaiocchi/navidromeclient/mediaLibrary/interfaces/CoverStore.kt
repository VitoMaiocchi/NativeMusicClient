package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.CoverArt
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.Entry

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * Fetches, decodes and caches cover art in memory and on disk.
 * Pinned covers are kept on disk permanently, all others may be evicted.
 */
interface CoverStore {
    //a blank coverArtId is Missing
    fun coverArt(coverArtId: String, size: Int): Entry<CoverArt>

    //replaces the set of pinned covers
    fun pin(coverArtIds: Set<String>)
}
