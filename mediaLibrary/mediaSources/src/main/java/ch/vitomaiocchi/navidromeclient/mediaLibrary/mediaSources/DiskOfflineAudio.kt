/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
OfflineAudio implementation: downloads the given tracks to disk and resolves audio sources.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.types.opaque.AudioSource
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.OfflineAudio
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.RemoteLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper.DownloadProgress
import kotlinx.coroutines.flow.StateFlow

class DiskOfflineAudio(context: Context, remote: RemoteLibrary) : OfflineAudio {
    override fun setOfflineSet(trackIds: List<String>, maxMb: Int): Unit = TODO()

    override val offlineTracks: StateFlow<Set<String>> get() = TODO()
    override val progress: StateFlow<DownloadProgress> get() = TODO()

    override suspend fun audioSource(trackId: String): AudioSource = TODO()
}
