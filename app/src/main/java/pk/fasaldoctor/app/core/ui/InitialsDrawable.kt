package pk.fasaldoctor.app.core.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.Drawable

/**
 * One or two initials, centred on the letters' real ink box (not on font line metrics), so no
 * locale font, Nastaliq line box or OEM font can push them off centre. Text size is a fraction of
 * the drawable's height.
 */
class InitialsDrawable(
    private val initials: String,
    color: Int,
    private val sizeFraction: Float = 0.36f,
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        textAlign = Paint.Align.LEFT
    }
    private val ink = Rect()

    override fun draw(canvas: Canvas) {
        if (initials.isEmpty()) return
        val b = bounds
        paint.textSize = b.height() * sizeFraction
        paint.getTextBounds(initials, 0, initials.length, ink)
        canvas.drawText(initials, b.exactCenterX() - ink.exactCenterX(), b.exactCenterY() - ink.exactCenterY(), paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
