package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [BookmarkEntity::class, HistoryEntity::class, DownloadEntity::class],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun historyDao(): HistoryDao
    abstract fun downloadDao(): DownloadDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "yarubrowse.db"
                ).build().also { db ->
                    INSTANCE = db
                    seedDefaultsIfNeeded(db)
                }
            }
        }

        private fun seedDefaultsIfNeeded(db: AppDatabase) {
            CoroutineScope(Dispatchers.IO).launch {
                val dao = db.bookmarkDao()
                if (dao.count() == 0) {
                    dao.insertAll(
                        listOf(
                            BookmarkEntity(
                                title = "DuckDuckGo",
                                url = "https://duckduckgo.com",
                                folder = "Pencarian",
                                accentColorHex = 0xFFDE5833,
                                isPinned = true
                            ),
                            BookmarkEntity(
                                title = "Wikipedia",
                                url = "https://id.wikipedia.org",
                                folder = "Referensi",
                                accentColorHex = 0xFF3366CC,
                                isPinned = true
                            ),
                            BookmarkEntity(
                                title = "GitHub",
                                url = "https://github.com",
                                folder = "Developer",
                                accentColorHex = 0xFF24292F,
                                isPinned = true
                            ),
                            BookmarkEntity(
                                title = "MDN Web Docs",
                                url = "https://developer.mozilla.org",
                                folder = "Developer",
                                accentColorHex = 0xFF0060DF,
                                isPinned = true
                            ),
                            BookmarkEntity(
                                title = "Ubuntu",
                                url = "https://ubuntu.com",
                                folder = "Linux",
                                accentColorHex = 0xFFE95420,
                                isPinned = true
                            ),
                            BookmarkEntity(
                                title = "Archive.org",
                                url = "https://archive.org",
                                folder = "Referensi",
                                accentColorHex = 0xFF4B5563,
                                isPinned = true
                            )
                        )
                    )
                }
            }
        }
    }
}
