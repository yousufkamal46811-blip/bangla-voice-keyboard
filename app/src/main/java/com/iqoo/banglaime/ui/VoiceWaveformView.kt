package com.iqoo.banglaime.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.util.AttributeSet
import android.view.View
import kotlin.math.abs
import kotlin.math.sin

class VoiceWaveformView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : View(context, attrs, defStyleAttr) {

    private val barCount = 24
    private val amplitudes = FloatArray(barCount) { 0.08f }
    private val targetAmplitudes = FloatArray(barCount) { 0.08f }
    private val barRect = RectF()

    private var isFallbackMode = false
    private var phase = 0f
    private var activeEnergy = 0f

    private val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private var emeraldShader: LinearGradient? = null
    private var amberShader: LinearGradient? = null

    init {
        isSoundEffectsEnabled = false
    }

    override fun playSoundEffect(soundConstant: Int) = Unit

    fun pushRmsLevel(rmsDb: Float, isFallback: Boolean) {
        isFallbackMode = isFallback
        // Support Android SpeechRecognizer (~ -2f..10f) and raw dB levels cleanly
        val normalized = ((rmsDb + 2f) / 12f).coerceIn(0.06f, 1.0f)
        activeEnergy = activeEnergy * 0.45f + normalized * 0.55f
        phase += 0.42f

        val center = (barCount - 1) / 2f
        for (i in 0 until barCount) {
            val distFromCenter = abs(i - center) / center
            val envelope = (1f - distFromCenter * 0.68f).coerceAtLeast(0.18f)
            val ripple = 0.72f + 0.28f * sin(phase + i * 0.55f)
            val next = (activeEnergy * envelope * ripple).coerceIn(0.10f, 1.0f)
            targetAmplitudes[i] = next
            amplitudes[i] = amplitudes[i] * 0.35f + next * 0.65f
        }
        postInvalidateOnAnimation()
    }

    fun reset() {
        isFallbackMode = false
        activeEnergy = 0f
        phase = 0f
        for (i in 0 until barCount) {
            amplitudes[i] = 0.08f
            targetAmplitudes[i] = 0.08f
        }
        postInvalidateOnAnimation()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w <= 0 || h <= 0) return

        emeraldShader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            intArrayOf(
                Color.parseColor("#059669"),
                Color.parseColor("#10B981"),
                Color.parseColor("#34D399"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )

        amberShader = LinearGradient(
            0f,
            0f,
            w.toFloat(),
            h.toFloat(),
            intArrayOf(
                Color.parseColor("#D97706"),
                Color.parseColor("#F59E0B"),
                Color.parseColor("#FBBF24"),
            ),
            null,
            Shader.TileMode.CLAMP,
        )
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val availWidth = (width - paddingLeft - paddingRight).toFloat()
        val availHeight = (height - paddingTop - paddingBottom).toFloat()
        if (availWidth <= 0f || availHeight <= 0f) return

        barPaint.shader = if (isFallbackMode) amberShader else emeraldShader
        glowPaint.color = if (isFallbackMode) {
            Color.argb(42, 245, 158, 11)
        } else {
            Color.argb(42, 16, 185, 129)
        }

        val slotWidth = availWidth / barCount
        val barWidth = (slotWidth * 0.56f).coerceAtLeast(3f)
        val cornerRadius = barWidth / 2f
        val centerY = paddingTop + availHeight / 2f
        val maxBarHeight = availHeight * 0.92f
        val minBarHeight = (availHeight * 0.14f).coerceAtLeast(barWidth)

        for (i in 0 until barCount) {
            val h = (minBarHeight + (maxBarHeight - minBarHeight) * amplitudes[i])
                .coerceIn(minBarHeight, maxBarHeight)
            val left = paddingLeft + i * slotWidth + (slotWidth - barWidth) / 2f
            val top = centerY - h / 2f
            val right = left + barWidth
            val bottom = centerY + h / 2f

            if (activeEnergy > 0.22f) {
                barRect.set(left - 1.5f, top - 2f, right + 1.5f, bottom + 2f)
                canvas.drawRoundRect(barRect, cornerRadius + 1.5f, cornerRadius + 1.5f, glowPaint)
            }

            barRect.set(left, top, right, bottom)
            canvas.drawRoundRect(barRect, cornerRadius, cornerRadius, barPaint)
        }
    }
}
