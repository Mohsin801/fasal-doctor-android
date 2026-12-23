package pk.fasaldoctor.app.presentation.district

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.setFragmentResult
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.databinding.BottomSheetDistrictPickerBinding
import pk.fasaldoctor.app.databinding.ItemDistrictBinding
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import java.util.Locale
import javax.inject.Inject

/**
 * Searchable list of all districts (Urdu or English names). Works offline. The choice goes back
 * to the parent fragment as a fragment result ([REQUEST_KEY], [KEY_CODE]); see [DistrictChooser].
 */
@AndroidEntryPoint
class DistrictPickerBottomSheet : BottomSheetDialogFragment() {

    @Inject lateinit var districtRepository: DistrictRepository

    private var _binding: BottomSheetDistrictPickerBinding? = null
    private val binding get() = _binding!!

    private var all: List<District> = emptyList()
    private val adapter = DistrictAdapter { district ->
        setFragmentResult(REQUEST_KEY, bundleOf(KEY_CODE to district.code))
        dismiss()
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetDistrictPickerBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // Opens full height, so the list and the keyboard both fit.
        (dialog as? BottomSheetDialog)?.behavior?.apply {
            state = BottomSheetBehavior.STATE_EXPANDED
            skipCollapsed = true
        }
        binding.list.layoutParams.height = (resources.displayMetrics.heightPixels * LIST_HEIGHT_FRACTION).toInt()
        binding.list.adapter = adapter
        binding.searchInput.doAfterTextChanged { filter(it?.toString().orEmpty()) }

        viewLifecycleOwner.lifecycleScope.launch {
            all = districtRepository.districts()
            filter(binding.searchInput.text?.toString().orEmpty())
        }
    }

    private fun filter(query: String) {
        val q = query.trim().lowercase(Locale.ROOT)
        val items = if (q.isEmpty()) all else all.filter { d ->
            d.name.lowercase(Locale.ROOT).contains(q) || d.nameUr.contains(q) ||
                getString(d.province.labelRes).lowercase(Locale.ROOT).contains(q)
        }
        adapter.submitList(items)
        _binding?.empty?.isVisible = all.isNotEmpty() && items.isEmpty()
    }

    override fun onDestroyView() {
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private class DistrictAdapter(
        private val onClick: (District) -> Unit,
    ) : ListAdapter<District, DistrictAdapter.ViewHolder>(Diff) {

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            ViewHolder(ItemDistrictBinding.inflate(LayoutInflater.from(parent.context), parent, false))

        override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

        inner class ViewHolder(private val binding: ItemDistrictBinding) : RecyclerView.ViewHolder(binding.root) {
            fun bind(district: District) {
                val context = binding.root.context
                binding.name.text = context.districtName(district)
                binding.province.setText(district.province.labelRes)
                binding.root.setOnClickListener { onClick(district) }
            }
        }

        private object Diff : DiffUtil.ItemCallback<District>() {
            override fun areItemsTheSame(oldItem: District, newItem: District) = oldItem.code == newItem.code
            override fun areContentsTheSame(oldItem: District, newItem: District) = oldItem == newItem
        }
    }

    companion object {
        const val TAG = "district_picker"
        const val REQUEST_KEY = "district_picker_result"
        const val KEY_CODE = "district_code"
        private const val LIST_HEIGHT_FRACTION = 0.6
    }
}
