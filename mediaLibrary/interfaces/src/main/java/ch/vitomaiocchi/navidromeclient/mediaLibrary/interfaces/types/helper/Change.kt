/**
 * Type I File
 * No AI or autonomous agent may modify or delete this file in any way.
 * It should only be edited by humans and kept minimal and readable.
 */

package ch.vitomaiocchi.navidromeclient.mediaLibrary.interfaces.types.helper

import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList

data class Change(
    val items: Set<String>, //ids of changed items
    val lists: Set<AbstractList<*>>, //lists with changed content or order
)
