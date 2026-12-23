package pk.fasaldoctor.app.presentation.profile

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
import com.google.android.material.color.MaterialColors
import com.google.android.material.R as materialR
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.launch
import pk.fasaldoctor.app.BuildConfig
import pk.fasaldoctor.app.NavGraphDirections
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.core.ui.InitialsDrawable
import pk.fasaldoctor.app.core.ui.showAsInfo
import pk.fasaldoctor.app.core.ui.showAsOneLine
import pk.fasaldoctor.app.databinding.FragmentProfileBinding
import pk.fasaldoctor.app.domain.model.AuthProvider
import pk.fasaldoctor.app.domain.model.UserProfile

/**
 * Profile tab: who is signed in, "save your account" for guests, email verification, Settings and
 * sign out.
 */
@AndroidEntryPoint
class ProfileFragment : Fragment() {

    private var _binding: FragmentProfileBinding? = null
    private val binding get() = _binding!!

    private val viewModel: ProfileViewModel by viewModels()

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?,
    ): View {
        _binding = FragmentProfileBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        with(binding.rowSettings) {
            icon.setImageResource(R.drawable.ic_settings)
            title.setText(R.string.title_settings)
            summary.setText(R.string.profile_settings_summary)
            row.setOnClickListener {
                findNavController().navigate(ProfileFragmentDirections.actionProfileToSettings())
            }
        }
        with(binding.rowVersion) {
            icon.setImageResource(R.drawable.ic_info)
            title.setText(R.string.settings_version)
            summary.text = BuildConfig.VERSION_NAME
            showAsInfo()
        }
        with(binding.rowSignOut) {
            icon.setImageResource(R.drawable.ic_logout)
            title.setText(R.string.profile_sign_out)
            title.setTextColor(MaterialColors.getColor(title, androidx.appcompat.R.attr.colorError))
            showAsOneLine()
            row.setOnClickListener { confirmSignOut() }
        }

        binding.upgradeButton.setOnClickListener {
            findNavController().navigate(ProfileFragmentDirections.actionProfileToAuth())
        }
        binding.verifyDoneButton.setOnClickListener { viewModel.checkVerified() }
        binding.verifyResendButton.setOnClickListener { viewModel.resendVerification() }

        // Confirmation left by the sign-in screens after a guest saved their account.
        val savedState = findNavController().currentBackStackEntry?.savedStateHandle
        savedState?.getLiveData<Int>(KEY_MESSAGE)?.observe(viewLifecycleOwner) { message ->
            if (message != null) {
                savedState.remove<Int>(KEY_MESSAGE)
                Snackbar.make(binding.root, message, Snackbar.LENGTH_LONG).show()
            }
        }

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.refreshIfUnverified()
                launch { viewModel.user.collect(::renderUser) }
                launch { viewModel.busy.collect(::renderBusy) }
                launch { viewModel.events.collect(::onEvent) }
            }
        }
    }

    private fun renderUser(user: UserProfile?) {
        if (user == null) return // Signing out: the screen is about to close.
        val initials = if (user.isGuest) null else initialsOf(user.displayName, user.email)
        with(binding) {
            // Drawn centred on the letters' ink, so no font's line metrics can push them down.
            avatarInitials.setImageDrawable(
                initials?.let {
                    InitialsDrawable(it, MaterialColors.getColor(avatarInitials, materialR.attr.colorOnPrimaryContainer))
                }
            )
            avatarInitials.isVisible = initials != null
            avatarIcon.isVisible = initials == null

            name.text = when {
                user.isGuest -> getString(R.string.profile_guest_name)
                !user.displayName.isNullOrBlank() -> user.displayName
                else -> user.email?.substringBefore('@') ?: getString(R.string.profile_guest_name)
            }
            email.text = user.email.orEmpty()
            email.isVisible = !user.isGuest && !user.email.isNullOrBlank()
            providerChip.setText(
                when (user.provider) {
                    AuthProvider.GUEST -> R.string.profile_provider_guest
                    AuthProvider.GOOGLE -> R.string.profile_provider_google
                    AuthProvider.EMAIL -> R.string.profile_provider_email
                }
            )

            upgradeCard.isVisible = user.isGuest
            verifyCard.isVisible = user.needsEmailVerification
            if (user.needsEmailVerification) {
                verifyBody.text = getString(R.string.profile_verify_body, user.email.orEmpty())
            }
        }
    }

    private fun renderBusy(busy: Boolean) = with(binding) {
        progress.visibility = if (busy) View.VISIBLE else View.INVISIBLE
        verifyDoneButton.isEnabled = !busy
        verifyResendButton.isEnabled = !busy
    }

    private fun onEvent(event: ProfileViewModel.Event) {
        when (event) {
            is ProfileViewModel.Event.Message ->
                Snackbar.make(binding.root, event.text, Snackbar.LENGTH_LONG).show()
            ProfileViewModel.Event.SignedOut -> {
                val navController = findNavController()
                // Sign-in becomes the root, so nothing from the old account stays on the back stack.
                navController.graph.setStartDestination(R.id.auth_graph)
                navController.navigate(NavGraphDirections.actionGlobalToAuth())
            }
        }
    }

    private fun confirmSignOut() {
        val isGuest = viewModel.user.value?.isGuest == true
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.dialog_sign_out_title)
            .setMessage(if (isGuest) R.string.dialog_sign_out_guest_body else R.string.dialog_sign_out_body)
            .setPositiveButton(R.string.profile_sign_out) { _, _ -> viewModel.signOut() }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    companion object {
        /** Saved-state key for a message (string resource id) to show when Profile is back on screen. */
        const val KEY_MESSAGE = "profile_message"
    }
}
