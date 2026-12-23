package com.iqoo.banglaime.ui

import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import androidx.core.content.FileProvider
import androidx.core.view.inputmethod.EditorInfoCompat
import androidx.core.view.inputmethod.InputConnectionCompat
import androidx.core.view.inputmethod.InputContentInfoCompat
import java.io.File
import java.io.FileOutputStream

data class BanglaSticker(
    val id: String,
    val emoji: String,
    val caption: String,
    val fallbackText: String,
    val bgStartColor: Int,
    val bgEndColor: Int,
    val borderColor: Int = Color.WHITE,
)

object StickerSender {

    enum class SendResult {
        SENT_IMAGE,
        SENT_TEXT_FALLBACK,
    }

    val STICKERS: List<BanglaSticker> = listOf(
        BanglaSticker(
            id = "ha_ha_ha",
            emoji = "😂",
            caption = "হা হা হা!",
            fallbackText = "😂 হা হা হা! 🤣🤣",
            bgStartColor = 0xFFFF7A18.toInt(),
            bgEndColor = 0xFFAF002D.toInt(),
        ),
        BanglaSticker(
            id = "osthir_bhai",
            emoji = "🔥",
            caption = "অস্থির ভাই!",
            fallbackText = "🔥 অস্থির ভাই! 💯",
            bgStartColor = 0xFFFF512F.toInt(),
            bgEndColor = 0xFFDD2476.toInt(),
        ),
        BanglaSticker(
            id = "pocket_faka",
            emoji = "💸",
            caption = "পকেট ফাঁকা!",
            fallbackText = "💸 পকেট ফাঁকা! 😭",
            bgStartColor = 0xFF11998E.toInt(),
            bgEndColor = 0xFF0B4F6C.toInt(),
        ),
        BanglaSticker(
            id = "matha_nosto",
            emoji = "🤯",
            caption = "মাথা নষ্ট!",
            fallbackText = "🤯 মাথা নষ্ট! 💥",
            bgStartColor = 0xFF7F00FF.toInt(),
            bgEndColor = 0xFFE100FF.toInt(),
        ),
        BanglaSticker(
            id = "chill_bro",
            emoji = "😎",
            caption = "চিল ব্রো",
            fallbackText = "😎 চিল ব্রো ✨",
            bgStartColor = 0xFF00B4DB.toInt(),
            bgEndColor = 0xFF0052D4.toInt(),
        ),
        BanglaSticker(
            id = "kanna_pacche",
            emoji = "😭",
            caption = "কান্না পাচ্ছে",
            fallbackText = "😭 কান্না পাচ্ছে 💔",
            bgStartColor = 0xFF3A7BD5.toInt(),
            bgEndColor = 0xFF2B3A67.toInt(),
        ),
        BanglaSticker(
            id = "salute_boss",
            emoji = "🫡",
            caption = "স্যালুট বস",
            fallbackText = "🫡 স্যালুট বস! 👑",
            bgStartColor = 0xFF0F9B0F.toInt(),
            bgEndColor = 0xFF004E42.toInt(),
        ),
        BanglaSticker(
            id = "khaichi_re",
            emoji = "💀",
            caption = "খাইছি রে!",
            fallbackText = "💀 খাইছি রে! 🥀",
            bgStartColor = 0xFF373B44.toInt(),
            bgEndColor = 0xFF181B22.toInt(),
        ),
        BanglaSticker(
            id = "bepar_ki",
            emoji = "🤔",
            caption = "ব্যাপার কী?",
            fallbackText = "🤔 ব্যাপার কী? 👀",
            bgStartColor = 0xFFF7971E.toInt(),
            bgEndColor = 0xFFD96B00.toInt(),
        ),
        BanglaSticker(
            id = "onek_dhonnobad",
            emoji = "🙏",
            caption = "অনেক ধন্যবাদ",
            fallbackText = "🙏 অনেক ধন্যবাদ ❤️",
            bgStartColor = 0xFF009688.toInt(),
            bgEndColor = 0xFF004D40.toInt(),
        ),
        BanglaSticker(
            id = "bhalobasha_nio",
            emoji = "❤️",
            caption = "ভালোবাসা নিও",
            fallbackText = "❤️ ভালোবাসা নিও 🫶",
            bgStartColor = 0xFFEB3349.toInt(),
            bgEndColor = 0xFFC2185B.toInt(),
        ),
        BanglaSticker(
            id = "cha_khaben",
            emoji = "☕",
            caption = "চা খাবেন?",
            fallbackText = "☕ চা খাবেন? 🌧️",
            bgStartColor = 0xFF8E5A2B.toInt(),
            bgEndColor = 0xFF4A2C14.toInt(),
        ),
        BanglaSticker(
            id = "ghum_pacche",
            emoji = "😴",
            caption = "ঘুম পাচ্ছে",
            fallbackText = "😴 ঘুম পাচ্ছে 💤",
            bgStartColor = 0xFF4B6CB7.toInt(),
            bgEndColor = 0xFF182848.toInt(),
        ),
        BanglaSticker(
            id = "mejaj_gorom",
            emoji = "😡",
            caption = "মেজাজ গরম",
            fallbackText = "😡 মেজাজ গরম! 💢",
            bgStartColor = 0xFFCB2D3E.toInt(),
            bgEndColor = 0xFF7A0916.toInt(),
        ),
        BanglaSticker(
            id = "ekdom_sera",
            emoji = "💯",
            caption = "একদম সেরা",
            fallbackText = "💯 একদম সেরা! 🔥",
            bgStartColor = 0xFF1D976C.toInt(),
            bgEndColor = 0xFF0E6B4B.toInt(),
        ),
        BanglaSticker(
            id = "lojja_pelam",
            emoji = "🫣",
            caption = "লজ্জা পেলাম",
            fallbackText = "🫣 লজ্জা পেলাম 👉👈",
            bgStartColor = 0xFFD6419C.toInt(),
            bgEndColor = 0xFF7A1FA2.toInt(),
        ),
    )

