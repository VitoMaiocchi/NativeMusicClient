/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

/** A slice of a server-side collection plus the server's total. */
data class Page<T>(
    val items: List<T>,
    val total: Int,
)
