package pk.fasaldoctor.app.data.remote.ai

import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import org.junit.Assert.assertEquals
import org.junit.Test
import pk.fasaldoctor.app.domain.model.AssistantError
import java.net.UnknownHostException

class AssistantErrorMapperTest {

    /**
     * The SDK's exception constructors are Kotlin-internal (public in bytecode), so tests build them
     * by reflection, through Kotlin's default-arguments constructor (every parameter but the message defaulted).
     */
    private inline fun <reified T : Throwable> sdk(message: String): T {
        val c = T::class.java.constructors.first { it.parameterTypes.last().name == "kotlin.jvm.internal.DefaultConstructorMarker" }
        val args = arrayOfNulls<Any>(c.parameterTypes.size)
        args[0] = message
        args[args.size - 2] = 1.inv() // default mask: all parameters except the first
        return c.newInstance(*args) as T
    }

    @Test
    fun quota() {
        assertEquals(AssistantError.QUOTA, AssistantErrorMapper.map(sdk<QuotaExceededException>("quota")))
        assertEquals(AssistantError.QUOTA, AssistantErrorMapper.map(sdk<ServerException>("HTTP 429 RESOURCE_EXHAUSTED")))
    }

    @Test
    fun busy() {
        assertEquals(AssistantError.BUSY, AssistantErrorMapper.map(sdk<ServerException>("503: The model is overloaded")))
    }

    @Test
    fun appCheckOrSetup() {
        assertEquals(
            AssistantError.UNAVAILABLE,
            AssistantErrorMapper.map(sdk<ServerException>("PERMISSION_DENIED: you must enforce Firebase App Check")),
        )
    }

    @Test
    fun network() {
        assertEquals(AssistantError.NETWORK, AssistantErrorMapper.map(sdk<RequestTimeoutException>("timeout")))
        assertEquals(AssistantError.NETWORK, AssistantErrorMapper.map(RuntimeException("x", UnknownHostException("host"))))
    }

    @Test
    fun anythingElse() {
        assertEquals(AssistantError.UNKNOWN, AssistantErrorMapper.map(IllegalStateException("odd")))
    }
}
