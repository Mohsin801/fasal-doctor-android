package pk.fasaldoctor.app.domain.usecase

import pk.fasaldoctor.app.domain.model.ClassificationDecision
import pk.fasaldoctor.app.domain.model.ClassificationPolicy
import pk.fasaldoctor.app.domain.model.Crop
import pk.fasaldoctor.app.domain.model.RejectReason
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.repository.DiseaseClassifier
import pk.fasaldoctor.app.domain.repository.ScanImageStore
import pk.fasaldoctor.app.domain.repository.ScanRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository
import java.util.UUID
import javax.inject.Inject

/**
 * Photo -> saved photo -> model -> crop mask + τ/δ rule -> saved scan, or a retake request.
 * A rejected photo is deleted again, so only answered scans are kept.
 *
 * A saved scan gets the signed-in account's district (if any) and is reported to the outbreak map
 * (diseases only; [ReportOutbreakUseCase]).
 */
class ClassifyLeafUseCase(
    private val imageStore: ScanImageStore,
    private val classifier: DiseaseClassifier,
    private val scanRepository: ScanRepository,
    private val currentDistrict: suspend () -> String?,
    private val reportOutbreak: (Scan) -> Unit,
    private val newId: () -> String,
    private val clock: () -> Long,
) {

    @Inject
    constructor(
        imageStore: ScanImageStore,
        classifier: DiseaseClassifier,
        scanRepository: ScanRepository,
        userDistricts: UserDistrictRepository,
        reportOutbreak: ReportOutbreakUseCase,
    ) : this(
        imageStore,
        classifier,
        scanRepository,
        currentDistrict = { userDistricts.current() },
        reportOutbreak = reportOutbreak::invoke,
        newId = { UUID.randomUUID().toString() },
        clock = System::currentTimeMillis,
    )

    sealed interface Result {
        data class Success(val scanId: String) : Result
        data class Retake(val reason: RejectReason) : Result
    }

    suspend operator fun invoke(sourceUri: String, crop: Crop): Result {
        val scanId = newId()
        val imagePath = imageStore.import(sourceUri, scanId)
        try {
            val config = classifier.config()
            val output = classifier.classify(imagePath)
            return when (val decision = ClassificationPolicy.decide(output.probabilities, crop, config)) {
                is ClassificationDecision.Rejected -> {
                    imageStore.delete(scanId)
                    Result.Retake(decision.reason)
                }
                is ClassificationDecision.Accepted -> {
                    val scan = Scan(
                        id = scanId,
                        crop = crop,
                        labelKey = decision.top.labelKey,
                        confidence = decision.top.probability,
                        generalRust = decision.generalRust,
                        topPredictions = decision.ranked.take(TOP_N),
                        imagePath = imagePath,
                        createdAt = clock(),
                        inferenceMillis = output.inferenceMillis,
                        modelVersion = config.version,
                        districtCode = currentDistrict(),
                    )
                    scanRepository.save(scan)
                    // Best effort: the scan is saved even if queueing the map report fails.
                    runCatching { reportOutbreak(scan) }
                    Result.Success(scanId)
                }
            }
        } catch (e: Exception) {
            // Don't leave an orphan photo behind (also on cancellation), then rethrow.
            imageStore.delete(scanId)
            throw e
        }
    }

    private companion object {
        const val TOP_N = 3
    }
}
