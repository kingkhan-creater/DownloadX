package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.data.local.dao.BrowserHistoryDao
import com.example.data.local.dao.DownloadTaskDao
import com.example.data.local.dao.SpeedSampleDao
import com.example.data.local.dao.TorrentTaskDao
import com.example.data.local.entities.BrowserHistoryEntity
import com.example.data.local.entities.DownloadTaskEntity
import com.example.data.local.entities.SpeedSampleEntity
import com.example.data.local.entities.TorrentTaskEntity

@Database(
    entities = [
        DownloadTaskEntity::class,
        TorrentTaskEntity::class,
        BrowserHistoryEntity::class,
        SpeedSampleEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class DownloadXDatabase : RoomDatabase() {
    abstract fun downloadTaskDao(): DownloadTaskDao
    abstract fun torrentTaskDao(): TorrentTaskDao
    abstract fun browserHistoryDao(): BrowserHistoryDao
    abstract fun speedSampleDao(): SpeedSampleDao

    companion object {
        @Volatile
        private var INSTANCE: DownloadXDatabase? = null

        fun getInstance(context: Context): DownloadXDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    DownloadXDatabase::class.java,
                    "downloadx.db"
                ).build().also { INSTANCE = it }
            }
        }
    }
}
