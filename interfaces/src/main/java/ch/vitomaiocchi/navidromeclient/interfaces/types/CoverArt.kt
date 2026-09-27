package ch.vitomaiocchi.navidromeclient.interfaces.types

import android.graphics.Bitmap

/**
 * The result of one image request.
 *
 * Three states instead of a nullable `Bitmap`: the ui has to tell "still
 * loading" apart from "this item has no cover art" and from "the request
 * failed", and `null` collapses all three into one.
 *
 * There is deliberately no `Error` state. A failed request surfaces as an
 * exception on the Flow returned by
 * [ch.vitomaiocchi.navidromeclient.interfaces.ImageSource], which terminates
 * that flow; loading and "no art exists" are ordinary values instead, because
 * the ui has to keep drawing either way.
 */
sealed interface CoverArt {
    /** The request is in flight. Nothing to draw yet. */
    data object Loading : CoverArt

    /** The library has no cover art for this id. Permanent - do not retry. */
    data object Missing : CoverArt

    /** Decoded and ready to draw, already downsampled to the requested size. */
    data class Ready(val bitmap: Bitmap) : CoverArt
}
