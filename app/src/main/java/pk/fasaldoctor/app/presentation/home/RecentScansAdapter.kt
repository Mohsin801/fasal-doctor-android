package pk.fasaldoctor.app.presentation.home

import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.displayConfidence
import pk.fasaldoctor.app.core.ui.formatPercent
import pk.fasaldoctor.app.core.ui.formatScanTime
import pk.fasaldoctor.app.core.ui.loadScanPhoto
import pk.fasaldoctor.app.core.ui.scanTitle
import pk.fasaldoctor.app.databinding.ItemRecentScanBinding
import pk.fasaldoctor.app.presentation.common.ScanListItem
import pk.fasaldoctor.app.presentation.history.ScanListItemDiff
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

class RecentScansAdapter(
    private val onClick: (ScanListItem) -> Unit,
) : ListAdapter<ScanListItem, RecentScansAdapter.ViewHolder>(ScanListItemDiff) {

    /** Height every card gets, so the row lines up when one title wraps (0 = its own height). */
    var cardHeight: Int = 0
        private set

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemRecentScanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    /**
     * Measures every card's content offscreen at [cardWidth] and gives all cards the tallest
     * height. Only one or two cards are on screen at a time, so the row itself cannot know a
     * taller card further along. A shorter card keeps its text at the top; the extra space is at
     * its bottom.
     */
    fun matchCardHeights(parent: RecyclerView, cardWidth: Int) {
        if (cardWidth <= 0 || itemCount == 0) return
        val probe = ViewHolder(ItemRecentScanBinding.inflate(LayoutInflater.from(parent.context), parent, false))
        val widthSpec = View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY)
        val heightSpec = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
        val tallest = (0 until itemCount).maxOf { position ->
            probe.bindText(getItem(position))
            probe.itemView.measure(widthSpec, heightSpec)
            probe.itemView.measuredHeight
        }
        if (tallest != cardHeight) {
            cardHeight = tallest
            notifyItemRangeChanged(0, itemCount)
        }
    }

    inner class ViewHolder(private val binding: ItemRecentScanBinding) : RecyclerView.ViewHolder(binding.root) {

        fun bind(item: ScanListItem) {
            bindText(item)
            binding.root.minimumHeight = cardHeight
            binding.photo.loadScanPhoto(item.scan.imagePath)
            binding.root.setOnClickListener { onClick(item) }
        }

        /** Everything that decides the card's height (the photo has a fixed height). */
        fun bindText(item: ScanListItem) {
            val context = binding.root.context
            val scan = item.scan
            val healthy = item.advice.isHealthy
            binding.title.text = context.scanTitle(scan, item.advice)
            // "Disease found · 98%": the status in its colour, the confidence neutral (a green or
            // red number would read as good or bad on its own).
            val percent = context.formatPercent(scan.displayConfidence)
            val meta = context.getString(
                R.string.history_item_meta,
                context.getString(if (healthy) R.string.result_status_healthy else R.string.result_status_disease),
                percent,
            )
            val styled = SpannableString(meta)
            val at = meta.lastIndexOf(percent)
            if (at >= 0) {
                val neutral = MaterialColors.getColor(binding.status, MaterialR.attr.colorOnSurfaceVariant)
                styled.setSpan(ForegroundColorSpan(neutral), at, at + percent.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            binding.status.text = styled
            binding.status.setTextColor(
                MaterialColors.getColor(binding.status, if (healthy) AppCompatR.attr.colorPrimary else AppCompatR.attr.colorError)
            )
            binding.time.text = context.formatScanTime(scan.createdAt)
        }
    }
}
