/*
Type III File
This file is completely AI slop. Its function is not guaranteed.
Any AI/agent may delete or edit this file at will.

This file may not contain any comments except this one.

What this file does:
Android-only helpers: foreground callbacks and SharedPreferences persistence of the offline planner configuration.
*/

package ch.vitomaiocchi.navidromeclient.mediaLibrary.library

import android.app.Activity
import android.app.Application
import android.content.Context
import android.os.Bundle
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AbstractList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.AlbumList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.ArtistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortOrder
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.SortType
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.TrackList
import org.json.JSONArray
import org.json.JSONObject

internal data class OfflineConfigPlan(
    val sizes: List<Pair<AbstractList<*>, Int>>,
    val globalMax: Int,
)

internal class ForegroundWatcher(private val context: Context, private val onForeground: () -> Unit) {
    private var started = 0

    private val callbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            if (started++ == 0) onForeground()
        }

        override fun onActivityStopped(activity: Activity) {
            if (started > 0) started--
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityResumed(activity: Activity) = Unit
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    fun register() {
        val application = context.applicationContext as? Application ?: return
        application.registerActivityLifecycleCallbacks(callbacks)
    }
}

internal class OfflineConfigStore(private val context: Context) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun load(): OfflineConfigPlan {
        val raw = prefs.getString(KEY_CONFIG, null) ?: return OfflineConfigPlan(emptyList(), 0)
        return runCatching { decode(JSONObject(raw)) }
            .getOrElse { OfflineConfigPlan(emptyList(), 0) }
    }

    fun save(plan: OfflineConfigPlan) {
        prefs.edit().putString(KEY_CONFIG, encode(plan).toString()).apply()
    }

    private fun encode(plan: OfflineConfigPlan): JSONObject {
        val items = JSONArray()
        for ((list, count) in plan.sizes) {
            val item = JSONObject()
            item.put("count", count)
            when (list) {
                is TrackList.Album -> {
                    item.put("type", "trackAlbum")
                    item.put("albumId", list.albumId)
                }
                is TrackList.Playlist -> {
                    item.put("type", "trackPlaylist")
                    item.put("playlistId", list.playlistId)
                }
                is TrackList.Library -> {
                    item.put("type", "trackLibrary")
                    item.put("sortType", list.sortType.name)
                    item.put("sortOrder", list.sortOrder.name)
                    item.put("query", list.query)
                }
                TrackList.Empty -> item.put("type", "trackEmpty")
                is AlbumList.Artist -> {
                    item.put("type", "albumArtist")
                    item.put("artistId", list.artistId)
                }
                is AlbumList.Library -> {
                    item.put("type", "albumLibrary")
                    item.put("sortType", list.sortType.name)
                    item.put("sortOrder", list.sortOrder.name)
                    item.put("query", list.query)
                }
                is ArtistList.Library -> {
                    item.put("type", "artistLibrary")
                    item.put("sortType", list.sortType.name)
                    item.put("sortOrder", list.sortOrder.name)
                    item.put("query", list.query)
                }
                PlaylistList -> item.put("type", "playlists")
            }
            items.put(item)
        }
        return JSONObject()
            .put("globalMax", plan.globalMax)
            .put("items", items)
    }

    private fun decode(root: JSONObject): OfflineConfigPlan {
        val items = root.optJSONArray("items") ?: JSONArray()
        val sizes = ArrayList<Pair<AbstractList<*>, Int>>(items.length())
        for (index in 0 until items.length()) {
            val item = items.getJSONObject(index)
            val list = decodeList(item) ?: continue
            sizes += list to item.optInt("count", 0)
        }
        return OfflineConfigPlan(sizes, root.optInt("globalMax", 0))
    }

    private fun decodeList(item: JSONObject): AbstractList<*>? {
        return when (item.optString("type")) {
        "trackAlbum" -> TrackList.Album(item.optString("albumId"))
        "trackPlaylist" -> TrackList.Playlist(item.optString("playlistId"))
        "trackLibrary" -> TrackList.Library(
            decodeSortType(item) ?: return null,
            decodeSortOrder(item) ?: return null,
            item.optString("query"),
        )
        "trackEmpty" -> TrackList.Empty
        "albumArtist" -> AlbumList.Artist(item.optString("artistId"))
        "albumLibrary" -> AlbumList.Library(
            decodeSortType(item) ?: return null,
            decodeSortOrder(item) ?: return null,
            item.optString("query"),
        )
        "artistLibrary" -> ArtistList.Library(
            decodeSortType(item) ?: return null,
            decodeSortOrder(item) ?: return null,
            item.optString("query"),
        )
            "playlists" -> PlaylistList
            else -> null
        }
    }

    private fun decodeSortType(item: JSONObject): SortType? =
        runCatching { SortType.valueOf(item.optString("sortType")) }.getOrNull()

    private fun decodeSortOrder(item: JSONObject): SortOrder? =
        runCatching { SortOrder.valueOf(item.optString("sortOrder")) }.getOrNull()

    private companion object {
        const val PREFS_NAME = "media_library"
        const val KEY_CONFIG = "offline_config"
    }
}
