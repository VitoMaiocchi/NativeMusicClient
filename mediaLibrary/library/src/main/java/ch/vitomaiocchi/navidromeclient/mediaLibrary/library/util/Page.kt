package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

/**
 * One cached answer, tagged with where it came from. [local] marks contents the
 * cache answered from disk, [remote] contents the server confirmed; a page both
 * sources agree on carries both.
 */
internal data class Page<T>(
    val items: List<T>,
    val local: Boolean = false,
    val remote: Boolean = false,
)

/** What a wire call hands back: a slice of rows plus the server's own total. */
internal data class RemotePage<T>(
    val items: List<T>,
    val total: Int?,
)
