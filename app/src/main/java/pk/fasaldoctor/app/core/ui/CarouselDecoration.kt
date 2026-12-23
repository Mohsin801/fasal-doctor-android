package pk.fasaldoctor.app.core.ui

import android.graphics.Rect
import android.view.View
import androidx.recyclerview.widget.RecyclerView

/**
 * Even spacing for a horizontal card carousel whose RecyclerView has the screen padding on both
 * sides (with clipToPadding=false).
 *
 * - The gap goes only *between* cards, so the first and last card keep the same screen margin.
 * - Card width comes from the list's own width: up to two cards fill the row exactly inside the
 *   margins; with more, one card and a clearly cut part of the next show (1.6 cards), so the row
 *   looks scrollable and the cards stay wide enough for an Urdu title on one line.
 *   A fixed card width could leave the last card flush against the screen edge.
 * Works left-to-right and right-to-left (Urdu).
 */
class CarouselDecoration(
    private val gapPx: Int,
    private val maxCardWidthPx: Int,
) : RecyclerView.ItemDecoration() {

    override fun getItemOffsets(outRect: Rect, view: View, parent: RecyclerView, state: RecyclerView.State) {
        val position = parent.getChildAdapterPosition(view)
        if (position == RecyclerView.NO_POSITION) return
        if (position > 0) {
            if (parent.layoutDirection == View.LAYOUT_DIRECTION_RTL) outRect.right = gapPx else outRect.left = gapPx
        }
        val target = cardWidth(parent, state.itemCount)
        if (target <= 0) return
        // Called before the card is measured, so the new width is used in this layout pass.
        val params = view.layoutParams
        if (params.width != target) params.width = target
    }

    /**
     * Adds this decoration to [recycler]. RecyclerView caches decoration offsets, so when the
     * list's width changes (first layout, returning to the screen) they are invalidated and the
     * cards are sized again; otherwise cards laid out before the list had a width keep the XML
     * fallback width.
     */
    fun attachTo(recycler: RecyclerView) {
        recycler.addItemDecoration(this)
        recycler.addOnLayoutChangeListener { view, left, _, right, _, oldLeft, _, oldRight, _ ->
            if (right - left != oldRight - oldLeft) (view as RecyclerView).post { view.invalidateItemDecorations() }
        }
    }

    /** The card width for [count] cards in [parent] (0 while the list has no width yet). */
    fun cardWidth(parent: RecyclerView, count: Int): Int {
        val available = parent.width - parent.paddingStart - parent.paddingEnd
        if (available <= 0) return 0
        val width = if (count <= 2) (available - gapPx) / 2 else ((available - gapPx) / 1.6f).toInt()
        return width.coerceAtMost(maxCardWidthPx)
    }
}
