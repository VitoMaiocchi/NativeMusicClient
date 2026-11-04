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
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.SqliteLocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.MediaRepositoryImpl
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util.networkChanges
import ch.vitomaiocchi.navidromeclient.mediaSources.CoilMediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.RemoteMediaLibrary

class MediaRepository(
    context: Context,
    credentials: BackendCredentials,
) : MediaLibrary by build(context, credentials)

private fun build(context: Context, credentials: BackendCredentials): MediaLibrary {
    val remote = RemoteMediaLibrary(
        baseUrl = credentials.baseUrl,
        username = credentials.username,
        password = credentials.password,
        salt = SaltStore(context).get(),
    )
    val local = SqliteLocalLibrary.create(context)
    lateinit var library: MediaLibrary
    val sources = CoilMediaSources(context, remote::coverArtUrl, remote::streamUrl) { library }
    library = MediaRepositoryImpl(remote, local, sources, sources.offlineChanges, networkChanges(context))
    sources.start()
    return library
}
