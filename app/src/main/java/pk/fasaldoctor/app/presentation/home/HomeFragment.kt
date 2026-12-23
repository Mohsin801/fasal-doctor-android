package pk.fasaldoctor.app.presentation.home

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.RecyclerView
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.MainActivity
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.CarouselDecoration
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.databinding.FragmentHomeBinding
import pk.fasaldoctor.app.databinding.ItemTipBinding
import pk.fasaldoctor.app.presentation.common.ScanListItem
import pk.fasaldoctor.app.presentation.district.DistrictChooser
import javax.inject.Inject

/** Home tab: greeting, quick scan, recent scans carousel, outbreak map and farming tips. */
@AndroidEntryPoint
class HomeFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentHomeBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HomeViewModel by viewModels()

    private val adapter = RecentScansAdapter(onClick = ::openScan)
    private lateinit var carousel: CarouselDecoration

    private val districtChooser = DistrictChooser(this) { viewModel.setDistrict(it) }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHomeBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.setLanguage(localeManager.currentLanguage(resources.configuration))

        binding.quickScanButton.setOnClickListener { selectTab(R.id.scanFragment) }
        binding.seeAllButton.setOnClickListener { selectTab(R.id.historyFragment) }
        binding.mapCard.setOnClickListener { openMap() }
        binding.openMapButton.setOnClickListener { openMap() }
        binding.recentList.adapter = adapter
        carousel = CarouselDecoration(
            gapPx = resources.getDimensionPixelSize(R.dimen.card_gap),
            maxCardWidthPx = resources.getDimensionPixelSize(R.dimen.recent_card_max_width),
        )
        carousel.attachTo(binding.recentList)
        addTips()

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.recent.collect(::renderRecent) }
                launch {
                    viewModel.askForDistrict.collect { ask ->
                        if (ask) {
                            // Marked first, so the dialog shows once per account even if it is cancelled.
                            viewModel.districtAsked()
                            districtChooser.show()
                        }
                    }
                }
            }
        }
    }

    private fun renderRecent(items: List<ScanListItem>?) {
        adapter.submitList(items.orEmpty()) {
            // Same height for every card, once the list has its width (see matchCardHeights).
            _binding?.recentList?.doOnLayout { list ->
                val recycler = list as RecyclerView
                adapter.matchCardHeights(recycler, carousel.cardWidth(recycler, adapter.itemCount))
            }
        }
        binding.recentList.isVisible = !items.isNullOrEmpty()
        binding.recentEmpty.isVisible = items != null && items.isEmpty()
        binding.seeAllButton.isVisible = !items.isNullOrEmpty()
    }

    private fun addTips() {
        val inflater = layoutInflater
        for ((icon, text) in TIPS) {
            ItemTipBinding.inflate(inflater, binding.tipsContainer, true).apply {
                tipIcon.setImageResource(icon)
                tipText.setText(text)
            }
        }
    }

    private fun openScan(item: ScanListItem) {
        val navController = findNavController()
        if (navController.currentDestination?.id == R.id.homeFragment) {
            navController.navigate(HomeFragmentDirections.actionHomeToResult(item.scan.id))
        }
    }

    private fun openMap() {
        val navController = findNavController()
        if (navController.currentDestination?.id == R.id.homeFragment) {
            navController.navigate(HomeFragmentDirections.actionHomeToOutbreakMap())
        }
    }

    private fun selectTab(id: Int) {
        (activity as? MainActivity)?.selectTab(id)
    }

    override fun onDestroyView() {
        binding.recentList.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        /** Short, general farming tips (bundled, offline). */
        val TIPS: List<Pair<Int, Int>> = listOf(
            tip(R.drawable.ic_wb_sunny, R.string.tip_rust_season),
            tip(R.drawable.ic_search, R.string.tip_whitefly),
            tip(R.drawable.ic_eco, R.string.tip_fertiliser),
            tip(R.drawable.ic_photo_camera, R.string.tip_photo),
            tip(R.drawable.ic_verified_user, R.string.tip_officer),
        )

        fun tip(@DrawableRes icon: Int, @StringRes text: Int) = icon to text
    }
}
