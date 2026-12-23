package pk.fasaldoctor.app.domain.usecase

import pk.fasaldoctor.app.domain.model.SignInResult
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import javax.inject.Inject

/**
 * Every way to sign in. After a successful sign-in, the scans on this phone that belong to nobody
 * yet (made before accounts existed) or to the guest who just signed in to an existing account are
 * given to the signed-in user, so no history is lost. A linked guest keeps the same uid anyway.
 * Such a guest also hands over its outbreak-map district if the account has none yet.
 */
class SignInUseCase @Inject constructor(
    private val auth: AuthRepository,
    private val scans: ScanRepository,
    private val userDistricts: UserDistrictRepository,
) {
    suspend fun asGuest() = auth.continueAsGuest().adoptScans()

    suspend fun withGoogle(idToken: String) = auth.signInWithGoogle(idToken).adoptScans()

    suspend fun withEmail(email: String, password: String) =
        auth.signInWithEmail(email.trim(), password).adoptScans()

    suspend fun register(name: String, email: String, password: String) =
        auth.register(name.trim(), email.trim(), password).adoptScans()

    private suspend fun Result<SignInResult>.adoptScans(): Result<SignInResult> = onSuccess {
        scans.adoptScans(fromUid = it.replacedGuestUid, toUid = it.user.uid)
        it.replacedGuestUid?.let { guest -> userDistricts.handOver(fromUid = guest, toUid = it.user.uid) }
    }
}
