/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

data class DownloadProgress(
    val current: String?, //trackId currently downloading (null if nothing is downloading)
    val done: Int,
    val total: Int,
)
