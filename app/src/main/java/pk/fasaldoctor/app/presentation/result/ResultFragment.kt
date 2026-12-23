package pk.fasaldoctor.app.presentation.result

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.BuildConfig
import pk.fasaldoctor.app.MainActivity
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.core.ui.bindHealthStatus
import pk.fasaldoctor.app.core.ui.bulletText
import pk.fasaldoctor.app.core.ui.decodeSampledBitmap
import pk.fasaldoctor.app.core.ui.displayConfidence
import pk.fasaldoctor.app.core.ui.formatPercent
import pk.fasaldoctor.app.core.ui.scanTitle
import pk.fasaldoctor.app.core.ui.showNoPhoto
import pk.fasaldoctor.app.data.voice.VoicePlayer
import com.google.android.material.snackbar.Snackbar
import pk.fasaldoctor.app.core.ui.labelRes
import pk.fasaldoctor.app.databinding.FragmentResultBinding
import pk.fasaldoctor.app.databinding.ViewResultSectionBinding
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.presentation.assistant.ChatContextRequests
import pk.fasaldoctor.app.presentation.district.DistrictChooser
import javax.inject.Inject
import kotlin.math.roundToInt

/**
 * Result of one scan: photo, likely disease, confidence, symptoms, treatment, prevention and a
 * disclaimer. Text comes from the bundled JSON in the app language, so it works offline.
 */
