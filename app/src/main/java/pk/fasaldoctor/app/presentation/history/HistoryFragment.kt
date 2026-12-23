package pk.fasaldoctor.app.presentation.history

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import androidx.recyclerview.widget.ItemTouchHelper
import com.facebook.shimmer.ShimmerFrameLayout
import com.google.android.material.snackbar.BaseTransientBottomBar
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.MainActivity
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.labelRes
import pk.fasaldoctor.app.databinding.FragmentHistoryBinding
import pk.fasaldoctor.app.domain.model.Crop
import javax.inject.Inject

/**
 * Saved scans, newest first (Room, offline). Crop filter chips, swipe (or TalkBack action) to
 * delete with Undo, a shimmer skeleton while loading and an empty state. Tapping a scan reopens
 * the shared result screen.
 */
@AndroidEntryPoint
class HistoryFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentHistoryBinding? = null
    private val binding get() = _binding!!

    private val viewModel: HistoryViewModel by viewModels()

    private val adapter = HistoryAdapter(
        onClick = { item ->
            val navController = findNavController()
            if (navController.currentDestination?.id == R.id.historyFragment) {
                navController.navigate(HistoryFragmentDirections.actionHistoryToResult(item.scan.id))
            }
        },
        onDelete = { item -> viewModel.delete(item.scan.id) },
    )

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentHistoryBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.setLanguage(localeManager.currentLanguage(resources.configuration))

        binding.list.adapter = adapter
        ItemTouchHelper(
            SwipeToDeleteCallback(requireContext()) { position ->
                adapter.currentList.getOrNull(position)?.let { viewModel.delete(it.scan.id) }
            }
        ).attachToRecyclerView(binding.list)

        binding.filterGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            viewModel.setFilter(
                when (checkedIds.firstOrNull()) {
                    R.id.chip_wheat -> Crop.WHEAT
                    R.id.chip_cotton -> Crop.COTTON
                    else -> null
                }
            )
        }
        binding.emptyScanButton.setOnClickListener { (activity as? MainActivity)?.selectTab(R.id.scanFragment) }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch {
                    viewModel.filter.collect { crop ->
                        val chipId = when (crop) {
                            Crop.WHEAT -> R.id.chip_wheat
                            Crop.COTTON -> R.id.chip_cotton
                            null -> R.id.chip_all
                        }
                        if (binding.filterGroup.checkedChipId != chipId) binding.filterGroup.check(chipId)
                    }
                }
                launch { viewModel.deleted.collect(::showUndo) }
            }
        }
    }

    private fun render(state: HistoryUiState) {
        val loading = state is HistoryUiState.Loading
        val shimmer = binding.shimmer.root as ShimmerFrameLayout
        shimmer.isVisible = loading
        if (loading) shimmer.startShimmer() else shimmer.stopShimmer()

        val content = state as? HistoryUiState.Content
        adapter.submitList(content?.items.orEmpty())
        val empty = content != null && content.items.isEmpty()
        binding.list.isVisible = content != null && !empty
        binding.emptyState.isVisible = empty
        if (empty) {
            val crop = content?.filter
            if (crop == null) {
                binding.emptyTitle.setText(R.string.history_empty_title)
                binding.emptyBody.setText(R.string.history_empty_body)
            } else {
                binding.emptyTitle.text = getString(R.string.history_empty_filtered_title, getString(crop.labelRes))
                binding.emptyBody.setText(R.string.history_empty_filtered_body)
            }
        }
    }

    private fun showUndo(scanId: String) {
        Snackbar.make(binding.root, R.string.history_deleted, UNDO_DURATION_MS)
            .setAction(R.string.history_undo) { viewModel.undoDelete(scanId) }
            .addCallback(object : BaseTransientBottomBar.BaseCallback<Snackbar>() {
                override fun onDismissed(bar: Snackbar, event: Int) {
                    // A newer delete's snackbar replaced this one: that one will commit both.
                    if (event != DISMISS_EVENT_ACTION && event != DISMISS_EVENT_CONSECUTIVE) viewModel.commitDeletes()
                }
            })
            .show()
    }

    override fun onDestroyView() {
        binding.list.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        const val UNDO_DURATION_MS = 5_000
    }
}
