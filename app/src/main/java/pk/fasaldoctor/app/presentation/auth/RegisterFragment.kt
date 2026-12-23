package pk.fasaldoctor.app.presentation.auth

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.fragment.findNavController
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.core.ui.keepFocusedFieldVisible
import pk.fasaldoctor.app.databinding.FragmentRegisterBinding
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.CredentialsValidator

/** Email/password registration. Sends a verification email; the app does not block on it. */
@AndroidEntryPoint
class RegisterFragment : Fragment() {

    private var _binding: FragmentRegisterBinding? = null
    private val binding get() = _binding!!

    private val viewModel: RegisterViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentRegisterBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.scroll.applySystemBarsPadding(bottom = true, ime = true)
        binding.scroll.keepFocusedFieldVisible()
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        with(binding.header) {
            headerIcon.setImageResource(R.drawable.ic_person_outline)
            headerTitle.setText(R.string.auth_register_title)
            headerBody.setText(
                if (viewModel.isUpgrade) R.string.auth_register_upgrade_body else R.string.auth_register_body
            )
        }

        binding.nameLayout.clearErrorOnEdit()
        binding.emailLayout.clearErrorOnEdit()
        binding.passwordLayout.clearErrorOnEdit()
        binding.passwordInput.onImeDone(::submit)
        binding.createButton.setOnClickListener { submit() }
        binding.signInButton.setOnClickListener { findNavController().navigateUp() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.busy.collect(::renderBusy) }
                launch { viewModel.events.collect(::onEvent) }
            }
        }
    }

    private fun submit() {
        val name = binding.nameLayout.text
        val email = binding.emailLayout.text
        val password = binding.passwordLayout.text
        // Check every field, so all problems show at once.
        val results = listOf(
            binding.nameLayout.showProblem(CredentialsValidator.checkName(name)),
            binding.emailLayout.showProblem(CredentialsValidator.checkEmail(email)),
            binding.passwordLayout.showProblem(CredentialsValidator.checkNewPassword(password)),
        )
        if (false in results) return
        hideKeyboard()
        viewModel.register(name, email, password)
    }

    private fun renderBusy(busy: Boolean) = with(binding) {
        setFormBusy(progress, busy, nameInput, emailInput, passwordInput, createButton, signInButton)
    }

    private fun onEvent(event: AuthEvent) {
        when (event) {
            is AuthEvent.SignedIn -> {
                if (findNavController().currentDestination?.id == R.id.registerFragment) {
                    finishSignIn(event.result, viewModel.isUpgrade)
                }
            }
            is AuthEvent.Failed -> when (event.error) {
                AuthError.EMAIL_IN_USE, AuthError.INVALID_EMAIL ->
                    binding.emailLayout.error = getString(event.error.messageRes)
                AuthError.WEAK_PASSWORD -> binding.passwordLayout.error = getString(event.error.messageRes)
                else -> showMessage(event.error.messageRes)
            }
            is AuthEvent.ResetLinkSent -> Unit
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
