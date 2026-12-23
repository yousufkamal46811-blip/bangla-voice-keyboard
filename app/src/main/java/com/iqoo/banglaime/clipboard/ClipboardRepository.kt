package com.iqoo.banglaime.clipboard

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.os.Build
import java.security.MessageDigest
import kotlinx.coroutines.flow.Flow

class ClipboardRepository(private val dao: ClipboardDao) {

    fun observeAll(): Flow<List<ClipboardItem>> = dao.observeAll()

    suspend fun saveClip(rawContent: String, nowMillis: Long = System.currentTimeMillis()) {
        val cleaned = rawContent.trim()
        if (cleaned.isEmpty() || cleaned.length > MAX_CLIP_LENGTH) return

        val hash = computeContentHash(cleaned)
        val existing = dao.findAllByHash(hash).firstOrNull { it.content == cleaned }
            ?: dao.findByContent(cleaned)

        if (existing != null) {
            dao.insert(
                existing.copy(
                    createdAt = nowMillis,
                    contentHash = hash,
                ),
            )
        } else {
            dao.insert(
                ClipboardItem(
                    content = cleaned,
                    createdAt = nowMillis,
                    isPinned = false,
                    contentHash = hash,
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
        const val MAX_CLIP_LENGTH = 100_000
        private const val EXTRA_IS_SENSITIVE_KEY = "android.content.extra.IS_SENSITIVE"

        fun computeContentHash(content: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
                .digest(content.toByteArray(Charsets.UTF_8))
            val hex = CharArray(digest.size * 2)
            val alphabet = "0123456789abcdef"
            for (i in digest.indices) {
                val v = digest[i].toInt() and 0xFF
                hex[i * 2] = alphabet[v ushr 4]
                hex[i * 2 + 1] = alphabet[v and 0x0F]
            }
            return String(hex)
        }

        fun isSensitiveClip(clip: ClipData?): Boolean {
            val extras = clip?.description?.extras ?: return false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                if (extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE, false)) return true
            }
            return extras.getBoolean(EXTRA_IS_SENSITIVE_KEY, false)
        }

        fun extractClipText(context: Context, clip: ClipData?): String? {
            if (clip == null || clip.itemCount <= 0) return null
            if (isSensitiveClip(clip)) return null
            val item = clip.getItemAt(0) ?: return null
            return runCatching {
                (item.text ?: item.coerceToText(context))?.toString()
            }.getOrNull()
        }
    }
}
