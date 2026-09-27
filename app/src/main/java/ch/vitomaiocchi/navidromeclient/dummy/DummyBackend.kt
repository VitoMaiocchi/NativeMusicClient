package ch.vitomaiocchi.navidromeclient.dummy

import ch.vitomaiocchi.navidromeclient.interfaces.ImageSource
import ch.vitomaiocchi.navidromeclient.interfaces.MediaLibrary
import ch.vitomaiocchi.navidromeclient.interfaces.Player
import kotlinx.coroutines.CoroutineScope

/**
 * The three implementations, wired to each other. :app is the only module that
 * can see all of them, which is why this lives here.
 */
class DummyBackend(scope: CoroutineScope) {
    val mediaLibrary: MediaLibrary = DummyMediaLibrary()
    val imageSource: ImageSource = DummyImageSource()
    val player: Player = DummyPlayer(mediaLibrary, scope)
}
