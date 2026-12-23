package pk.fasaldoctor.app.presentation.map

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.databinding.BottomSheetDistrictBinding
import pk.fasaldoctor.app.databinding.ItemDistrictCountBinding
import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.OutbreakLabels
import pk.fasaldoctor.app.presentation.district.diseaseShortNameRes
import pk.fasaldoctor.app.presentation.district.districtName
import pk.fasaldoctor.app.presentation.district.labelRes

/**
 * One district's reports in the chosen period, per disease, with a note that the counts are
 * unverified app reports. Shares [OutbreakMapViewModel] with the map (its parent fragment).
 */
class DistrictDetailBottomSheet : BottomSheetDialogFragment() {

    private var _binding: BottomSheetDistrictBinding? = null
    private val binding get() = _binding!!

    private val viewModel: OutbreakMapViewModel by viewModels(ownerProducer = { requireParentFragment() })

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = BottomSheetDistrictBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val code = requireArguments().getString(ARG_CODE).orEmpty()
        viewLifecycleOwner.lifecycleScope.launch {
            val district = viewModel.district(code) ?: return@launch dismiss()
            bindHeader(district)
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(viewModel.counts, viewModel.period, viewModel.myDistrict) { c, p, d -> Triple(c, p, d) }
                    .collect { (counts, period, mine) ->
                        val b = _binding ?: return@collect
                        b.period.text = resources.getQuantityString(R.plurals.district_sheet_period, period.days, period.days)
                        val isMine = mine?.code == district.code
                        b.mineChip.isVisible = isMine
                        b.setMineButton.isVisible = !isMine
                        bindCounts(district, counts)
                    }
            }
        }
    }

    private fun bindHeader(district: District) {
        binding.title.text = requireContext().districtName(district)
        binding.province.setText(district.province.labelRes)
        binding.setMineButton.setOnClickListener {
            viewModel.setMyDistrict(district)
            dismiss()
        }
    }

    private fun bindCounts(district: District, counts: CountsState) {
        val b = _binding ?: return
        b.counts.removeAllViews()
        b.statusText.isVisible = counts !is CountsState.Loaded
        b.statusText.setText(if (counts is CountsState.Failed) R.string.map_failed else R.string.map_loading)
        val loaded = (counts as? CountsState.Loaded)?.counts ?: return
        val perLabel = loaded.byDistrict[district.code].orEmpty()
        b.statusText.isVisible = perLabel.values.sum() == 0
        b.statusText.setText(R.string.district_sheet_none)
        for (label in OutbreakLabels.DISEASES) {
            val row = ItemDistrictCountBinding.inflate(layoutInflater, b.counts, true)
            label.diseaseShortNameRes?.let(row.disease::setText)
            val n = perLabel[label] ?: 0
            row.count.text = resources.getQuantityString(R.plurals.report_count, n, n)
            row.root.alpha = if (n > 0) 1f else DIMMED_ALPHA
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        const val TAG = "district_detail"
        const val ARG_CODE = "district_code"
        private const val DIMMED_ALPHA = 0.55f
    }
}
