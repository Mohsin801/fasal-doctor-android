package pk.fasaldoctor.app.presentation.settings

import pk.fasaldoctor.app.core.ui.showAsInfo
import android.content.ClipData
import android.content.ClipboardManager
import android.os.Build
import android.os.Bundle
import android.os.PersistableBundle
import android.text.method.LinkMovementMethod
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.core.text.HtmlCompat
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.BuildConfig
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.appcheck.AppCheckSetup
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.databinding.FragmentSettingsBinding
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.SpeechRate
import pk.fasaldoctor.app.domain.model.ThemeMode
import pk.fasaldoctor.app.presentation.district.DistrictChooser
import pk.fasaldoctor.app.presentation.district.districtName
import javax.inject.Inject

/**
 * Language, district, theme, voice, credits and app version. Dialogs use MaterialAlertDialogBuilder
 * (no layout files).
 */
@AndroidEntryPoint
class SettingsFragment : Fragment() {

    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentSettingsBinding? = null
    private val binding get() = _binding!!

    private val viewModel: SettingsViewModel by viewModels()

    private val districtChooser = DistrictChooser(this) { viewModel.setDistrict(it) }

    /** Taps on "App version"; the 7th opens the hidden App Check token dialog. */
    private var versionTaps = 0

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentSettingsBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.scroll.applySystemBarsPadding(bottom = true)
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        val currentLanguage = localeManager.currentLanguage(resources.configuration)
        with(binding.rowLanguage) {
            icon.setImageResource(R.drawable.ic_translate)
            title.setText(R.string.settings_language)
            summary.text = getString(currentLanguage.labelRes)
            row.setOnClickListener { showLanguageDialog(currentLanguage) }
        }

        with(binding.rowDistrict) {
            icon.setImageResource(R.drawable.ic_location_on)
            title.setText(R.string.settings_district)
            row.setOnClickListener { districtChooser.show() }
        }

        with(binding.rowCredits) {
            icon.setImageResource(R.drawable.ic_article)
            title.setText(R.string.settings_credits)
            summary.setText(R.string.settings_credits_summary)
            row.setOnClickListener { showCreditsDialog() }
        }

        with(binding.rowTheme) {
            icon.setImageResource(R.drawable.ic_theme)
            title.setText(R.string.settings_theme)
        }

        with(binding.rowSpeechRate) {
            icon.setImageResource(R.drawable.ic_volume_up)
            title.setText(R.string.settings_speech_rate)
        }

