package pk.fasaldoctor.app.domain.usecase

import pk.fasaldoctor.app.domain.model.District
import pk.fasaldoctor.app.domain.model.IsoWeek
import pk.fasaldoctor.app.domain.model.OutbreakLabels
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import pk.fasaldoctor.app.domain.repository.LocationProvider
import pk.fasaldoctor.app.domain.repository.OutbreakRepository
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import javax.inject.Inject

/**
 * Adds a scan to the outbreak map: +1 for its disease in its district, in the week it was made.
 * Healthy leaves and scans without a district are not counted. Call it only when a scan gets its
 * district (when it is made, or later from the result screen), so each scan counts once.
 */
class ReportOutbreakUseCase @Inject constructor(
    private val outbreakRepository: OutbreakRepository,
) {
    operator fun invoke(scan: Scan) {
        val district = scan.districtCode ?: return
        if (!OutbreakLabels.isReported(scan.labelKey)) return
        outbreakRepository.report(scan.id, district, scan.labelKey, IsoWeek.of(scan.createdAt))
    }
}

/** Saves [District] as the user's district and, if the scan had none, tags and reports it. */
class AssignScanDistrictUseCase @Inject constructor(
    private val scanRepository: ScanRepository,
    private val userDistricts: UserDistrictRepository,
    private val reportOutbreak: ReportOutbreakUseCase,
) {
    suspend operator fun invoke(scanId: String, districtCode: String) {
        userDistricts.set(districtCode)
        if (scanRepository.setDistrictIfMissing(scanId, districtCode)) {
            scanRepository.get(scanId)?.let(reportOutbreak::invoke)
        }
    }
}

/** The district at the phone's coarse location, looked up on the phone; null if unknown. */
class DetectDistrictUseCase @Inject constructor(
    private val locationProvider: LocationProvider,
    private val districtRepository: DistrictRepository,
) {
    suspend operator fun invoke(): District? =
        locationProvider.currentLocation()?.let { districtRepository.locate(it) }
}
