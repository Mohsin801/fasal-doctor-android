package pk.fasaldoctor.app.data.remote.ai

import com.google.firebase.ai.type.APINotConfiguredException
import com.google.firebase.ai.type.ContentBlockedException
import com.google.firebase.ai.type.InvalidAPIKeyException
import com.google.firebase.ai.type.PermissionMissingException
import com.google.firebase.ai.type.PromptBlockedException
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ResponseStoppedException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ServiceDisabledException
import com.google.firebase.ai.type.UnsupportedUserLocationException
import pk.fasaldoctor.app.domain.model.AssistantError
import java.io.IOException

/** Maps Firebase AI Logic failures to the friendly [AssistantError] cases. */
object AssistantErrorMapper {

    fun map(error: Throwable): AssistantError {
        val message = error.message.orEmpty()
        return when {
            error is QuotaExceededException -> AssistantError.QUOTA
            error is RequestTimeoutException -> AssistantError.NETWORK
            error is PromptBlockedException || error is ContentBlockedException || error is ResponseStoppedException ->
                AssistantError.BLOCKED
            error is PermissionMissingException || error is ServiceDisabledException ||
                error is APINotConfiguredException || error is InvalidAPIKeyException ||
                error is UnsupportedUserLocationException -> AssistantError.UNAVAILABLE
            error is ServerException -> when {
                QUOTA_HINTS.any { message.contains(it, ignoreCase = true) } -> AssistantError.QUOTA
                BUSY_HINTS.any { message.contains(it, ignoreCase = true) } -> AssistantError.BUSY
                SETUP_HINTS.any { message.contains(it, ignoreCase = true) } -> AssistantError.UNAVAILABLE
                else -> AssistantError.UNKNOWN
            }
            error.causes().any { it is IOException } -> AssistantError.NETWORK
            SETUP_HINTS.any { message.contains(it, ignoreCase = true) } -> AssistantError.UNAVAILABLE
            else -> AssistantError.UNKNOWN
        }
    }

    private fun Throwable.causes(): Sequence<Throwable> = generateSequence(this) { it.cause.takeIf { c -> c !== it } }.take(10)

    private val QUOTA_HINTS = listOf("429", "RESOURCE_EXHAUSTED", "quota")
    private val BUSY_HINTS = listOf("503", "UNAVAILABLE", "overloaded")
    private val SETUP_HINTS = listOf("App Check", "PERMISSION_DENIED", "403", "not found", "404")
}
