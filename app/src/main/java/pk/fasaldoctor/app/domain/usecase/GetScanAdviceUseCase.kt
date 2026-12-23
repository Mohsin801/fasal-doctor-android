package pk.fasaldoctor.app.domain.usecase

import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.Scan
import pk.fasaldoctor.app.domain.model.ScanAdvice
import pk.fasaldoctor.app.domain.model.WheatRustRule
import pk.fasaldoctor.app.domain.repository.DiseaseContentRepository
import javax.inject.Inject

/** Picks the content for a scan, applying the wheat-rust rule ([Scan.generalRust]). */
class GetScanAdviceUseCase @Inject constructor(
    private val contentRepository: DiseaseContentRepository,
) {

    suspend operator fun invoke(scan: Scan, language: AppLanguage): ScanAdvice {
        val labelInfo = contentRepository.get(scan.labelKey, language)
        if (!scan.generalRust) return ScanAdvice(labelInfo, scan.labelKey)
        val rustInfo = contentRepository.get(WheatRustRule.GENERAL_RUST, language)
            ?: return ScanAdvice(labelInfo, scan.labelKey) // old content file: show the label itself
        return ScanAdvice(rustInfo, WheatRustRule.GENERAL_RUST, likelyRust = labelInfo?.shortName)
    }
}
