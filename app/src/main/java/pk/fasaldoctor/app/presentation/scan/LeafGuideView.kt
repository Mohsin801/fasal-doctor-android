package pk.fasaldoctor.app.presentation.scan

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import pk.fasaldoctor.app.R
import kotlin.math.min

/**
 * Camera overlay: dims everything outside a centred rounded square and draws corner brackets.
 * The model looks at the centre square of the photo, so a leaf inside this frame is what it sees.
 */
class LeafGuideView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    private val density = resources.displayMetrics.density
    private val cornerRadius = 22f * density
    private val armLength = 44f * density

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.camera_scrim)
    }
    private val bracketPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(context, R.color.camera_guide)
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    private val frame = RectF()
    private val scrimPath = Path().apply { fillType = Path.FillType.EVEN_ODD }
    private val bracketPath = Path()
    private val arc = RectF()

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val side = min(w, h) * FRAME_FRACTION
        frame.set((w - side) / 2f, (h - side) / 2f, (w + side) / 2f, (h + side) / 2f)

        scrimPath.reset()
        scrimPath.addRect(0f, 0f, w.toFloat(), h.toFloat(), Path.Direction.CW)
        scrimPath.addRoundRect(frame, cornerRadius, cornerRadius, Path.Direction.CW)

        buildBrackets()
    }

    private fun buildBrackets() {
        val r = cornerRadius
        val d = 2 * r
        with(frame) {
            bracketPath.reset()
            // Top-left
            bracketPath.moveTo(left, top + armLength)
            bracketPath.lineTo(left, top + r)
            arc.set(left, top, left + d, top + d)
            bracketPath.arcTo(arc, 180f, 90f)
            bracketPath.lineTo(left + armLength, top)
            // Top-right
            bracketPath.moveTo(right - armLength, top)
            bracketPath.lineTo(right - r, top)
            arc.set(right - d, top, right, top + d)
            bracketPath.arcTo(arc, 270f, 90f)
            bracketPath.lineTo(right, top + armLength)
            // Bottom-right
            bracketPath.moveTo(right, bottom - armLength)
            bracketPath.lineTo(right, bottom - r)
            arc.set(right - d, bottom - d, right, bottom)
            bracketPath.arcTo(arc, 0f, 90f)
            bracketPath.lineTo(right - armLength, bottom)
            // Bottom-left
            bracketPath.moveTo(left + armLength, bottom)
            bracketPath.lineTo(left + r, bottom)
            arc.set(left, bottom - d, left + d, bottom)
            bracketPath.arcTo(arc, 90f, 90f)
            bracketPath.lineTo(left, bottom - armLength)
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawPath(scrimPath, scrimPaint)
        canvas.drawPath(bracketPath, bracketPaint)
    }

    private companion object {
        /** Slightly inside the full centre square, so a leaf in the frame is surely in the crop. */
        const val FRAME_FRACTION = 0.86f
    }
}
