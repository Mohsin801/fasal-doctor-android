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
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.applySystemBarsPadding
import pk.fasaldoctor.app.core.ui.keepFocusedFieldVisible
import pk.fasaldoctor.app.databinding.FragmentForgotPasswordBinding
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.CredentialsValidator

/**
 * Sends a password reset link. The confirmation never says whether the email has an account
 * (Firebase email enumeration protection), so it is worded "if an account exists".
 */
@AndroidEntryPoint
class ForgotPasswordFragment : Fragment() {

    private var _binding: FragmentForgotPasswordBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ForgotPasswordViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentForgotPasswordBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        binding.scroll.applySystemBarsPadding(bottom = true, ime = true)
        binding.scroll.keepFocusedFieldVisible()
        binding.toolbar.setNavigationOnClickListener { findNavController().navigateUp() }

        with(binding.header) {
            headerIcon.setImageResource(R.drawable.ic_lock)
            headerTitle.setText(R.string.auth_forgot_title)
            headerBody.setText(R.string.auth_forgot_body)
        }

        binding.emailLayout.clearErrorOnEdit()
        binding.emailInput.onImeDone(::submit)
        binding.sendButton.setOnClickListener { submit() }
        binding.backButton.setOnClickListener { findNavController().navigateUp() }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch { viewModel.busy.collect(::renderBusy) }
                launch { viewModel.sentTo.collect(::renderSent) }
                launch { viewModel.events.collect(::onEvent) }
            }
        }
    }

    private fun submit() {
        val email = binding.emailLayout.text
        if (!binding.emailLayout.showProblem(CredentialsValidator.checkEmail(email))) return
        hideKeyboard()
        viewModel.sendResetLink(email)
    }

    private fun renderBusy(busy: Boolean) = with(binding) {
        setFormBusy(progress, busy, emailInput, sendButton)
    }

    private fun renderSent(email: String?) = with(binding) {
        formGroup.isVisible = email == null
        sentCard.isVisible = email != null
        if (email != null) sentBody.text = getString(R.string.auth_reset_sent_body, email)
    }

    private fun onEvent(event: AuthEvent) {
        if (event is AuthEvent.Failed) {
            if (event.error == AuthError.INVALID_EMAIL) {
                binding.emailLayout.error = getString(event.error.messageRes)
            } else {
                showMessage(event.error.messageRes)
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
