package com.scrollless.app.data.integration

import com.scrollless.app.domain.integration.IntegrationCapability
import com.scrollless.app.domain.integration.IntegrationRequest
import com.scrollless.app.domain.integration.IntegrationResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class FreeApiProvidersTest {
    private class FakeTransport(private val body: String, private val code: Int = 200) : IntegrationHttpTransport {
        var lastUrl = ""
        override suspend fun get(url: String, headers: Map<String, String>): IntegrationHttpResponse { lastUrl = url; return IntegrationHttpResponse(code, body) }
    }

    @Test fun weatherResponseParsing() = runBlocking {
        val provider = OpenMeteoProvider(FakeTransport("{\"current_weather\":{\"temperature\":28.2,\"windspeed\":7.1}}"))
        val result = provider.execute(IntegrationRequest(IntegrationCapability.WEATHER, "forecast", mapOf("latitude" to "28.6", "longitude" to "77.2")))
        assertTrue(result.toString(), result is IntegrationResult.Success)
        assertTrue((result as IntegrationResult.Success).text.contains("28.2"))
    }

    @Test fun currencyResponseParsing() = runBlocking {
        val provider = FrankfurterProvider(FakeTransport("{\"date\":\"2026-12-10\",\"rates\":{\"INR\":84.5}}"))
        val result = provider.execute(IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("amount" to "100", "base" to "USD", "quote" to "INR")))
        assertTrue(result.toString(), result is IntegrationResult.Success)
        assertTrue((result as IntegrationResult.Success).text.contains("8450"))
    }

    @Test fun nasaAndOpenLibraryResponseParsing() = runBlocking {
        val nasa = NasaProvider(FakeTransport("{\"date\":\"2026-12-10\",\"title\":\"Stars\",\"explanation\":\"Sky\",\"url\":\"https://example.test\"}"), "DEMO_KEY")
        val nasaResult = nasa.execute(IntegrationRequest(IntegrationCapability.KNOWLEDGE, "apod"))
        assertTrue(nasaResult.toString(), nasaResult is IntegrationResult.Success)
        assertTrue((nasaResult as IntegrationResult.Success).text.contains("Stars"))
        val books = OpenLibraryProvider(FakeTransport("{\"docs\":[{\"title\":\"Kotlin\",\"author_name\":[\"A. Author\"],\"cover_i\":123}] }"))
        val bookResult = books.execute(IntegrationRequest(IntegrationCapability.KNOWLEDGE, "books", mapOf("query" to "Kotlin")))
        assertTrue(bookResult.toString(), bookResult is IntegrationResult.Success)
        assertTrue((bookResult as IntegrationResult.Success).text.contains("Kotlin"))
    }

    @Test fun malformedResponseIsRejected() = runBlocking {
        val result = FrankfurterProvider(FakeTransport("not-json")).execute(IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("base" to "USD", "quote" to "INR")))
        assertTrue(result is IntegrationResult.Failure)
    }
}
