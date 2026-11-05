/*
Type II File
Both humans and (AI/autonomous agents) may modify this file.
However all AI changes must be kept to an absolute minimum.
AI agents may not write or modify any comments. Any AI code
must be written in a way where it is understandable without comments.
*/

package ch.vitomaiocchi.navidromeclient

import android.database.sqlite.SQLiteDatabase
import ch.vitomaiocchi.navidromeclient.interfaces.types.variants.PlaylistList
import ch.vitomaiocchi.navidromeclient.mediaLibrary.BackendCredentials
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StaleMusicCacheTest {

    @Test
    fun `a cache written by an older schema is rebuilt instead of crashing`() {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("music.db")
        file.parentFile?.mkdirs()

        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
            db.execSQL("INSERT INTO room_master_table (id, identity_hash) VALUES (42, 'stale-hash')")
            db.execSQL("CREATE TABLE stale_table (x INTEGER)")
            db.version = 1
        }

        val backend = AppBackend(
            context = context,
            scope = CoroutineScope(SupervisorJob()),
            credentials = BackendCredentials("https://nd.example", "listener", "secret"),
            dummyLibrary = false,
            dummyPlayer = false,
        )

        runBlocking { withTimeout(10_000) { backend.mediaLibrary.getList(PlaylistList).first() } }

        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery(
                "SELECT name FROM sqlite_master WHERE type='table' AND name='stale_table'",
                null,
            ).use { cursor ->
                assertFalse("the old schema's tables must be dropped", cursor.moveToFirst())
            }
        }
    }
}
