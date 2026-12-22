package com.iqoo.banglaime.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Typeface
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
        SMILEYS("স্মাইলি"),
        HANDS_HEARTS("হাত ও হার্ট"),
        FOOD_NATURE("প্রকৃতি"),
        SYMBOLS("চিহ্ন"),
    }

    private var selectedCategory = Category.VIRAL
    private val tabButtons = mutableMapOf<Category, TextView>()
    private val adapter: EmojiAdapter
    private var backspaceJob: Job? = null

    init {
        orientation = VERTICAL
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
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
                typeface = Typeface.DEFAULT_BOLD
                setPadding(dp(10), dp(4), dp(10), dp(4))
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(30)).apply {
                    marginEnd = dp(6)
                }
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    selectCategory(cat)
                }
            }
            tabButtons[cat] = btn
            tabRow.addView(btn)
        }
        tabScroll.addView(tabRow)
        addView(tabScroll)

        // Emoji grid
        adapter = EmojiAdapter { emoji ->
            prefs.recordRecentEmoji(emoji)
            listener.onEmojiSelected(emoji)
            if (selectedCategory == Category.RECENT) {
                refreshEmojis()
            }
        }
        val recycler = RecyclerView(context).apply {
            layoutManager = GridLayoutManager(context, 8)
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
                setTextColor(theme.keyText)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.DEFAULT_BOLD
                background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
                setPadding(dp(14), 0, dp(14), 0)
                layoutParams = LayoutParams(LayoutParams.WRAP_CONTENT, dp(34))
                setOnClickListener {
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onClose()
                }
            },
        )
        footer.addView(View(context).apply { layoutParams = LayoutParams(0, 1, 1f) })
        footer.addView(createRepeatableBackspace())
        addView(footer)

        // Start on Viral/Trending tab (or Recent if user has recents? Viral is showcase default!)
        selectCategory(Category.VIRAL)
    }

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
        refreshEmojis()
    }

    private fun refreshEmojis() {
        val list = when (selectedCategory) {
            Category.RECENT -> prefs.getRecentEmojis().ifEmpty { VIRAL_EMOJIS }
            Category.VIRAL -> VIRAL_EMOJIS
            Category.SMILEYS -> SMILEY_EMOJIS
            Category.HANDS_HEARTS -> HANDS_HEARTS_EMOJIS
            Category.FOOD_NATURE -> FOOD_NATURE_EMOJIS
            Category.SYMBOLS -> SYMBOL_EMOJIS
        }
        adapter.submit(list)
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createRepeatableBackspace(): View = ImageView(context).apply {
        setImageResource(R.drawable.ic_kb_backspace)
        setColorFilter(theme.keyText)
        scaleType = ImageView.ScaleType.CENTER_INSIDE
        contentDescription = "Backspace"
        background = theme.keyDrawable(dp(8).toFloat(), theme.keySpecialBackground)
        layoutParams = LayoutParams(dp(54), dp(34))
        setOnTouchListener { v, ev ->
            when (ev.action) {
                MotionEvent.ACTION_DOWN -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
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

    private inner class EmojiAdapter(
        private val onClick: (String) -> Unit,
    ) : RecyclerView.Adapter<EmojiAdapter.Holder>() {

        private var items: List<String> = emptyList()

        @SuppressLint("NotifyDataSetChanged")
        fun submit(next: List<String>) {
            items = next
            notifyDataSetChanged()
        }

        override fun getItemCount(): Int = items.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val tv = TextView(parent.context).apply {
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(44),
                )
                background = theme.keyDrawable(dp(8).toFloat(), android.graphics.Color.TRANSPARENT)
            }
            return Holder(tv)
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val emoji = items[position]
            holder.tv.text = emoji
            holder.tv.setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                onClick(emoji)
            }
        }

        inner class Holder(val tv: TextView) : RecyclerView.ViewHolder(tv)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    companion object {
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
