package pk.fasaldoctor.app.presentation.assistant

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.annotation.StringRes
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.SimpleItemAnimator
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.displayConfidence
import pk.fasaldoctor.app.core.ui.formatPercent
import pk.fasaldoctor.app.core.ui.labelRes
import pk.fasaldoctor.app.core.ui.scanTitle
import pk.fasaldoctor.app.databinding.FragmentAssistantBinding
import javax.inject.Inject

/**
 * AI assistant chat (the "مددگار" tab): streaming Gemini answers through Firebase AI Logic, saved
 * on the phone, with a daily question cap, offline state and read-aloud.
 */
@AndroidEntryPoint
class AssistantFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentAssistantBinding? = null
    private val binding get() = _binding!!

    private val viewModel: AssistantViewModel by viewModels()
    private lateinit var adapter: ChatAdapter

    /** Question count of the last rendered list, to scroll down when a new one is asked. */
    private var renderedUserMessages = -1
    private var shownSuggestions: List<Int> = emptyList()

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentAssistantBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        viewModel.start(localeManager.currentLanguage(resources.configuration))

        setupList()
        setupComposer()
        padComposerForKeyboard()
        binding.toolbar.setOnMenuItemClickListener { item ->
            if (item.itemId == R.id.action_clear_chat) confirmClear()
            item.itemId == R.id.action_clear_chat
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.events.collect(::showEvent) }
            }
        }
    }

    override fun onStop() {
        viewModel.stopVoice()
        super.onStop()
    }

    private fun setupList() {
        adapter = ChatAdapter(onSpeak = viewModel::toggleSpeak, onRetry = viewModel::retry)
        binding.messages.layoutManager = LinearLayoutManager(requireContext()).apply { stackFromEnd = true }
        binding.messages.adapter = adapter
        // Streaming rebinds the answer many times a second; a cross-fade would flicker.
        (binding.messages.itemAnimator as? SimpleItemAnimator)?.supportsChangeAnimations = false
        // Lift on scroll (Widget.FasalDoctor.AppBarLayout): this screen is not a CoordinatorLayout,
        // so the bar is lifted here whenever messages sit under it.
        binding.messages.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(recyclerView: RecyclerView, dx: Int, dy: Int) {
                binding.appBar.setLifted(recyclerView.canScrollVertically(-1))
            }
        })
    }

    private fun setupComposer() {
        binding.input.doAfterTextChanged { updateSendButton() }
        binding.sendButton.setOnClickListener { sendInput() }
        binding.contextRemove.setOnClickListener { viewModel.removeScanContext() }
    }

    private fun sendInput() {
        val text = binding.input.text?.toString().orEmpty()
        if (viewModel.send(text)) binding.input.text = null
    }

    /**
     * Edge-to-edge windows are not resized for the keyboard, so the composer lifts itself above
     * it. While the keyboard is open the bottom bar is hidden (MainActivity), so the keyboard
     * inset (which includes the navigation bar) is the whole gap.
     */
    private fun padComposerForKeyboard() {
        val composer = binding.composer
        val initialBottom = composer.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(composer) { v, insets ->
            val ime = insets.getInsets(WindowInsetsCompat.Type.ime()).bottom
            val keyboard = if (insets.isVisible(WindowInsetsCompat.Type.ime())) ime else 0
            v.updatePadding(bottom = initialBottom + keyboard)
            insets
        }
    }

    private fun render(state: AssistantUiState) {
        val list = binding.messages
        val atBottom = !list.canScrollVertically(1)
        val userMessages = state.items.count { it is ChatItem.User }
        val asked = renderedUserMessages in 0 until userMessages
        renderedUserMessages = userMessages
        adapter.submitList(state.items) {
            if ((atBottom || asked) && adapter.itemCount > 0) list.scrollToPosition(adapter.itemCount - 1)
        }

        renderEmptyState(state)
        binding.offlineBanner.isVisible = !state.online && state.hasMessages
        binding.toolbar.menu.findItem(R.id.action_clear_chat)?.isVisible = state.hasMessages
        renderContext(state)
        renderSuggestions(state)

        binding.remaining.text = if (state.remaining > 0) {
            resources.getQuantityString(R.plurals.assistant_remaining, state.remaining, state.remaining)
        } else {
            getString(R.string.assistant_none_left)
        }
        updateSendButton(state)
    }

    private fun renderEmptyState(state: AssistantUiState) {
        val empty = state.items.isEmpty()
        binding.emptyState.isVisible = empty
        if (!empty) return
        val offline = !state.online
        binding.emptyIcon.setImageResource(if (offline) R.drawable.ic_cloud_off else R.drawable.ic_nav_assistant)
        binding.emptyTitle.setText(if (offline) R.string.assistant_offline_title else R.string.assistant_welcome_title)
        binding.emptyBody.setText(if (offline) R.string.assistant_offline_body else R.string.assistant_welcome_body)
    }

    private fun renderContext(state: AssistantUiState) {
        val context = state.scanContext
        binding.contextCard.isVisible = context != null
        if (context == null) return
        val ctx = requireContext()
        val title = ctx.scanTitle(context.scan, context.advice)
        val detail = getString(
            R.string.assistant_context_detail,
            getString(context.scan.crop.labelRes),
            ctx.formatPercent(context.scan.displayConfidence),
        )
        binding.contextLabel.text = getString(R.string.assistant_context_label_detail, detail)
        binding.contextTitle.text = title
    }

    /** Ready-made questions: about the scan when there is one, otherwise general starters. */
    private fun renderSuggestions(state: AssistantUiState) {
        val suggestions = when {
            !state.online || state.busy || state.remaining == 0 -> emptyList()
            state.scanContext != null -> SCAN_SUGGESTIONS
            !state.hasMessages -> GENERAL_SUGGESTIONS
            else -> emptyList()
        }
        binding.suggestionsScroll.isVisible = suggestions.isNotEmpty()
        if (suggestions == shownSuggestions) return
        shownSuggestions = suggestions
        binding.suggestions.removeAllViews()
        suggestions.forEach { res -> binding.suggestions.addView(suggestionChip(res)) }
        binding.suggestionsScroll.scrollTo(0, 0)
    }

    private fun suggestionChip(@StringRes text: Int) =
        (layoutInflater.inflate(R.layout.item_suggestion_chip, binding.suggestions, false) as Chip).apply {
            setText(text)
            setOnClickListener { viewModel.send(getString(text)) }
        }

    private fun updateSendButton(state: AssistantUiState = viewModel.state.value) {
        val hasText = !binding.input.text.isNullOrBlank()
        binding.sendButton.isEnabled = hasText && state.online && !state.busy && state.remaining > 0
    }

    private fun confirmClear() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.assistant_clear_title)
            .setMessage(R.string.assistant_clear_body)
            .setNegativeButton(R.string.action_cancel, null)
            .setPositiveButton(R.string.action_clear) { _, _ -> viewModel.clearChat() }
            .show()
    }

    private fun showEvent(event: AssistantEvent) {
        when (event) {
            is AssistantEvent.UrduVoiceMissing ->
                Snackbar.make(binding.root, R.string.voice_urdu_missing, Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.composer)
                    .setAction(R.string.voice_install) {
                        if (!viewModel.openVoiceInstall()) {
                            _binding?.let { Snackbar.make(it.root, R.string.voice_install_failed, Snackbar.LENGTH_LONG).show() }
                        }
                    }
                    .show()
            AssistantEvent.VoiceUnavailable ->
                Snackbar.make(binding.root, R.string.voice_unavailable, Snackbar.LENGTH_LONG)
                    .setAnchorView(binding.composer)
                    .show()
        }
    }

    override fun onDestroyView() {
        renderedUserMessages = -1
        shownSuggestions = emptyList()
        binding.messages.adapter = null
        _binding = null
        super.onDestroyView()
    }

    private companion object {
        val GENERAL_SUGGESTIONS = listOf(
            R.string.assistant_suggest_rust,
            R.string.assistant_suggest_curl,
            R.string.assistant_suggest_water,
            R.string.assistant_suggest_whitefly,
        )
        val SCAN_SUGGESTIONS = listOf(
            R.string.assistant_suggest_next,
            R.string.assistant_suggest_spread,
            R.string.assistant_suggest_prevent,
        )
    }
}
