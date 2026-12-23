package pk.fasaldoctor.app.presentation.history

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import pk.fasaldoctor.app.R
import kotlin.math.roundToInt
import com.google.android.material.R as MaterialR

/** Swipe a history card either way to delete it; a red panel with a bin icon shows underneath. */
class SwipeToDeleteCallback(
    context: Context,
    private val onSwiped: (position: Int) -> Unit,
) : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.START or ItemTouchHelper.END) {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(context, MaterialR.attr.colorErrorContainer, 0)
    }
    private val icon = ContextCompat.getDrawable(context, R.drawable.ic_delete)!!.mutate().apply {
        setTint(MaterialColors.getColor(context, MaterialR.attr.colorOnErrorContainer, 0))
    }
    private val radius = context.resources.getDimension(R.dimen.space_xl)
    private val iconMargin = context.resources.getDimensionPixelSize(R.dimen.space_xl)
    private val rect = RectF()

    override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder) = false

    override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) {
        val position = viewHolder.bindingAdapterPosition
        if (position != RecyclerView.NO_POSITION) onSwiped(position)
    }

    override fun onChildDraw(
        c: Canvas,
        recyclerView: RecyclerView,
        viewHolder: RecyclerView.ViewHolder,
        dX: Float,
        dY: Float,
        actionState: Int,
        isCurrentlyActive: Boolean,
    ) {
        val item = viewHolder.itemView
        if (dX != 0f) {
            rect.set(item.left.toFloat(), item.top.toFloat(), item.right.toFloat(), item.bottom.toFloat())
            c.drawRoundRect(rect, radius, radius, paint)
            val size = icon.intrinsicWidth
            val top = item.top + (item.height - size) / 2
            val left = if (dX > 0) item.left + iconMargin else item.right - iconMargin - size
            icon.setBounds(left, top, left + size, top + size)
            icon.alpha = (minOf(1f, kotlin.math.abs(dX) / (size + 2 * iconMargin)) * 255).roundToInt()
            icon.draw(c)
        }
        super.onChildDraw(c, recyclerView, viewHolder, dX, dY, actionState, isCurrentlyActive)
    }
}
