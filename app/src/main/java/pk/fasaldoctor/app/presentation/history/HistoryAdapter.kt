package pk.fasaldoctor.app.presentation.history

import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.bindHealthStatus
import pk.fasaldoctor.app.core.ui.displayConfidence
import pk.fasaldoctor.app.core.ui.formatPercent
import pk.fasaldoctor.app.core.ui.formatScanTime
import pk.fasaldoctor.app.core.ui.labelRes
import pk.fasaldoctor.app.core.ui.loadScanPhoto
import pk.fasaldoctor.app.core.ui.scanTitle
import pk.fasaldoctor.app.databinding.ItemHistoryScanBinding
import pk.fasaldoctor.app.presentation.common.ScanListItem

class HistoryAdapter(
    private val onClick: (ScanListItem) -> Unit,
    private val onDelete: (ScanListItem) -> Unit,
) : ListAdapter<ScanListItem, HistoryAdapter.ViewHolder>(ScanListItemDiff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
        ItemHistoryScanBinding.inflate(LayoutInflater.from(parent.context), parent, false)
    )

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    inner class ViewHolder(private val binding: ItemHistoryScanBinding) : RecyclerView.ViewHolder(binding.root) {

        private var deleteActionId = NO_ACTION

        fun bind(item: ScanListItem) {
            val context = binding.root.context
            val scan = item.scan
            binding.title.text = context.scanTitle(scan, item.advice)
            binding.meta.text = context.getString(
                R.string.history_item_meta,
                context.getString(scan.crop.labelRes),
                context.formatScanTime(scan.createdAt),
            )
            binding.status.bindHealthStatus(item.advice.isHealthy)
            binding.confidence.text = context.formatPercent(scan.displayConfidence)
            binding.thumb.loadScanPhoto(scan.imagePath)
            binding.root.setOnClickListener { onClick(item) }

            // Swiping is not possible with TalkBack, so deleting is also an accessibility action.
            if (deleteActionId != NO_ACTION) ViewCompat.removeAccessibilityAction(binding.root, deleteActionId)
            deleteActionId = ViewCompat.addAccessibilityAction(
                binding.root,
                context.getString(R.string.cd_delete_scan),
            ) { _, _ ->
                onDelete(item)
                true
            }
        }
    }

    private companion object {
        const val NO_ACTION = -1
    }
}

object ScanListItemDiff : DiffUtil.ItemCallback<ScanListItem>() {
    override fun areItemsTheSame(oldItem: ScanListItem, newItem: ScanListItem) = oldItem.scan.id == newItem.scan.id
    override fun areContentsTheSame(oldItem: ScanListItem, newItem: ScanListItem) = oldItem == newItem
}
