package pk.fasaldoctor.app.presentation.onboarding

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.content.res.ColorStateList
import android.widget.LinearLayout
import androidx.activity.OnBackPressedCallback
import androidx.activity.addCallback
import androidx.core.view.isInvisible
import androidx.core.view.updateLayoutParams
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.transition.AutoTransition
import androidx.transition.TransitionManager
import androidx.viewpager2.widget.ViewPager2
import com.google.android.material.color.MaterialColors
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.databinding.FragmentOnboardingBinding
import javax.inject.Inject

/** Three-page intro shown once, on first launch. Page 1 also picks the app language. */
@AndroidEntryPoint
class OnboardingFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentOnboardingBinding? = null
    private val binding get() = _binding!!

    private val viewModel: OnboardingViewModel by viewModels()
    private var backCallback: OnBackPressedCallback? = null

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) = renderPage(position)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentOnboardingBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        // No bottom bar here, so this screen pads for both system bars itself.
        binding.root.applySystemBarsPadding(top = true, bottom = true)

        binding.pager.adapter = OnboardingPagerAdapter(
            pages = ONBOARDING_PAGES,
            currentLanguage = localeManager.currentLanguage(resources.configuration),
            onLanguageSelected = viewModel::selectLanguage,
        )
        buildIndicator()
        binding.pager.registerOnPageChangeCallback(pageCallback)

        binding.skipButton.setOnClickListener { finishOnboarding() }
        binding.nextButton.setOnClickListener {
            val current = binding.pager.currentItem
            if (current < ONBOARDING_PAGES.lastIndex) {
                binding.pager.currentItem = current + 1
            } else {
                finishOnboarding()
            }
        }

        // Back steps through the pages; on the first page it leaves the app as usual.
        backCallback = requireActivity().onBackPressedDispatcher.addCallback(viewLifecycleOwner) {
            binding.pager.currentItem -= 1
        }

        renderPage(binding.pager.currentItem, animate = false)
    }

    private fun buildIndicator() {
        val dotSize = resources.getDimensionPixelSize(R.dimen.onboarding_dot_size)
        val gap = resources.getDimensionPixelSize(R.dimen.space_xs)
        binding.pageIndicator.removeAllViews()
        repeat(ONBOARDING_PAGES.size) {
            val dot = View(requireContext()).apply {
                setBackgroundResource(R.drawable.bg_pill)
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            binding.pageIndicator.addView(
                dot,
                LinearLayout.LayoutParams(dotSize, dotSize).apply {
                    marginStart = gap
                    marginEnd = gap
                },
            )
        }
    }

    private fun renderPage(position: Int, animate: Boolean = true) {
        val b = _binding ?: return
        if (animate) TransitionManager.beginDelayedTransition(b.root as ViewGroup, AutoTransition().setDuration(200))

        val active = MaterialColors.getColor(b.root, androidx.appcompat.R.attr.colorPrimary)
        val inactive = MaterialColors.getColor(b.root, com.google.android.material.R.attr.colorOutlineVariant)
        val dotSize = resources.getDimensionPixelSize(R.dimen.onboarding_dot_size)
        val activeWidth = resources.getDimensionPixelSize(R.dimen.onboarding_dot_active_width)
        for (i in 0 until b.pageIndicator.childCount) {
            val dot = b.pageIndicator.getChildAt(i)
            dot.updateLayoutParams { width = if (i == position) activeWidth else dotSize }
            dot.backgroundTintList = ColorStateList.valueOf(
                if (i == position) active else inactive
            )
        }
        b.pageIndicator.contentDescription =
            getString(R.string.onboarding_page_indicator, position + 1, ONBOARDING_PAGES.size)

        val isLast = position == ONBOARDING_PAGES.lastIndex
        b.nextButton.setText(if (isLast) R.string.onboarding_get_started else R.string.onboarding_next)
        b.skipButton.isInvisible = isLast
        backCallback?.isEnabled = position > 0
    }

    private fun finishOnboarding() {
        binding.nextButton.isEnabled = false
        binding.skipButton.isEnabled = false
        viewLifecycleOwner.lifecycleScope.launch {
            viewModel.completeOnboarding()
            val navController = findNavController()
            // Sign-in becomes the graph's start; it moves the start to Home once someone signs in.
            navController.graph.setStartDestination(R.id.auth_graph)
            navController.navigate(OnboardingFragmentDirections.actionOnboardingToAuth())
        }
    }

    override fun onDestroyView() {
        binding.pager.unregisterOnPageChangeCallback(pageCallback)
        binding.pager.adapter = null
        backCallback = null
        _binding = null
        super.onDestroyView()
    }
}
