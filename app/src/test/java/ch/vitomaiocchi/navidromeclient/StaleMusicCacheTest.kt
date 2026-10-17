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

/**
 * Reproduces the launch crash: a device that had already run an older build
 * carries a `music.db` whose schema no longer matches the code but whose version
 * number was never bumped, so Room's identity check rejects it on first open.
 *
 * The cache is disposable, so opening it must rebuild it instead - a crash here
 * is the app dying on the first frame that reads the library.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StaleMusicCacheTest {

    @Test
    fun `a cache written by an older schema is rebuilt instead of crashing`() {
        val context = RuntimeEnvironment.getApplication()
        val file = context.getDatabasePath("music.db")
        file.parentFile?.mkdirs()

        // What the device had: the right file, an old schema, a foreign identity.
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
        )

        // Opening the cache used to throw; it must now drop and rebuild it.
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
