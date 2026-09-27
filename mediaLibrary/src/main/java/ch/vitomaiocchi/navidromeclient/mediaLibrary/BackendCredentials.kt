package ch.vitomaiocchi.navidromeclient.mediaLibrary

/**
 * Credentials supplied by the app. The mediaLibrary module never persists the
 * password; only a per-install salt is stored (see [SaltStore]) so it can build
 * the Subsonic salted-token auth and the Navidrome bearer login.
 */
data class BackendCredentials(
    val baseUrl: String,
    val username: String,
    val password: String,
)
