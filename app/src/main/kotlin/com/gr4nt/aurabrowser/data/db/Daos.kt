package com.gr4nt.aurabrowser.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
abstract class HistoryDao {
    @Query("SELECT * FROM history ORDER BY lastVisited DESC LIMIT :limit")
    abstract fun recent(limit: Int = 500): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history ORDER BY visitCount DESC, lastVisited DESC LIMIT :limit")
    abstract fun frequent(limit: Int = 8): Flow<List<HistoryEntry>>

    @Query("SELECT * FROM history WHERE url LIKE '%' || :q || '%' OR title LIKE '%' || :q || '%' ORDER BY visitCount DESC LIMIT :limit")
    abstract suspend fun search(q: String, limit: Int = 6): List<HistoryEntry>

    @Query("SELECT * FROM history WHERE url = :url")
    abstract suspend fun get(url: String): HistoryEntry?

    @Upsert
    abstract suspend fun upsert(entry: HistoryEntry)

    @Query("DELETE FROM history WHERE url = :url")
    abstract suspend fun delete(url: String)

    @Query("DELETE FROM history")
    abstract suspend fun clear()

    @Transaction
    open suspend fun recordVisit(url: String, title: String, host: String, now: Long) {
        val old = get(url)
        upsert(
            HistoryEntry(
                url = url,
                title = title.ifBlank { old?.title ?: host },
                host = host,
                visitCount = (old?.visitCount ?: 0) + 1,
                lastVisited = now,
            ),
        )
    }
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE favorite = 1 ORDER BY position, createdAt")
    fun favorites(): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks ORDER BY favorite DESC, position, createdAt")
    fun all(): Flow<List<Bookmark>>

    @Query("SELECT * FROM bookmarks WHERE url = :url LIMIT 1")
    fun byUrl(url: String): Flow<Bookmark?>

    @Query("SELECT * FROM bookmarks WHERE url LIKE '%' || :q || '%' OR title LIKE '%' || :q || '%' LIMIT :limit")
    suspend fun search(q: String, limit: Int = 4): List<Bookmark>

    @Query("SELECT COALESCE(MAX(position), 0) + 1 FROM bookmarks")
    suspend fun nextPosition(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(bookmark: Bookmark): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM bookmarks WHERE url = :url")
    suspend fun deleteUrl(url: String)
}

@Dao
interface ReadingListDao {
    @Query("SELECT * FROM reading_list ORDER BY read, addedAt DESC")
    fun all(): Flow<List<ReadingItem>>

    @Upsert
    suspend fun upsert(item: ReadingItem)

    @Query("DELETE FROM reading_list WHERE url = :url")
    suspend fun delete(url: String)
}

@Dao
abstract class TabDao {
    @Query("SELECT * FROM tabs ORDER BY position")
    abstract suspend fun all(): List<TabRecord>

    @Query("SELECT * FROM tab_groups ORDER BY createdAt")
    abstract suspend fun groups(): List<TabGroupRecord>

    @Insert
    abstract suspend fun insertGroup(group: TabGroupRecord): Long

    @Query("DELETE FROM tab_groups WHERE id = :id")
    abstract suspend fun deleteGroup(id: Long)

    @Query("UPDATE tab_groups SET name = :name WHERE id = :id")
    abstract suspend fun renameGroup(id: Long, name: String)

    @Query("DELETE FROM tabs")
    abstract suspend fun clear()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    abstract suspend fun insertAll(tabs: List<TabRecord>)

    @Transaction
    open suspend fun replaceAll(tabs: List<TabRecord>) {
        clear()
        insertAll(tabs)
    }
}
