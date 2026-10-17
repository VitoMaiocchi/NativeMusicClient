package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

/** A slice of a server-side collection plus the server's own total, if it told us. */
data class Page<T>(
    val items: List<T>,
    val total: Int?,
)
