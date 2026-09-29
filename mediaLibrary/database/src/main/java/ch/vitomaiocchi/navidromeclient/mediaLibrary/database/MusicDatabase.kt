package ch.vitomaiocchi.navidromeclient.mediaLibrary.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        TrackEntity::class,
        AlbumEntity::class,
        ArtistEntity::class,
        PlaylistEntity::class,
        TrackListEntryEntity::class,
        TrackListMetaEntity::class,
        AlbumListEntryEntity::class,
        ArtistListEntryEntity::class,
        ArtistAlbumEntryEntity::class,
        AlbumListMetaEntity::class,
        ArtistListMetaEntity::class,
    ],
    version = 4,
    exportSchema = false,
)
abstract class MusicDatabase : RoomDatabase() {
    internal abstract fun trackDao(): TrackDao
    internal abstract fun albumDao(): AlbumDao
    internal abstract fun artistDao(): ArtistDao
    internal abstract fun playlistDao(): PlaylistDao
    internal abstract fun trackListDao(): TrackListDao
    internal abstract fun albumListDao(): AlbumListDao
    internal abstract fun artistListDao(): ArtistListDao
    internal abstract fun artistAlbumDao(): ArtistAlbumDao

    companion object {
        /**
         * The database only ever mirrors what the server already has, so it is
         * disposable: there are no local edits to migrate. The version is still
         * bumped whenever an entity changes, because that is what makes Room run
         * the upgrade path at all - and that path is a destructive rebuild,
         * which drops a cache written by an older schema instead of failing the
         * identity check and taking the app down on launch.
         */
        fun build(context: Context): MusicDatabase =
            Room.databaseBuilder(context.applicationContext, MusicDatabase::class.java, "music.db")
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
