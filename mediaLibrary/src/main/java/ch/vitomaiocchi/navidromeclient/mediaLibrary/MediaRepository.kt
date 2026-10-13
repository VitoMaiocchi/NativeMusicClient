package ch.vitomaiocchi.navidromeclient.mediaLibrary

import android.content.Context
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.database.SqliteLocalLibrary
import ch.vitomaiocchi.navidromeclient.mediaLibrary.library.MediaRepositoryImpl
import ch.vitomaiocchi.navidromeclient.mediaSources.CoilMediaSources
import ch.vitomaiocchi.navidromeclient.mediaLibrary.network.RemoteMediaLibrary

/**
 * The composition root of the mediaLibrary tree, and its whole public surface.
 *
 * It is the only place the five subprojects meet: it builds the wire layer from
 * the credentials and the cache from the app context, builds the media sources
 * (Coil covers + stream urls) over the same remote, hands them to the library,
 * and returns the resulting [MediaLibrary]. Which protocol is spoken, which
 * tables exist, how a page is assembled and how a cover is fetched are all
 * invisible from here: :app can construct this and call [MediaLibrary], nothing
 * more.
 */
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
    val sources = CoilMediaSources(context, remote::coverArtUrl, remote::streamUrl)
    return MediaRepositoryImpl(remote, local, sources)
}
