package pk.fasaldoctor.app.domain.repository

import kotlinx.coroutines.flow.Flow

/**
 * The outbreak-map district of each account on this phone (keyed by uid). Signed out, there is no
 * district. A guest who links Google or email keeps the same uid, so it keeps its district.
 */
interface UserDistrictRepository {

    /** The signed-in account's district code; null when signed out or not chosen yet. */
    val districtCode: Flow<String?>

    suspend fun current(): String?

    /** Saves [code] for the signed-in account (ignored when signed out). */
    suspend fun set(code: String)

    /** True when the signed-in account has no district and has not been asked for one yet. */
    val shouldAsk: Flow<Boolean>

    /** Records that the signed-in account was asked, so Home asks only once per account. */
    suspend fun markAsked()

    /** A guest signed in to an existing account: gives that account the guest's district if it has none. */
    suspend fun handOver(fromUid: String, toUid: String)
}