    fun sendSticker(
        context: Context,
        editorInfo: EditorInfo?,
        ic: InputConnection?,
        sticker: BanglaSticker,
    ): SendResult {
        if (ic == null) return SendResult.SENT_TEXT_FALLBACK

        val supportsPng = editorInfo != null && supportsPngMimeType(editorInfo)
        if (supportsPng) {
            val committed = runCatching {
                val pngFile = ensureStickerPng(context, sticker)
                val authority = "${context.packageName}.stickerprovider"
                val uri = FileProvider.getUriForFile(context, authority, pngFile)
                val description = ClipDescription(sticker.caption, arrayOf("image/png"))
                val contentInfo = InputContentInfoCompat(uri, description, null)
                InputConnectionCompat.commitContent(
                    ic,
                    editorInfo,
                    contentInfo,
                    InputConnectionCompat.INPUT_CONTENT_GRANT_READ_URI_PERMISSION,
                    null,
                )
            }.getOrDefault(false)

            if (committed) {
                return SendResult.SENT_IMAGE
            }
        }

        ic.commitText("${sticker.fallbackText} ", 1)
        return SendResult.SENT_TEXT_FALLBACK
    }

    fun supportsPngMimeType(editorInfo: EditorInfo): Boolean {
        val mimes = EditorInfoCompat.getContentMimeTypes(editorInfo)
        return mimes.any { mime ->
            ClipDescription.compareMimeTypes(mime, "image/png") ||
                mime.equals("image/*", ignoreCase = true) ||
                mime.equals("*/*", ignoreCase = true)
        }
    }

    fun ensureStickerPng(context: Context, sticker: BanglaSticker): File {
        val dir = File(context.cacheDir, "stickers").apply {
            if (!exists()) mkdirs()
        }
        val outFile = File(dir, "sticker_${sticker.id}_v1.png")
        if (outFile.exists() && outFile.length() > 128L) {
            return outFile
        }

        val size = 512
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.TRANSPARENT)

        val margin = 28f
        val rect = RectF(margin, margin, size - margin, size - margin)
        val cornerRadius = 86f

        // Subtle drop shadow behind sticker badge
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(90, 0, 0, 0)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(rect.left, rect.top + 10f, rect.right, rect.bottom + 10f),
            cornerRadius,
            cornerRadius,
            shadowPaint,
        )

        // Vibrant gradient background card
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                rect.left,
                rect.top,
                rect.right,
                rect.bottom,
                sticker.bgStartColor,
                sticker.bgEndColor,
                Shader.TileMode.CLAMP,
            )
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, bgPaint)

        // Crisp white die-cut sticker outline
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sticker.borderColor
            style = Paint.Style.STROKE
            strokeWidth = 18f
        }
        canvas.drawRoundRect(rect, cornerRadius, cornerRadius, borderPaint)

        // Gloss highlight arc at top
        val glossPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(38, 255, 255, 255)
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(
            RectF(rect.left + 26f, rect.top + 22f, rect.right - 26f, rect.top + 160f),
            56f,
            56f,
            glossPaint,
        )

        // Large centered emoji
        val emojiPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            textSize = 184f
        }
        val emojiBaseline = 252f
        canvas.drawText(sticker.emoji, size / 2f, emojiBaseline, emojiPaint)

        // Bold Bangla caption pill at bottom
        val captionPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = 56f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(8f, 0f, 3f, Color.argb(170, 0, 0, 0))
        }
        val maxTextWidth = (size - 96).coerceAtLeast(240)
        val layout = StaticLayout.Builder
            .obtain(sticker.caption, 0, sticker.caption.length, captionPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setMaxLines(2)
            .build()

        canvas.save()
        val textTop = (size - margin - 46f - layout.height).coerceAtLeast(310f)
        canvas.translate((size - maxTextWidth) / 2f, textTop)
        layout.draw(canvas)
        canvas.restore()

        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, fos)
        }
        bitmap.recycle()
        return outFile
    }
}
