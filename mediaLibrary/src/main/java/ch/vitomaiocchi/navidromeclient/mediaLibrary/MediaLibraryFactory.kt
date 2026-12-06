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

data class BackendCredentials(
    val baseUrl: String,
    val username: String,
    val password: String,
)

fun createMediaLibrary(context: Context, credentials: BackendCredentials): MediaLibrary = TODO()
