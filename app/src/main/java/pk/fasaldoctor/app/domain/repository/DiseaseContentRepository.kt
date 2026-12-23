package pk.fasaldoctor.app.domain.repository

import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.DiseaseInfo

/** Symptoms, treatment and prevention text, bundled with the app so it works offline. */
interface DiseaseContentRepository {

    suspend fun get(labelKey: String, language: AppLanguage): DiseaseInfo?
}
