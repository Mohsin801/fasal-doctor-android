package pk.fasaldoctor.app.domain.repository

import pk.fasaldoctor.app.domain.model.OutbreakCounts

/** Anonymous outbreak counts shared by all users (Firestore `outbreak_weeks`). */
interface OutbreakRepository {

    /**
     * Queues one +1 for [labelKey] in [districtCode] during [week]. It is sent once per [scanId]
     * when the phone is online, even if the app is closed by then.
     */
    fun report(scanId: String, districtCode: String, labelKey: String, week: String)

    /** Counts summed over [weeks]. Throws when they cannot be loaded (e.g. offline). */
    suspend fun counts(weeks: List<String>): OutbreakCounts
}
