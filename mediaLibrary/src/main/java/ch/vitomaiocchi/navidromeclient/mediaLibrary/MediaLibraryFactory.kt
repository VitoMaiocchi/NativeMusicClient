/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.SqliteLibraryCache
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.CachedMediaLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources.DiskCoverStore
import ch.vitomaiocchi.navidromeclient.mediaLibrary.mediaSources.DiskOfflineAudio
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.SubsonicRemoteLibrary

data class BackendCredentials(
    val baseUrl: String,
    val username: String,
    val password: String,
)

fun createMediaLibrary(context: Context, credentials: BackendCredentials): MediaLibrary {
    val remote = SubsonicRemoteLibrary(context, credentials.baseUrl, credentials.username, credentials.password)
    return CachedMediaLibrary(
        context = context,
        remote = remote,
        cache = SqliteLibraryCache(context),
        covers = DiskCoverStore(context, remote),
        offlineAudio = DiskOfflineAudio(context, remote),
    )
}
