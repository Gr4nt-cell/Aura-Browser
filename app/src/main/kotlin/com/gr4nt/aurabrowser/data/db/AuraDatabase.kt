package com.gr4nt.aurabrowser.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [HistoryEntry::class, Bookmark::class, ReadingItem::class, TabRecord::class, TabGroupRecord::class],
    version = 1,
    exportSchema = true,
)
abstract class AuraDatabase : RoomDatabase() {
    abstract fun history(): HistoryDao
    abstract fun bookmarks(): BookmarkDao
    abstract fun readingList(): ReadingListDao
    abstract fun tabs(): TabDao
}