        with(binding.rowVersion) {
            icon.setImageResource(R.drawable.ic_info)
            title.setText(R.string.settings_version)
            summary.text = BuildConfig.VERSION_NAME
            showAsInfo()
            // Hidden: 7 taps show this phone's App Check token, to register it for the assistant.
            row.setOnClickListener {
                if (++versionTaps >= TOKEN_TAPS) {
                    versionTaps = 0
                    showAppCheckTokenDialog()
                }
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    viewModel.themeMode.collect { mode ->
                        binding.rowTheme.summary.setText(mode.labelRes)
                        binding.rowTheme.row.setOnClickListener { showThemeDialog(mode) }
                    }
                }
                launch {
                    viewModel.district.collect { district ->
                        binding.rowDistrict.summary.text =
                            district?.let { requireContext().districtName(it) } ?: getString(R.string.settings_district_none)
                    }
                }
                launch {
                    viewModel.speechRate.collect { rate ->
                        binding.rowSpeechRate.summary.setText(rate.labelRes)
                        binding.rowSpeechRate.row.setOnClickListener { showSpeechRateDialog(rate) }
                    }
                }
            }
        }
    }

    /**
     * Sources and licences: the model's training and test datasets, the map, the district
     * boundaries and the fonts (the attribution they ask for). Same list as docs/ml/v2/model_card.md.
     */
    private fun showCreditsDialog() {
        val dialog = MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.settings_credits)
            .setMessage(HtmlCompat.fromHtml(getString(R.string.credits_body), HtmlCompat.FROM_HTML_MODE_LEGACY))
            .setPositiveButton(R.string.action_close, null)
            .show()
        dialog.findViewById<TextView>(android.R.id.message)?.movementMethod = LinkMovementMethod.getInstance()
    }

    /**
     * This phone's App Check debug token, with a copy button. It is added in the Firebase console
     * (App Check > Apps > Manage debug tokens) so the assistant works on this phone. English only:
     * it is a setup tool for the developer, not a farmer-facing screen.
     */
    private fun showAppCheckTokenDialog() {
        viewLifecycleOwner.lifecycleScope.launch {
            val token = AppCheckSetup.readToken(requireContext().applicationContext)
            val builder = MaterialAlertDialogBuilder(requireContext()).setTitle(R.string.appcheck_token_title)
            if (token == null) {
                builder.setMessage(R.string.appcheck_token_missing)
                    .setPositiveButton(R.string.action_close, null)
            } else {
                builder.setMessage(getString(R.string.appcheck_token_body, token))
                    .setPositiveButton(R.string.appcheck_token_copy) { _, _ -> copyToken(token) }
                    .setNegativeButton(R.string.action_close, null)
            }
            builder.show().findViewById<TextView>(android.R.id.message)?.setTextIsSelectable(true)
        }
    }

    private fun copyToken(token: String) {
        val clip = ClipData.newPlainText(getString(R.string.appcheck_token_title), token)
        // Keeps the token out of the clipboard preview on Android 13+ (older versions ignore the extra).
        clip.description.extras = PersistableBundle().apply { putBoolean(EXTRA_IS_SENSITIVE, true) }
        requireContext().getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
        // Android 13+ confirms a copy itself.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            Toast.makeText(requireContext(), R.string.appcheck_token_copied, Toast.LENGTH_SHORT).show()
        }
    }

    private fun showLanguageDialog(current: AppLanguage) {
        val languages = AppLanguage.entries
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_language_title)
            .setSingleChoiceItems(
                languages.map { getString(it.labelRes) }.toTypedArray(),
                languages.indexOf(current),
            ) { dialog, which ->
                dialog.dismiss()
                if (languages[which] != current) viewModel.setLanguage(languages[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showThemeDialog(current: ThemeMode) {
        val modes = ThemeMode.entries
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_theme_title)
            .setSingleChoiceItems(
                modes.map { getString(it.labelRes) }.toTypedArray(),
                modes.indexOf(current),
            ) { dialog, which ->
                dialog.dismiss()
                if (modes[which] != current) viewModel.setThemeMode(modes[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun showSpeechRateDialog(current: SpeechRate) {
        val rates = SpeechRate.entries
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_speech_rate_title)
            .setSingleChoiceItems(
                rates.map { getString(it.labelRes) }.toTypedArray(),
                rates.indexOf(current),
            ) { dialog, which ->
                dialog.dismiss()
                if (rates[which] != current) viewModel.setSpeechRate(rates[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}

private const val TOKEN_TAPS = 7

/** `ClipDescription.EXTRA_IS_SENSITIVE` (API 33), spelled out so it compiles for minSdk 24. */
private const val EXTRA_IS_SENSITIVE = "android.content.extra.IS_SENSITIVE"

private val AppLanguage.labelRes: Int
    get() = when (this) {
        AppLanguage.URDU -> R.string.language_urdu
        AppLanguage.ENGLISH -> R.string.language_english
    }

private val ThemeMode.labelRes: Int
    get() = when (this) {
        ThemeMode.SYSTEM -> R.string.theme_system
        ThemeMode.LIGHT -> R.string.theme_light
        ThemeMode.DARK -> R.string.theme_dark
    }

private val SpeechRate.labelRes: Int
    get() = when (this) {
        SpeechRate.SLOW -> R.string.speech_rate_slow
        SpeechRate.NORMAL -> R.string.speech_rate_normal
        SpeechRate.FAST -> R.string.speech_rate_fast
    }
