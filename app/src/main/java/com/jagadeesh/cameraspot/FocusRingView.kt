package com.jagadeesh.cameraspot

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.view.animation.DecelerateInterpolator
import androidx.core.content.ContextCompat

/** Transient focus target ring drawn over the camera preview. */
class FocusRingView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f * resources.displayMetrics.density
        color = android.graphics.Color.WHITE
    }
    private val rect = RectF()
    private val ringSize = 72f * resources.displayMetrics.density

    init { alpha = 0f; scaleX = 1.25f; scaleY = 1.25f }

    fun showAt(x: Float, y: Float) {
        rect.set(x - ringSize / 2, y - ringSize / 2, x + ringSize / 2, y + ringSize / 2)
        alpha = 1f
        scaleX = 1.25f
        scaleY = 1.25f
        animate().cancel()
        animate().scaleX(1f).scaleY(1f).setDuration(180).setInterpolator(DecelerateInterpolator()).withEndAction {
            animate().alpha(0f).setStartDelay(650).setDuration(220).start()
        }.start()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRoundRect(rect, 10f, 10f, paint)
        val d = 7f * resources.displayMetrics.density
        canvas.drawCircle(rect.right - d, rect.top + d, 2.5f * d, paint)
    }
}
