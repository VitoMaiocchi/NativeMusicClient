package ch.vitomaiocchi.navidromeclient.mediaLibrary.library.util

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Runs a blocking cache call off the caller's thread. The `LocalLibrary` seam is
 * synchronous - it is SQLite - so the library is the thing that makes it async
 * again, instead of every caller having to remember to.
 */
internal suspend fun <T> onCache(block: () -> T): T = withContext(Dispatchers.IO) { block() }
