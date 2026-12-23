package pk.fasaldoctor.app.core.di

import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import pk.fasaldoctor.app.data.local.datastore.ChatQuotaDataStore
import pk.fasaldoctor.app.data.remote.ai.GeminiChatDataSource
import pk.fasaldoctor.app.data.repository.RoomChatRepository
import pk.fasaldoctor.app.domain.repository.AssistantService
import pk.fasaldoctor.app.domain.repository.ChatQuotaRepository
import pk.fasaldoctor.app.domain.repository.ChatRepository

/** AI assistant (Phase 8): Gemini through Firebase AI Logic, chat history in Room, daily cap in DataStore. */
@Module
@InstallIn(SingletonComponent::class)
abstract class AssistantModule {

    @Binds
    abstract fun bindAssistantService(impl: GeminiChatDataSource): AssistantService

    @Binds
    abstract fun bindChatRepository(impl: RoomChatRepository): ChatRepository

    @Binds
    abstract fun bindChatQuotaRepository(impl: ChatQuotaDataStore): ChatQuotaRepository
}
