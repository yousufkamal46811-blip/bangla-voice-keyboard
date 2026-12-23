package com.iqoo.banglaime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.recyclerview.widget.GridLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.example.R
import com.iqoo.banglaime.ime.KeyboardThemeSpec
import com.iqoo.banglaime.prefs.KeyboardPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

interface EmojiPanelListener {
    fun onEmojiSelected(emoji: String)
    fun onStickerSelected(sticker: BanglaSticker)
    fun onBackspace()
    fun onClose()
}

@SuppressLint("ViewConstructor")
class EmojiPanelView(
    context: Context,
    private val prefs: KeyboardPreferences,
    private val theme: KeyboardThemeSpec,
    private val scope: CoroutineScope,
    private val listener: EmojiPanelListener,
) : LinearLayout(context) {

    private enum class Category(val label: String) {
        RECENT("সাম্প্রতিক"),
        VIRAL("ভাইরাল 🔥"),
        STICKERS("🎭 স্টিকার"),
        COMBOS("✨ কম্বো"),
        SMILEYS("স্মাইলি"),
        HANDS_HEARTS("হাত ও হার্ট"),
        FOOD_NATURE("প্রকৃতি"),
        SYMBOLS("চিহ্ন"),
    }

    private sealed class GridItem {
        data class EmojiCell(val value: String) : GridItem()
        data class ComboCell(val value: String) : GridItem()
        data class StickerCell(val sticker: BanglaSticker) : GridItem()
    }

    private var selectedCategory = Category.VIRAL
    private val tabButtons = mutableMapOf<Category, TextView>()
    private val gridLayoutManager: GridLayoutManager
    private val adapter: PanelAdapter
    private var backspaceJob: Job? = null

    init {
        orientation = VERTICAL
        isSoundEffectsEnabled = false
        setBackgroundColor(theme.background)
        setPadding(dp(6), dp(4), dp(6), dp(4))
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT)

        // Category tabs strip
        val tabScroll = HorizontalScrollView(context).apply {
            isHorizontalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(34))
        }
        val tabRow = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        Category.entries.forEach { cat ->
            val btn = TextView(context).apply {
                text = cat.label
                gravity = Gravity.CENTER
                isSoundEffectsEnabled = false
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(10), dp(4), dp(10), dp(4))
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    selectCategory(cat)
                }
            }
            tabButtons[cat] = btn
            tabRow.addView(btn)
        }
        tabScroll.addView(tabRow)
        addView(tabScroll)

        // Multi-type Grid (8-col emojis, 3-col combos/kaomoji, 2-col Bangla sticker cards)
        gridLayoutManager = GridLayoutManager(context, 8)
        adapter = PanelAdapter(
            onEmojiClick = { emoji ->
                prefs.recordRecentEmoji(emoji)
                listener.onEmojiSelected(emoji)
                if (selectedCategory == Category.RECENT) {
                    refreshItems()
                }
            },
            onComboClick = { combo ->
                prefs.recordRecentEmoji(combo)
                listener.onEmojiSelected(combo)
            },
            onStickerClick = { sticker ->
                listener.onStickerSelected(sticker)
            },
        )
        val recycler = RecyclerView(context).apply {
            layoutManager = gridLayoutManager
            this.adapter = this@EmojiPanelView.adapter
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f).apply {
                topMargin = dp(4)
                bottomMargin = dp(4)
            }
        }
        addView(recycler)

        // Bottom control bar: Back to Keys + Repeatable Backspace
        val footer = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, dp(38))
        }
        footer.addView(
            TextView(context).apply {
                text = "ABC / কখগ"
                gravity = Gravity.CENTER
                isSoundEffectsEnabled = false
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34))
                setOnClickListener {
                    performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onClose()
                }
            },
        )
        footer.addView(View(context).apply { layoutParams = LayoutParams(0, 1, 1f) })
        footer.addView(createRepeatableBackspace())
        addView(footer)

        selectCategory(Category.VIRAL)
        muteAllClickSoundsRecursively()
    }

    override fun playSoundEffect(soundConstant: Int) = Unit

    override fun onDetachedFromWindow() {
        backspaceJob?.cancel()
        super.onDetachedFromWindow()
    }

    private fun selectCategory(category: Category) {
        selectedCategory = category
        tabButtons.forEach { (cat, view) ->
            val active = cat == category
            view.setTextColor(if (active) theme.keyActionText else theme.keyText)
            view.background = theme.keyDrawable(
                dp(15).toFloat(),
                if (active) theme.accentPrimary else theme.keyBackground,
            )
        }
        gridLayoutManager.spanCount = when (category) {
            Category.STICKERS -> 2
            Category.COMBOS -> 3
            else -> 8
        }
        refreshItems()
    }

    private fun refreshItems() {
        val list: List<GridItem> = when (selectedCategory) {
            Category.RECENT -> prefs.getRecentEmojis().ifEmpty { VIRAL_EMOJIS }.map { GridItem.EmojiCell(it) }
            Category.VIRAL -> VIRAL_EMOJIS.map { GridItem.EmojiCell(it) }
            Category.STICKERS -> StickerSender.STICKERS.map { GridItem.StickerCell(it) }
            Category.COMBOS -> VIRAL_COMBOS_AND_KAOMOJI.map { GridItem.ComboCell(it) }
            Category.SMILEYS -> SMILEY_EMOJIS.map { GridItem.EmojiCell(it) }
            Category.HANDS_HEARTS -> HANDS_HEARTS_EMOJIS.map { GridItem.EmojiCell(it) }
            Category.FOOD_NATURE -> FOOD_NATURE_EMOJIS.map { GridItem.EmojiCell(it) }
            Category.SYMBOLS -> SYMBOL_EMOJIS.map { GridItem.EmojiCell(it) }
        }
        adapter.submit(list)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createRepeatableBackspace(): View = ImageView(context).apply {
        setImageResource(R.drawable.ic_kb_backspace)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = "Backspace"
        isSoundEffectsEnabled = false
        background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
        layoutParams = LayoutParams(dp(54), dp(34))
        setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onBackspace()
                    backspaceJob?.cancel()
                    backspaceJob = scope.launch {
                        delay(320L)
                        while (isActive) {
                            listener.onBackspace()
                            delay(55L)
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    backspaceJob?.cancel()
                    true
                }
                else -> false
            }
        }
    }

    private inner class PanelAdapter(
        private val onEmojiClick: (String) -> Unit,
        private val onComboClick: (String) -> Unit,
        private val onStickerClick: (BanglaSticker) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var items: List<GridItem> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(next: List<GridItem>) {
            items = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun getItemViewType(position: Int): Int = when (items[position]) {
            is GridItem.EmojiCell -> TYPE_EMOJI
            is GridItem.ComboCell -> TYPE_COMBO
            is GridItem.StickerCell -> TYPE_STICKER
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            return when (viewType) {
                TYPE_STICKER -> {
                    val card = SilentLinearLayout(parent.context).apply {
                        orientation = HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        isSoundEffectsEnabled = false
                        setPadding(dp(10), dp(8), dp(10), dp(8))
                        layoutParams = RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(56),
                        ).apply {
                            setMargins(dp(4), dp(4), dp(4), dp(4))
                        }
                    }
                    val emojiTv = TextView(parent.context).apply {
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                        layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply {
                            marginEnd = dp(8)
                        }
                    }
                    val captionTv = TextView(parent.context).apply {
                        setTextColor(Color.WHITE)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.DEFAULT_BOLD
                        maxLines = 2
                        layoutParams = LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f)
                    }
                    card.addView(emojiTv)
                    card.addView(captionTv)
                    StickerHolder(card, emojiTv, captionTv)
                }
                TYPE_COMBO -> {
                    val tv = SilentTextView(parent.context).apply {
                        gravity = Gravity.CENTER
                        isSoundEffectsEnabled = false
                        setTextColor(theme.keyText)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                        typeface = Typeface.DEFAULT_BOLD
                        maxLines = 1
                        setPadding(dp(6), dp(4), dp(6), dp(4))
                        layoutParams = RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(44),
                        ).apply {
                            setMargins(dp(3), dp(3), dp(3), dp(3))
                        }
                        background = theme.keyDrawable(dp(10).toFloat(), theme.keyBackground, strokePx = dp(1))
                    }
                    TextCellHolder(tv)
                }
                else -> {
                    val tv = SilentTextView(parent.context).apply {
                        gravity = Gravity.CENTER
                        isSoundEffectsEnabled = false
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                        layoutParams = RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            dp(44),
                        )
                        background = theme.keyDrawable(dp(8).toFloat(), Color.TRANSPARENT)
                    }
                    TextCellHolder(tv)
                }
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (val item = items[position]) {
                is GridItem.EmojiCell -> {
                    val h = holder as TextCellHolder
                    h.tv.text = item.value
                    h.tv.setOnClickListener {
                        it.performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                        onEmojiClick(item.value)
                    }
                }
                is GridItem.ComboCell -> {
                    val h = holder as TextCellHolder
                    h.tv.text = item.value
                    h.tv.setOnClickListener {
                        it.performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                        onComboClick(item.value)
                    }
                }
                is GridItem.StickerCell -> {
                    val h = holder as StickerHolder
                    val s = item.sticker
                    h.emojiTv.text = s.emoji
                    h.captionTv.text = s.caption
                    h.card.background = GradientDrawable(
                        GradientDrawable.Orientation.TL_BR,
                        intArrayOf(s.bgStartColor, s.bgEndColor),
                    ).apply {
                        cornerRadius = dp(14).toFloat()
                        setStroke(dp(1), Color.argb(120, 255, 255, 255))
                    }
                    h.card.setOnClickListener {
                        it.performKeyboardHaptic(prefs.hapticFeedbackEnabled, HapticFeedbackConstants.KEYBOARD_TAP)
                        onStickerClick(s)
                    }
                }
            }
        }

        inner class TextCellHolder(val tv: TextView) : RecyclerView.ViewHolder(tv)

        inner class StickerHolder(
            val card: LinearLayout,
            val emojiTv: TextView,
            val captionTv: TextView,
        ) : RecyclerView.ViewHolder(card)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
        private const val TYPE_EMOJI = 0
        private const val TYPE_COMBO = 1
        private const val TYPE_STICKER = 2

        val VIRAL_COMBOS_AND_KAOMOJI = listOf(
            "👁️👄👁️",
            "👉👈🥺",
            "🤌✨",
            "💀🥀",
            "🤡🎪",
            "🔥💯",
            "🫡🇧🇩",
            "☕🌧️",
            "🧠💥",
            "🫶❤️",
            "🥳🎉",
            "😤💢",
            "¯\\_(ツ)_/¯",
            "(╯°□°)╯︵ ┻━┻",
            "(づ｡◕‿‿◕｡)づ",
            "(ಥ﹏ಥ)",
            "(⌐■_■)",
            "ʕ•ᴥ•ʔ",
        )

        val VIRAL_EMOJIS = listOf(
            "😂", "🤣", "😭", "🥺", "❤️", "🔥", "💀", "🗿",
            "🤡", "🫡", "🫠", "🥹", "🫶", "🤌", "💔", "🥀",
            "💯", "✨", "🙏", "👍", "🥰", "😍", "😘", "😅",
            "🙄", "🤔", "🤫", "🤭", "🫣", "😤", "😡", "🤯",
            "🥳", "😎", "👀", "👑", "🎉", "🌹", "🇧🇩",
        )

        val SMILEY_EMOJIS = listOf(
            "😀", "😃", "😄", "😁", "😆", "😊", "😇", "🙂",
            "🙃", "😉", "😌", "😋", "😜", "🤪", "🤨", "🧐",
            "🤓", "🤩", "😒", "😞", "😔", "😟", "😕", "🙁",
            "😣", "😖", "😫", "😩", "😢", "😮‍💨", "😱", "😨",
            "😰", "😥", "😓", "🤗", "😴", "🤤", "🤢", "🤧",
        )

        val HANDS_HEARTS_EMOJIS = listOf(
            "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍",
            "🤎", "💕", "💞", "💓", "💗", "💖", "💘", "💝",
            "👍", "👎", "👏", "🙌", "👐", "🤲", "🤝", "🙏",
            "✌️", "🤞", "🤟", "🤘", "🤙", "👌", "🤏", "👈",
            "👉", "👆", "👇", "☝️", "✋", "🤚", "👋", "💪",
        )

        val FOOD_NATURE_EMOJIS = listOf(
            "🌹", "🌺", "🌸", "🌼", "🌻", "🌿", "🍀", "🍁",
            "🌙", "⭐", "☀️", "🌈", "🌧️", "⚡", "❄️", "🌊",
            "☕", "🍵", "🧋", "🍛", "🍗", "🍕", "🍔", "🍟",
            "🍰", "🍫", "🥭", "🍉", "🍓", "🍇", "🍎", "🍌",
        )

        val SYMBOL_EMOJIS = listOf(
            "🇧🇩", "🕌", "🕋", "☪️", "🏏", "⚽", "🎮", "🎵",
            "📱", "💻", "🎙️", "📸", "🚀", "✈️", "🚗", "🏠",
            "✅", "❌", "⚠️", "❓", "❗", "💬", "📌", "🔔",
            "⭐", "🌟", "💫", "🏆", "🥇", "🎯", "💡", "🔑",
        )
    }
}
