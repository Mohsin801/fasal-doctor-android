package pk.fasaldoctor.app.presentation.auth

import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.annotation.StringRes
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.Fragment
import androidx.navigation.fragment.findNavController
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import pk.fasaldoctor.app.R
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.CredentialsValidator.Problem
import pk.fasaldoctor.app.domain.model.SignInResult
import pk.fasaldoctor.app.presentation.profile.ProfileFragment

@get:StringRes
val AuthError.messageRes: Int
    get() = when (this) {
        AuthError.INVALID_CREDENTIALS -> R.string.auth_error_invalid_credentials
        AuthError.EMAIL_IN_USE -> R.string.auth_error_email_in_use
        AuthError.WEAK_PASSWORD -> R.string.auth_error_weak_password
        AuthError.INVALID_EMAIL -> R.string.auth_error_email
        AuthError.NETWORK -> R.string.auth_error_network
        AuthError.TOO_MANY_REQUESTS -> R.string.auth_error_too_many
        AuthError.USER_DISABLED -> R.string.auth_error_disabled
        AuthError.NO_GOOGLE_ACCOUNT -> R.string.auth_error_no_google_account
        AuthError.CANCELLED, AuthError.UNKNOWN -> R.string.auth_error_unknown
    }

@get:StringRes
val Problem.messageRes: Int
    get() = when (this) {
        Problem.EMPTY -> R.string.auth_error_empty
        Problem.INVALID_EMAIL -> R.string.auth_error_email
        Problem.PASSWORD_TOO_SHORT -> R.string.auth_error_password_short
    }

/** Shows [problem] on the field (or clears it); returns true when the field is valid. */
fun TextInputLayout.showProblem(problem: Problem?): Boolean {
    error = problem?.let { context.getString(it.messageRes) }
    return problem == null
}

/** Clears the field's error as soon as the user edits it. */
fun TextInputLayout.clearErrorOnEdit() {
    editText?.doAfterTextChanged { if (error != null) error = null }
}

/** Runs [action] when the keyboard's Done key is pressed in this field. */
fun EditText.onImeDone(action: () -> Unit) {
    setOnEditorActionListener { _, actionId, _ ->
        if (actionId == EditorInfo.IME_ACTION_DONE) {
            action()
            true
        } else {
            false
        }
    }
}

val TextInputLayout.text: String get() = editText?.text?.toString().orEmpty()

fun Fragment.hideKeyboard() {
    val view = view ?: return
    WindowCompat.getInsetsController(requireActivity().window, view).hide(WindowInsetsCompat.Type.ime())
}

fun Fragment.showMessage(@StringRes message: Int) {
    val view = view ?: return
    Snackbar.make(view, message, Snackbar.LENGTH_LONG).show()
}

/** Busy: shows the progress bar and disables every input and button of the form. */
fun setFormBusy(progress: View, busy: Boolean, vararg controls: View) {
    progress.visibility = if (busy) View.VISIBLE else View.INVISIBLE
    controls.forEach { it.isEnabled = !busy }
}

/**
 * Leaves the sign-in screens after a successful sign-in.
 *
 * A guest who came from Profile to save their account goes back to Profile, which then shows a
 * confirmation. Otherwise Home becomes the root of the app (tabs pop back to it correctly).
 */
fun Fragment.finishSignIn(result: SignInResult, isUpgrade: Boolean) {
    val navController = findNavController()
    if (isUpgrade) {
        val message = if (result.replacedGuestUid != null) R.string.auth_switched_account else R.string.auth_upgraded
        val profile = runCatching { navController.getBackStackEntry(R.id.profileFragment) }.getOrNull()
        if (profile != null) {
            profile.savedStateHandle[ProfileFragment.KEY_MESSAGE] = message
            navController.popBackStack(R.id.auth_graph, true)
            return
        }
    }
    navController.graph.setStartDestination(R.id.homeFragment)
    navController.navigate(R.id.action_auth_to_home)
}
