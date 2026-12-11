package com.gr4nt.aurabrowser.data.db

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "history", indices = [Index("lastVisited"), Index("visitCount")])
data class HistoryEntry(
    @PrimaryKey val url: String,
    val title: String,
    val host: String,
    val visitCount: Int,
    val lastVisited: Long,
)

@Entity(tableName = "bookmarks", indices = [Index(value = ["url"]), Index("favorite")])
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val url: String,
    val title: String,
    val favorite: Boolean,
    val position: Int,
    val createdAt: Long,
)

@Entity(tableName = "reading_list")
data class ReadingItem(
    @PrimaryKey val url: String,
    val title: String,
    val addedAt: Long,
    val read: Boolean = false,
    /** Path of an offline copy, saved in Phase 6. */
    val offlinePath: String? = null,
)

/** Open tabs, saved so they come back after the app is closed. Private tabs are never saved. */
@Entity(tableName = "tabs")
data class TabRecord(
    @PrimaryKey val id: String,
    val url: String,
    val title: String,
    val groupId: Long?,
    val position: Int,
    val lastAccessed: Long,
    val desktopMode: Boolean,
)

@Entity(tableName = "tab_groups")
data class TabGroupRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
)
