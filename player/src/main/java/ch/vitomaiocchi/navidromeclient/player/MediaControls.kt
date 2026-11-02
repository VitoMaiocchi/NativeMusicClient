/*
Type III File
This file is completly AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
The transport commands a media control surface can send to the player.
*/

package ch.vitomaiocchi.navidromeclient.player

interface MediaControls {

    fun onPlay()

    fun onPause()

    fun onSeekTo(positionMs: Long)

    fun onSeekToNext()

    fun onSeekToPrevious()
}
