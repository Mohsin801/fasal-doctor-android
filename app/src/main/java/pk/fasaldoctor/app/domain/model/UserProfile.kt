package pk.fasaldoctor.app.domain.model

/** The signed-in user. A guest is a Firebase anonymous account that can later be upgraded. */
data class UserProfile(
    val uid: String,
    val displayName: String?,
    val email: String?,
    val provider: AuthProvider,
    val emailVerified: Boolean,
) {
    val isGuest: Boolean get() = provider == AuthProvider.GUEST

    /** Only email/password accounts need to confirm their address; Google already has. */
    val needsEmailVerification: Boolean get() = provider == AuthProvider.EMAIL && !emailVerified
}

enum class AuthProvider { GUEST, GOOGLE, EMAIL }

/** What went wrong during sign-in, in terms the UI can explain to a farmer. */
enum class AuthError {
    INVALID_CREDENTIALS,
    EMAIL_IN_USE,
    WEAK_PASSWORD,
    INVALID_EMAIL,
    NETWORK,
    TOO_MANY_REQUESTS,
    USER_DISABLED,
    NO_GOOGLE_ACCOUNT,
    CANCELLED,
    UNKNOWN,
}

class AuthException(val error: AuthError, cause: Throwable? = null) : Exception(error.name, cause)

/**
 * Result of a successful sign-in.
 *
 * [replacedGuestUid] is set when a guest signed in to an *existing* account, so the uid changed.
 * Linking a guest to a new Google or email account keeps the same uid and leaves it null.
 */
data class SignInResult(
    val user: UserProfile,
    val replacedGuestUid: String? = null,
)
