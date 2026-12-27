package com.pullclip.app.data.music

import com.pullclip.app.data.db.FavouriteEntity
import com.pullclip.app.data.db.MusicDao
import com.pullclip.app.data.db.PlaylistEntity
import com.pullclip.app.data.db.PlaylistRow
import com.pullclip.app.domain.model.Playlist
import com.pullclip.app.domain.repository.PlaylistRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class RoomPlaylistRepository @Inject constructor(private val dao: MusicDao) : PlaylistRepository {

    override val favourites: Flow<Set<String>> = dao.observeFavourites().map { it.toSet() }

    override val playlists: Flow<List<Playlist>> = dao.observePlaylists().map(::toPlaylists)

    override suspend fun setFavourite(trackUri: String, favourite: Boolean) {
        if (favourite) dao.addFavourite(FavouriteEntity(trackUri, System.currentTimeMillis()))
        else dao.removeFavourite(trackUri)
    }

    override suspend fun createPlaylist(name: String, trackUris: List<String>): Long {
        val id = dao.insertPlaylist(PlaylistEntity(name = name.trim(), createdAt = System.currentTimeMillis()))
        if (trackUris.isNotEmpty()) dao.appendToPlaylist(id, trackUris)
        return id
    }

    override suspend fun renamePlaylist(id: Long, name: String) = dao.renamePlaylist(id, name.trim())
    override suspend fun deletePlaylist(id: Long) = dao.deletePlaylist(id)
    override suspend fun addToPlaylist(id: Long, trackUris: List<String>) = dao.appendToPlaylist(id, trackUris)
    override suspend fun removeFromPlaylist(id: Long, trackUri: String) = dao.removeEntry(id, trackUri)

    companion object {
        /** Joined rows (one per song, or one with no song for an empty playlist) back into playlists, in order. */
        fun toPlaylists(rows: List<PlaylistRow>): List<Playlist> {
            val order = LinkedHashMap<Long, Pair<String, MutableList<String>>>()
            rows.forEach { row ->
                val entry = order.getOrPut(row.id) { row.name to mutableListOf() }
                row.trackUri?.let(entry.second::add)
            }
            return order.map { (id, value) -> Playlist(id, value.first, value.second) }
        }
    }
}
