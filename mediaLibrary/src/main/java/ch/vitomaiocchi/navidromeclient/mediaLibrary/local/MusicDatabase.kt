package ch.vitomaiocchi.navidromeclient.mediaLibrary.local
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
        RemoteKeyEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
internal abstract class MusicDatabase : RoomDatabase() {
    abstract fun trackDao(): TrackDao
    abstract fun albumDao(): AlbumDao
    abstract fun artistDao(): ArtistDao
    abstract fun playlistDao(): PlaylistDao
    abstract fun trackListDao(): TrackListDao
    abstract fun albumListDao(): AlbumListDao
    abstract fun artistListDao(): ArtistListDao
    abstract fun artistAlbumDao(): ArtistAlbumDao
    abstract fun remoteKeyDao(): RemoteKeyDao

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
