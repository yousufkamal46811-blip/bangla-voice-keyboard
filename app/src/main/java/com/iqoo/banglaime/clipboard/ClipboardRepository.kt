package com.iqoo.banglaime.clipboard

import kotlinx.coroutines.flow.Flow

class ClipboardRepository(private val dao: ClipboardDao) {

    fun observeAll(): Flow<List<ClipboardItem>> = dao.observeAll()

    suspend fun saveClip(rawContent: String, nowMillis: Long = System.currentTimeMillis()) {
        val cleaned = rawContent.trim()
        if (cleaned.isEmpty() || cleaned.length > MAX_CLIP_LENGTH) return

        val existing = dao.findByContent(cleaned)
        if (existing != null) {
            dao.insert(
                existing.copy(
                    createdAt = nowMillis,
                ),
            )
        } else {
            dao.insert(
                ClipboardItem(
                    content = cleaned,
                    createdAt = nowMillis,
                    isPinned = false,
                ),
            )
        }
    }

    suspend fun updatePinState(id: Long, isPinned: Boolean) {
        dao.updatePinState(id, isPinned)
    }

    suspend fun deleteById(id: Long) {
        dao.deleteById(id)
    }

    suspend fun clearAllUnpinned(): Int {
        return dao.clearAllUnpinned()
    }

    suspend fun deleteExpiredUnpinned(ttlMinutes: Int, nowMillis: Long = System.currentTimeMillis()): Int {
        val cutoffMillis = nowMillis - ttlMinutes.toLong() * 60_000L
        return dao.deleteExpiredUnpinned(cutoffMillis)
    }

    companion object {
        private const val MAX_CLIP_LENGTH = 4000
    }
}
