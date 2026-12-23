package com.iqoo.banglaime.clipboard

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ClipboardDao {

    @Query("SELECT * FROM clipboard_items ORDER BY is_pinned DESC, created_at DESC LIMIT 80")
    fun observeAll(): Flow<List<ClipboardItem>>

    @Query("SELECT * FROM clipboard_items WHERE content_hash = :contentHash")
    suspend fun findAllByHash(contentHash: String): List<ClipboardItem>

    @Query("SELECT * FROM clipboard_items WHERE content = :content LIMIT 1")
    suspend fun findByContent(content: String): ClipboardItem?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: ClipboardItem): Long

    @Query("UPDATE clipboard_items SET is_pinned = :isPinned WHERE id = :id")
    suspend fun updatePinState(id: Long, isPinned: Boolean)

    @Query("DELETE FROM clipboard_items WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM clipboard_items WHERE is_pinned = 0 AND created_at < :cutoffMillis")
    suspend fun deleteExpiredUnpinned(cutoffMillis: Long): Int

    @Query("DELETE FROM clipboard_items WHERE is_pinned = 0")
    suspend fun clearAllUnpinned(): Int
}
