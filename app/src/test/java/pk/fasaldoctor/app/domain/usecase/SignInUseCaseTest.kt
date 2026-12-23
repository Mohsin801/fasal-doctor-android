package pk.fasaldoctor.app.domain.usecase

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pk.fasaldoctor.app.domain.model.AuthError
import pk.fasaldoctor.app.domain.model.AuthException
import pk.fasaldoctor.app.domain.model.AuthProvider
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.SignInResult
import pk.fasaldoctor.app.domain.model.UserProfile
import pk.fasaldoctor.app.domain.repository.AuthRepository
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository

class SignInUseCaseTest {

    private val account = UserProfile("account-uid", "Ali", "ali@example.com", AuthProvider.EMAIL, true)

    private class FakeAuth(var next: Result<SignInResult>) : AuthRepository {
        val calls = mutableListOf<String>()
        override val currentUser = MutableStateFlow<UserProfile?>(null)
        override fun currentUserNow(): UserProfile? = currentUser.value
        override suspend fun continueAsGuest() = next.also { calls += "guest" }
        override suspend fun signInWithGoogle(idToken: String) = next.also { calls += "google:$idToken" }
        override suspend fun signInWithEmail(email: String, password: String) =
            next.also { calls += "email:$email" }
        override suspend fun register(name: String, email: String, password: String) =
            next.also { calls += "register:$name:$email" }
        override suspend fun sendPasswordReset(email: String) = Result.success(Unit)
        override suspend fun sendEmailVerification() = Result.success(Unit)
        override suspend fun reloadUser() = Result.success(currentUser.value)
        override suspend fun signOut() = Unit
    }

    private class FakeScans : ScanRepository {
        val adopted = mutableListOf<Pair<String?, String>>()
        override suspend fun save(scan: Scan) = Unit
        override suspend fun get(id: String): Scan? = null
        override fun observe(crop: Crop?, limit: Int?) = emptyFlow<List<Scan>>()
        override suspend fun delete(id: String) = Unit
        override suspend fun setDistrictIfMissing(id: String, districtCode: String) = false
        override suspend fun restore(id: String) = Unit
        override suspend fun purgeDeletedPhotos() = Unit
        override suspend fun adoptScans(fromUid: String?, toUid: String) {
            adopted += fromUid to toUid
        }
    }

    private class FakeDistricts : UserDistrictRepository {
        val handedOver = mutableListOf<Pair<String, String>>()
        override val districtCode = MutableStateFlow<String?>(null)
        override suspend fun current() = districtCode.value
        override suspend fun set(code: String) = Unit
        override val shouldAsk = MutableStateFlow(false)
        override suspend fun markAsked() = Unit
        override suspend fun handOver(fromUid: String, toUid: String) {
            handedOver += fromUid to toUid
        }
    }

    private val districts = FakeDistricts()

    @Test
    fun linkedGuestKeepsUidAndClaimsUnownedScans() = runTest {
        val auth = FakeAuth(Result.success(SignInResult(account)))
        val scans = FakeScans()

        SignInUseCase(auth, scans, districts).withGoogle("token")

        assertEquals(listOf("google:token"), auth.calls)
        assertEquals(listOf<Pair<String?, String>>(null to "account-uid"), scans.adopted)
        // Same uid: the district is already the account's, nothing to hand over.
        assertTrue(districts.handedOver.isEmpty())
    }

    @Test
    fun guestSigningInToExistingAccountHandsOverTheirScans() = runTest {
        val auth = FakeAuth(Result.success(SignInResult(account, replacedGuestUid = "guest-uid")))
        val scans = FakeScans()

        SignInUseCase(auth, scans, districts).withEmail("  ali@example.com ", "secret")

        assertEquals(listOf("email:ali@example.com"), auth.calls)
        assertEquals(listOf<Pair<String?, String>>("guest-uid" to "account-uid"), scans.adopted)
        assertEquals(listOf("guest-uid" to "account-uid"), districts.handedOver)
    }

    @Test
    fun registerTrimsInput() = runTest {
        val auth = FakeAuth(Result.success(SignInResult(account)))

        SignInUseCase(auth, FakeScans(), districts).register("  Ali ", " ali@example.com", "secret")

        assertEquals(listOf("register:Ali:ali@example.com"), auth.calls)
    }

    @Test
    fun failureLeavesScansAlone() = runTest {
        val auth = FakeAuth(Result.failure(AuthException(AuthError.NETWORK)))
        val scans = FakeScans()

        val result = SignInUseCase(auth, scans, districts).asGuest()

        assertTrue(result.isFailure)
        assertEquals(AuthError.NETWORK, (result.exceptionOrNull() as AuthException).error)
        assertTrue(scans.adopted.isEmpty())
    }
}