@AndroidEntryPoint
class ResultFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager
    @Inject lateinit var chatContextRequests: ChatContextRequests

    private var _binding: FragmentResultBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ResultViewModel by viewModels()
    private val districtChooser = DistrictChooser(this) { viewModel.assignDistrict(it) }
    private var photoPath: String? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentResultBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.scroll.applySystemBarsPadding(bottom = true)
        binding.notFoundState.applySystemBarsPadding(bottom = true)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }
        binding.scanAgainButton.setOnClickListener { findNavController().navigateUp() }
        binding.notFoundScanButton.setOnClickListener { findNavController().navigateUp() }
        binding.mapPromptButton.setOnClickListener { districtChooser.show() }
        binding.askAssistantButton.setOnClickListener { askAssistant() }

        viewModel.load(localeManager.currentLanguage(resources.configuration))

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.state.collect(::render) }
                launch { viewModel.voiceState.collect(::renderVoice) }
                launch { viewModel.voiceEvents.collect(::showVoiceMessage) }
                launch { viewModel.showMapPrompt.collect { binding.mapPromptCard.isVisible = it } }
            }
        }
    }

    /** Opens the Assistant tab with this scan attached to the next question. */
    private fun askAssistant() {
        val scan = (viewModel.state.value as? ResultUiState.Content)?.scan ?: return
        chatContextRequests.request(scan.id)
        (activity as? MainActivity)?.selectTab(R.id.assistantFragment)
    }

    override fun onStop() {
        // Leaving the screen (or the app) stops the voice.
        viewModel.stopVoice()
        super.onStop()
    }

    private fun renderVoice(state: VoicePlayer.State) {
        val button = binding.listenButton
        button.isEnabled = state != VoicePlayer.State.Preparing
        when (state) {
            VoicePlayer.State.Idle -> {
                button.setText(R.string.voice_listen)
                button.setIconResource(R.drawable.ic_volume_up)
            }
            VoicePlayer.State.Preparing -> button.setText(R.string.voice_preparing)
            is VoicePlayer.State.Playing -> {
                button.setText(R.string.voice_stop)
                button.setIconResource(R.drawable.ic_stop)
            }
        }
    }

    private fun showVoiceMessage(event: VoiceEvent) {
        when (event) {
            is VoiceEvent.UrduVoiceMissing -> {
                val message = if (event.playingRecording) R.string.voice_playing_recording else R.string.voice_urdu_missing
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG)
                    .setAction(R.string.voice_install) {
                        if (!viewModel.openVoiceInstall()) {
                            _binding?.let { Snackbar.make(it.root, R.string.voice_install_failed, Snackbar.LENGTH_LONG).show() }
                        }
                    }
                    .show()
            }
            VoiceEvent.Unavailable -> Snackbar.make(binding.root, R.string.voice_unavailable, Snackbar.LENGTH_LONG).show()
        }
    }

    private fun render(state: ResultUiState) {
        binding.loading.isVisible = state is ResultUiState.Loading
        binding.notFoundState.isVisible = state is ResultUiState.NotFound
        binding.scroll.isVisible = state is ResultUiState.Content
        if (state is ResultUiState.Content) bindContent(state.scan, state.advice)
    }

    private fun bindContent(scan: Scan, advice: ScanAdvice) {
        val info = advice.info
        val healthy = advice.isHealthy
        val title = requireContext().scanTitle(scan, advice)

        binding.diseaseName.text = title
        binding.listenButton.setOnClickListener {
            val language = localeManager.currentLanguage(resources.configuration)
            viewModel.toggleVoice(SpeechScript.build(requireContext(), title, advice), language)
        }
        binding.otherName.text = info?.otherName
        binding.otherName.isVisible = !info?.otherName.isNullOrBlank()
        binding.summary.text = info?.summary
        binding.summary.isVisible = !info?.summary.isNullOrBlank()

        binding.chipCrop.setText(scan.crop.labelRes)
        binding.chipStatus.bindHealthStatus(healthy)
        bindConfidence(scan)
        loadPhoto(scan.imagePath)

        binding.contentMissing.isVisible = info == null
        binding.sectionSymptoms.bind(
            R.drawable.ic_search,
            if (healthy) R.string.result_section_signs_healthy else R.string.result_section_symptoms,
            info?.symptoms.orEmpty(),
        )
        binding.sectionTreatment.bind(R.drawable.ic_healing, R.string.result_section_treatment, info?.treatment.orEmpty())
        binding.sectionPrevention.bind(
            R.drawable.ic_verified_user,
            if (healthy) R.string.result_section_care else R.string.result_section_prevention,
            info?.prevention.orEmpty(),
        )
    }

    private fun bindConfidence(scan: Scan) {
        val confidence = scan.displayConfidence
        binding.confidenceValue.text = requireContext().formatPercent(confidence)
        binding.confidenceBar.setProgressCompat((confidence * 100).roundToInt(), true)

        binding.inferenceTime.isVisible = BuildConfig.DEBUG
        binding.inferenceTime.text = getString(R.string.result_inference_time, scan.inferenceMillis.toInt())
    }

    private fun loadPhoto(path: String) {
        if (path == photoPath) return
        photoPath = path
        viewLifecycleOwner.lifecycleScope.launch {
            val bitmap = path.takeIf { it.isNotEmpty() }
                ?.let { decodeSampledBitmap(it, resources.displayMetrics.widthPixels) }
            val photo = _binding?.photo ?: return@launch
            if (bitmap != null) {
                photo.scaleType = ImageView.ScaleType.CENTER_CROP
                photo.setImageBitmap(bitmap)
                photo.contentDescription = getString(R.string.cd_scan_photo)
            } else {
                // Restored from the cloud on a new phone: the photo stays on the phone that took it.
                photo.showNoPhoto()
                photo.contentDescription = getString(R.string.cd_scan_photo_elsewhere)
            }
        }
    }

    private fun ViewResultSectionBinding.bind(@DrawableRes icon: Int, @StringRes title: Int, items: List<String>) {
        root.isVisible = items.isNotEmpty()
        sectionIcon.setImageResource(icon)
        sectionTitle.setText(title)
        sectionBody.text = sectionBody.bulletText(items.joinToString(separator = "\n") { "•  $it" })
    }

    override fun onDestroyView() {
        photoPath = null
        _binding = null
        super.onDestroyView()
    }
}
