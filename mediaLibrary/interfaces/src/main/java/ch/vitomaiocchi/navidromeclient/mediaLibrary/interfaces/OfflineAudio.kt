package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces

import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.DownloadProgress
import kotlinx.coroutines.flow.StateFlow

/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

/**
 * Implementation Requirements:
 *
 * Keeps an offline cache of audio files. By default, the offline cache is empty.
 * It knows nothing about lists, it only downloads the tracks it is given.
 */
interface OfflineAudio {
    //trackIds in priority order. downloads until maxMb is reached.
    //tracks that are not in trackIds are deleted
    fun setOfflineSet(trackIds: List<String>, maxMb: Int)

    //ids of fully downloaded tracks
    val offlineTracks: StateFlow<Set<String>>
    val progress: StateFlow<DownloadProgress>

    //file if downloaded, else network
    suspend fun audioSource(trackId: String): AudioSource
}
