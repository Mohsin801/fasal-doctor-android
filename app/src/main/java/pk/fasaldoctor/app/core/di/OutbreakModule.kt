package pk.fasaldoctor.app.core.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pk.fasaldoctor.app.data.local.datastore.UserDistrictDataStore
import pk.fasaldoctor.app.data.location.AssetDistrictRepository
import pk.fasaldoctor.app.data.location.FusedLocationProvider
import pk.fasaldoctor.app.data.outbreak.FirestoreOutbreakRepository
import pk.fasaldoctor.app.domain.repository.DistrictRepository
import pk.fasaldoctor.app.domain.repository.LocationProvider
import pk.fasaldoctor.app.domain.repository.OutbreakRepository
import pk.fasaldoctor.app.domain.repository.UserDistrictRepository

/** Outbreak map: bundled district boundaries, coarse location and the shared Firestore counters. */
@Module
@InstallIn(SingletonComponent::class)
abstract class OutbreakModule {

    @Binds
    abstract fun bindDistrictRepository(impl: AssetDistrictRepository): DistrictRepository

    @Binds
    abstract fun bindLocationProvider(impl: FusedLocationProvider): LocationProvider

    @Binds
    abstract fun bindOutbreakRepository(impl: FirestoreOutbreakRepository): OutbreakRepository

    @Binds
    abstract fun bindUserDistrictRepository(impl: UserDistrictDataStore): UserDistrictRepository
}
