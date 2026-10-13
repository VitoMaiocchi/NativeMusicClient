package ch.vitomaiocchi.navidromeclient.interfaces.types.opaque

sealed interface AudioSource {
    data object Failed : AudioSource
    data class Network(val url: String, val headers: Map<String, String> = emptyMap()) : AudioSource
    data class File(val path: String) : AudioSource
}