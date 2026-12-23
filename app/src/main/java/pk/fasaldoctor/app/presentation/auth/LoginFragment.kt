package pk.fasaldoctor.app.presentation.auth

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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.locale.LocaleManager
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.core.ui.keepFocusedFieldVisible
import pk.fasaldoctor.app.data.remote.auth.GoogleCredentialHelper
import pk.fasaldoctor.app.databinding.FragmentLoginBinding
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.AuthException
import pk.fasaldoctor.app.domain.model.CredentialsValidator
import javax.inject.Inject

/**
 * Sign-in: Google (Credential Manager), email/password, or continue as a guest (anonymous).
 * Opened from Profile by a guest, it saves (links) their account instead and hides the guest option.
 */
@AndroidEntryPoint
class LoginFragment : Fragment() {

    @Inject lateinit var googleCredentials: GoogleCredentialHelper
    @Inject lateinit var localeManager: LocaleManager

    private var _binding: FragmentLoginBinding? = null
    private val binding get() = _binding!!

    private val viewModel: LoginViewModel by viewModels()
    private var googleJob: Job? = null

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentLoginBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.scroll.applySystemBarsPadding(bottom = true, ime = true)
        binding.scroll.keepFocusedFieldVisible()

        val upgrade = viewModel.isUpgrade
        with(binding.toolbar) {
            setTitle(if (upgrade) R.string.auth_upgrade_title else R.string.title_login)
            if (upgrade) {
                setNavigationIcon(R.drawable.ic_arrow_back)
                setNavigationOnClickListener { findNavController().navigateUp() }
            }
            setOnMenuItemClickListener { item ->
                if (item.itemId == R.id.action_language) {
                    showLanguageDialog()
                    true
                } else {
                    false
                }
            }
        }
        with(binding.header) {
            headerIcon.setImageResource(if (upgrade) R.drawable.ic_verified_user else R.drawable.ic_eco)
            headerTitle.setText(if (upgrade) R.string.auth_upgrade_title else R.string.auth_welcome_title)
            headerBody.setText(if (upgrade) R.string.auth_upgrade_body else R.string.auth_welcome_body)
        }
        binding.guestGroup.isVisible = !upgrade

        binding.emailLayout.clearErrorOnEdit()
        binding.passwordLayout.clearErrorOnEdit()
        binding.passwordInput.onImeDone(::submitEmail)
        binding.signInButton.setOnClickListener { submitEmail() }
        binding.googleButton.setOnClickListener { signInWithGoogle() }
        binding.guestButton.setOnClickListener {
            hideKeyboard()
            viewModel.continueAsGuest()
        }
        binding.forgotButton.setOnClickListener {
            findNavController().navigate(LoginFragmentDirections.actionLoginToForgotPassword())
        }
        binding.registerButton.setOnClickListener {
            findNavController().navigate(LoginFragmentDirections.actionLoginToRegister())
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.busy.collect(::renderBusy) }
                launch { viewModel.events.collect(::onEvent) }
            }
        }
    }

    private fun submitEmail() {
        val email = binding.emailLayout.text
        val password = binding.passwordLayout.text
        val emailOk = binding.emailLayout.showProblem(CredentialsValidator.checkEmail(email))
        val passwordOk = binding.passwordLayout.showProblem(CredentialsValidator.checkPasswordForSignIn(password))
        if (!emailOk || !passwordOk) return
        hideKeyboard()
        viewModel.signInWithEmail(email, password)
    }

    /** The account picker needs the Activity, so it runs here; only the token goes to the ViewModel. */
    private fun signInWithGoogle() {
        if (googleJob?.isActive == true || viewModel.busy.value) return
        hideKeyboard()
        googleJob = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val idToken = googleCredentials.requestIdToken(requireActivity())
                viewModel.signInWithGoogle(idToken)
            } catch (e: AuthException) {
                viewModel.googlePickerFailed(e.error)
            }
        }
    }

    private fun renderBusy(busy: Boolean) = with(binding) {
        setFormBusy(
            progress, busy,
            googleButton, emailInput, passwordInput, forgotButton, signInButton, registerButton, guestButton,
        )
    }

    private fun onEvent(event: AuthEvent) {
        when (event) {
            is AuthEvent.SignedIn -> {
                if (findNavController().currentDestination?.id == R.id.loginFragment) {
                    finishSignIn(event.result, viewModel.isUpgrade)
                }
            }
            is AuthEvent.Failed -> when (event.error) {
                AuthError.INVALID_EMAIL -> binding.emailLayout.error = getString(event.error.messageRes)
                AuthError.INVALID_CREDENTIALS -> binding.passwordLayout.error = getString(event.error.messageRes)
                else -> showMessage(event.error.messageRes)
            }
            is AuthEvent.ResetLinkSent -> Unit
        }
    }

    private fun showLanguageDialog() {
        val current = localeManager.currentLanguage(resources.configuration)
        val languages = AppLanguage.entries
        val labels = languages.map {
            getString(if (it == AppLanguage.URDU) R.string.language_urdu else R.string.language_english)
        }
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_language_title)
            .setSingleChoiceItems(labels.toTypedArray(), languages.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                if (languages[which] != current) localeManager.setLanguage(languages[which])
            }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
