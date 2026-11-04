/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Wires the dummy media library and the dummy player together.
*/

package ch.vitomaiocchi.navidromeclient.dummyBackend

import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player

internal class DummyBackend {

    private val library = DummyMediaLibrary()

    val mediaLibrary: MediaLibrary = library

    val player: Player = DummyPlayer(library.catalog)
}
