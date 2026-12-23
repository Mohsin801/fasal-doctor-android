package pk.fasaldoctor.app.data.content

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import pk.fasaldoctor.app.core.common.IoDispatcher
import pk.fasaldoctor.app.domain.model.AppLanguage
import pk.fasaldoctor.app.domain.model.DiseaseInfo
import pk.fasaldoctor.app.domain.repository.DiseaseContentRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Disease text bundled in assets (diseases_ur.json, diseases_en.json), cached per language. */
@Singleton
class AssetDiseaseContentSource @Inject constructor(
    @ApplicationContext private val context: Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : DiseaseContentRepository {

    private val mutex = Mutex()
    private val cache = mutableMapOf<AppLanguage, Map<String, DiseaseInfo>>()

    override suspend fun get(labelKey: String, language: AppLanguage): DiseaseInfo? =
        mutex.withLock {
            cache.getOrPut(language) {
                withContext(io) {
                    val json = context.assets.open(fileName(language)).bufferedReader().use { it.readText() }
                    DiseaseContentParser.parse(json)
                }
            }
        }[labelKey]

    companion object {
        fun fileName(language: AppLanguage) = "diseases_${language.tag}.json"
    }
}
