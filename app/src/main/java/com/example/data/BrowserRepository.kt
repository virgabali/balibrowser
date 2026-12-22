package com.example.data

import com.example.model.BrowserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

class BrowserRepository(
    private val db: AppDatabase,
    private val settingsStore: SettingsStore
) {
    val bookmarks: Flow<List<BookmarkEntity>> = db.bookmarkDao().observeAll()
    val history: Flow<List<HistoryEntity>> = db.historyDao().observeRecent()
    val downloads: Flow<List<DownloadEntity>> = db.downloadDao().observeAll()
    val settings: StateFlow<BrowserSettings> = settingsStore.settings

    fun updateSettings(transform: (BrowserSettings) -> BrowserSettings) = settingsStore.update(transform)

    suspend fun toggleBookmark(title: String, url: String): Boolean {
        val existing = db.bookmarkDao().findByUrl(url)
        return if (existing != null) {
            db.bookmarkDao().deleteById(existing.id)
            false
        } else {
            val palette = listOf(0xFFE95420, 0xFF0067C0, 0xFF0F766E, 0xFF77216F, 0xFF2C8A1F, 0xFF3366CC)
            val color = palette[(url.hashCode().and(Int.MAX_VALUE)) % palette.size]
            db.bookmarkDao().insert(
                BookmarkEntity(
                    title = title.ifBlank { url },
                    url = url,
                    folder = "Umum",
                    accentColorHex = color,
                    isPinned = false
                )
            )
            true
        }
    }

    suspend fun addBookmark(title: String, url: String, folder: String, isPinned: Boolean) {
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        db.bookmarkDao().insert(
            BookmarkEntity(
                title = title.ifBlank { normalized },
                url = normalized,
                folder = folder.ifBlank { "Umum" },
                isPinned = isPinned
            )
        )
    }

    suspend fun updateBookmark(bookmark: BookmarkEntity) = db.bookmarkDao().update(bookmark)
    suspend fun deleteBookmark(id: Long) = db.bookmarkDao().deleteById(id)

    suspend fun addHistory(title: String, url: String) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
            db.historyDao().insert(HistoryEntity(title = title.ifBlank { url }, url = url))
        }
    }

    suspend fun deleteHistoryItem(id: Long) = db.historyDao().deleteById(id)
    suspend fun clearHistory() = db.historyDao().clearAll()

    suspend fun insertDownload(entity: DownloadEntity): Long = db.downloadDao().insert(entity)
    suspend fun updateDownload(entity: DownloadEntity) = db.downloadDao().update(entity)
    suspend fun getDownloadById(id: Long): DownloadEntity? = db.downloadDao().getById(id)
    suspend fun deleteDownload(id: Long) = db.downloadDao().deleteById(id)

    suspend fun exportBackupJson(): String {
        val allBookmarks = db.bookmarkDao().getAllNow()
        return settingsStore.exportToJson(allBookmarks)
    }

    suspend fun importBackupJson(rawJson: String, replaceBookmarks: Boolean): Pair<Boolean, Int> {
        val result = settingsStore.parseBackupJson(rawJson)
        if (replaceBookmarks) {
            db.bookmarkDao().deleteAll()
            db.bookmarkDao().insertAll(result.bookmarks)
        } else {
            val existingUrls = db.bookmarkDao().getAllNow().map { it.url }.toSet()
            val newOnes = result.bookmarks.filter { it.url !in existingUrls }
            if (newOnes.isNotEmpty()) db.bookmarkDao().insertAll(newOnes)
        }
        return result.settingsRestored to result.bookmarks.size
    }
}
