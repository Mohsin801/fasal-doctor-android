package pk.fasaldoctor.app.core.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pk.fasaldoctor.app.data.content.AssetDiseaseContentSource
import pk.fasaldoctor.app.data.local.files.ImageStorage
import pk.fasaldoctor.app.data.ml.LiteRtDiseaseClassifier
import pk.fasaldoctor.app.data.repository.RoomScanRepository
import pk.fasaldoctor.app.domain.repository.DiseaseClassifier
import pk.fasaldoctor.app.domain.repository.DiseaseContentRepository
import pk.fasaldoctor.app.domain.repository.ScanImageStore
import pk.fasaldoctor.app.domain.repository.ScanRepository

/** Scan pipeline bindings: model, photo storage, disease text and scan storage. */
@Module
@InstallIn(SingletonComponent::class)
abstract class ScanModule {

    @Binds
    abstract fun bindDiseaseClassifier(impl: LiteRtDiseaseClassifier): DiseaseClassifier

    @Binds
    abstract fun bindScanImageStore(impl: ImageStorage): ScanImageStore

    @Binds
    abstract fun bindDiseaseContentRepository(impl: AssetDiseaseContentSource): DiseaseContentRepository

    /** Room: history survives restarts (offline-first). */
    @Binds
    abstract fun bindScanRepository(impl: RoomScanRepository): ScanRepository
}
