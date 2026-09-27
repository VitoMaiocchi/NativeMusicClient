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
    version = 1,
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
        fun build(context: Context): MusicDatabase =
            Room.databaseBuilder(context.applicationContext, MusicDatabase::class.java, "music.db")
                .build()
    }
}
