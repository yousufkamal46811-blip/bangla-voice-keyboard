package com.iqoo.banglaime.ui

import android.content.Context
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import java.util.WeakHashMap

/**
 * Permanent zero-audio enforcement for the keyboard IME and companion UI.
 * Recursively disables view sound effects and attaches a hierarchy listener
 * so dynamically inflated children (emoji cells, clipboard rows, numpad keys,
 * popups) are muted automatically.
 */
private val mutedViewGroups = WeakHashMap<ViewGroup, Boolean>()

private val silentHierarchyListener = object : ViewGroup.OnHierarchyChangeListener {
    override fun onChildViewAdded(parent: View?, child: View?) {
        child?.muteAllClickSoundsRecursively()
    }

    override fun onChildViewRemoved(parent: View?, child: View?) = Unit
}

fun View.muteAllClickSoundsRecursively() {
    isSoundEffectsEnabled = false
    if (this is ViewGroup) {
        if (mutedViewGroups[this] != true) {
            mutedViewGroups[this] = true
            setOnHierarchyChangeListener(silentHierarchyListener)
        }
        for (i in 0 until childCount) {
            getChildAt(i)?.muteAllClickSoundsRecursively()
        }
    }
}

fun View.performKeyboardHaptic(
    enabled: Boolean,
    feedbackConstant: Int = HapticFeedbackConstants.KEYBOARD_TAP,
) {
    if (enabled) {
        performHapticFeedback(feedbackConstant)
    }
}

open class SilentFrameLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentLinearLayout @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentTextView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : TextView(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ImageView(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : ScrollView(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentHorizontalScrollView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : HorizontalScrollView(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}

open class SilentRecyclerView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : RecyclerView(context, attrs, defStyleAttr) {
    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit
}
