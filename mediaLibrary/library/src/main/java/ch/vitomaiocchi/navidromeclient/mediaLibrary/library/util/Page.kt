/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Data holders for one page of library rows: a cached page tagged with its local and remote provenance, and a remote page with its total.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

internal data class Page<T>(
    val items: List<T>,
    val local: Boolean = false,
    val remote: Boolean = false,
)

internal data class RemotePage<T>(
    val items: List<T>,
    val total: Int?,
)
