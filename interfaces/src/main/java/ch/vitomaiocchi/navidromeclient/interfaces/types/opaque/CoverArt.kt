package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

import android.graphics.Bitmap

sealed interface CoverArt {
    data object Loading : CoverArt
    data object Missing : CoverArt
    data class Ready(val bitmap: Bitmap) : CoverArt
}
