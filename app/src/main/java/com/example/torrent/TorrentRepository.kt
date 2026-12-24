package com.example.torrent

import com.example.data.local.dao.TorrentTaskDao
import com.example.data.local.entities.TorrentTaskEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

/**
 * Persists parsed magnet and .torrent metadata entries in Room.
 *
 * Honest v1 scope:
 * Full BitTorrent P2P swarming requires a native C++ engine (e.g. libtorrent4j).
 * To avoid bundling unknown native binaries, v1 implements real pure-Kotlin
 * Bencode / Magnet parsing, Room persistence, file list inspection, web-seed
 * HTTP download hand-off, and external torrent client hand-off.
 */
class TorrentRepository(private val dao: TorrentTaskDao) {
    val allTorrents: Flow<List<TorrentTaskEntity>> = dao.observeAll()

    fun observeById(id: String): Flow<TorrentTaskEntity?> = dao.observeById(id)

    suspend fun saveMetadata(metadata: TorrentMetadata): String {
        val id = UUID.randomUUID().toString()
        val now = System.currentTimeMillis()
        val serializedFiles = metadata.files.joinToString("\n") { "${it.index}|${it.sizeBytes}|${it.path}" }
        val entity = TorrentTaskEntity(
            id = id,
            name = metadata.name,
            infoHash = metadata.infoHash,
            sourceRef = metadata.rawUriOrPath,
            isMagnet = metadata.isMagnet,
            totalSizeBytes = metadata.totalSizeBytes,
            trackersJoined = metadata.trackers.joinToString("\n"),
            webSeedsJoined = metadata.webSeeds.joinToString("\n"),
            filesJson = serializedFiles,
            seedingEnabled = false,
            uploadLimitBytesPerSec = 0L,
            status = "METADATA_READY",
            createdAt = now,
            updatedAt = now
        )
        dao.upsert(entity)
        return id
    }

    suspend fun setSeeding(id: String, enabled: Boolean) {
        dao.updateSeeding(id, enabled, System.currentTimeMillis())
    }

    suspend fun setUploadLimit(id: String, limitBytesPerSec: Long) {
        dao.updateUploadLimit(id, limitBytesPerSec.coerceAtLeast(0L), System.currentTimeMillis())
    }

    suspend fun remove(id: String) {
        dao.deleteById(id)
    }

    fun decodeFiles(filesSerialized: String): List<TorrentFileEntry> {
        if (filesSerialized.isBlank()) return emptyList()
        return filesSerialized.lineSequence().mapNotNull { line ->
            val parts = line.split('|', limit = 3)
            if (parts.size < 3) null
            else TorrentFileEntry(
                index = parts[0].toIntOrNull() ?: 0,
                sizeBytes = parts[1].toLongOrNull() ?: 0L,
                path = parts[2]
            )
        }.toList()
    }
}
