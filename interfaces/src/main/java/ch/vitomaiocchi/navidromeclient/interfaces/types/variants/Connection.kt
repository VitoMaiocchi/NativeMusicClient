package ch.vitomaiocchi.navidromeclient.interfaces.types.variants

enum class Connection {
    ONLINE,
    OFFLINE, //no network
    SERVER_UNREACHABLE, //network but no response from server
}
