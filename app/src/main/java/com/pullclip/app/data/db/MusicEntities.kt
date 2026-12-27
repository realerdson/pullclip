package com.pullclip.app.data.db

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)

/** One song in a playlist, at [position] (0 first). */
@Entity(
    tableName = "playlist_entries",
    primaryKeys = ["playlistId", "trackUri"],
    foreignKeys = [ForeignKey(PlaylistEntity::class, ["id"], ["playlistId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("playlistId")],
)
data class PlaylistEntryEntity(val playlistId: Long, val trackUri: String, val position: Int)

@Entity(tableName = "favourites")
data class FavouriteEntity(@PrimaryKey val trackUri: String, val addedAt: Long)

/**
 * The cover found for a song, saved under the app's files ([path], null when none was found so
 * it isn't looked for again until [checkedAt] is old), with details from the online lookup.
 */
@Entity(tableName = "artwork")
data class ArtworkEntity(
    @PrimaryKey val trackKey: String,
    val path: String?,
    val foundTitle: String?,
    val foundArtist: String?,
    val foundAlbum: String?,
    val checkedAt: Long,
)

data class PlaylistRow(val id: Long, val name: String, val trackUri: String?)

@Dao
interface MusicDao {
    @Query("SELECT trackUri FROM favourites ORDER BY addedAt DESC")
    fun observeFavourites(): Flow<List<String>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addFavourite(entity: FavouriteEntity)

    @Query("DELETE FROM favourites WHERE trackUri = :trackUri")
    suspend fun removeFavourite(trackUri: String)

    /** Every playlist with its songs in order; a playlist with none has one row with a null song. */
    @Query(
        "SELECT p.id AS id, p.name AS name, e.trackUri AS trackUri FROM playlists p " +
            "LEFT JOIN playlist_entries e ON e.playlistId = p.id ORDER BY p.createdAt DESC, p.id DESC, e.position",
    )
    fun observePlaylists(): Flow<List<PlaylistRow>>

    @Insert
    suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylistRow(id: Long)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :id")
    suspend fun clearPlaylist(id: Long)

    /** Its songs too, without relying on SQLite foreign keys being switched on. */
    @Transaction
    suspend fun deletePlaylist(id: Long) {
        clearPlaylist(id)
        deletePlaylistRow(id)
    }

    @Query("SELECT COALESCE(MAX(position) + 1, 0) FROM playlist_entries WHERE playlistId = :id")
    suspend fun nextPosition(id: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertEntries(entries: List<PlaylistEntryEntity>)

    /** Adds songs at the end, skipping those already in it. */
    @Transaction
    suspend fun appendToPlaylist(id: Long, trackUris: List<String>) {
        val start = nextPosition(id)
        insertEntries(trackUris.distinct().mapIndexed { i, uri -> PlaylistEntryEntity(id, uri, start + i) })
    }

    @Query("DELETE FROM playlist_entries WHERE playlistId = :id AND trackUri = :trackUri")
    suspend fun removeEntry(id: Long, trackUri: String)

    @Query("SELECT * FROM artwork WHERE trackKey = :key")
    suspend fun artwork(key: String): ArtworkEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveArtwork(entity: ArtworkEntity)

    @Query("DELETE FROM artwork WHERE path IS NULL")
    suspend fun forgetArtworkMisses()

    @Query("DELETE FROM artwork")
    suspend fun clearArtwork()
}
