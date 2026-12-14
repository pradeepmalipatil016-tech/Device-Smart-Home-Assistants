package com.scrollless.app.data.integration

import com.scrollless.app.domain.integration.IntegrationCapability
import com.scrollless.app.domain.integration.IntegrationProvider
import com.scrollless.app.domain.integration.IntegrationRequest
import com.scrollless.app.domain.integration.IntegrationResult
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull

private val json = Json { ignoreUnknownKeys = true }
private fun JsonObject.text(key: String): String = this[key]?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.number(key: String): Double? = this[key]?.jsonPrimitive?.doubleOrNull
private fun JsonObject.arrayText(key: String, index: Int): String = this[key]?.jsonArray?.getOrNull(index)?.jsonPrimitive?.contentOrNull.orEmpty()
private fun JsonObject.arrayNumber(key: String, index: Int): Double? = this[key]?.jsonArray?.getOrNull(index)?.jsonPrimitive?.doubleOrNull

data class IntegrationHttpResponse(val code: Int, val body: String)

interface IntegrationHttpTransport {
    suspend fun get(url: String, headers: Map<String, String> = emptyMap()): IntegrationHttpResponse
}

class JavaNetIntegrationHttpTransport(private val timeoutMs: Int = 15_000) : IntegrationHttpTransport {
    override suspend fun get(url: String, headers: Map<String, String>): IntegrationHttpResponse {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = timeoutMs
            readTimeout = timeoutMs
            headers.forEach { (key, value) -> setRequestProperty(key, value) }
        }
        val stream = if (connection.responseCode in 200..299) connection.inputStream else connection.errorStream
        return IntegrationHttpResponse(connection.responseCode, stream?.bufferedReader()?.use { it.readText() }.orEmpty())
    }
}

private fun enc(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8.toString())
private fun httpFailure(provider: String, response: IntegrationHttpResponse): IntegrationResult.Failure =
    IntegrationResult.Failure(
        if (response.code == 429) com.scrollless.app.domain.integration.IntegrationStatus.QUOTA_EXHAUSTED else com.scrollless.app.domain.integration.IntegrationStatus.NETWORK_ERROR,
        "$provider returned an error (${response.code}).",
        retryable = response.code >= 500,
        providerId = provider
    )

class OpenMeteoProvider(
    private val transport: IntegrationHttpTransport,
    private val geocoder: OpenMeteoGeocoder = OpenMeteoGeocoder(transport)
) : IntegrationProvider {
    override val id = "open-meteo"
    override val capabilities = setOf(IntegrationCapability.WEATHER)
    override suspend fun isAvailable() = true

    override suspend fun execute(request: IntegrationRequest): IntegrationResult {
        val latitude = request.parameters["latitude"]
        val longitude = request.parameters["longitude"]
        val location = request.parameters["location"]
        val coordinates = if (!latitude.isNullOrBlank() && !longitude.isNullOrBlank()) latitude to longitude
        else if (!location.isNullOrBlank()) geocoder.resolve(location) ?: return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "I could not find that location. Try a city name or coordinates.", providerId = id)
        else return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "Tell me a city or provide a location before asking for weather.", providerId = id)
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${enc(coordinates.first)}&longitude=${enc(coordinates.second)}&current_weather=true&hourly=temperature_2m,precipitation_probability,windspeed_10m&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,windspeed_10m_max&timezone=auto"
        val response = transport.get(url)
        if (response.code !in 200..299) return httpFailure(id, response)
        return try {
            val root = json.parseToJsonElement(response.body).jsonObject
            val current = root["current_weather"]?.jsonObject ?: return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "Weather data was unavailable.", providerId = id)
            val label = location ?: "your location"
            val daily = root["daily"]?.jsonObject
            val hourly = root["hourly"]?.jsonObject
            val dailySummary = daily?.let { " Today: ${it.arrayNumber("temperature_2m_min", 0) ?: "?"}–${it.arrayNumber("temperature_2m_max", 0) ?: "?"}°C, precipitation chance ${it.arrayNumber("precipitation_probability_max", 0) ?: "?"}%, max wind ${it.arrayNumber("windspeed_10m_max", 0) ?: "?"} km/h." }.orEmpty()
            val hourlySummary = hourly?.let { " Next hourly reading: ${it.arrayNumber("temperature_2m", 0) ?: "?"}°C, precipitation chance ${it.arrayNumber("precipitation_probability", 0) ?: "?"}%, wind ${it.arrayNumber("windspeed_10m", 0) ?: "?"} km/h." }.orEmpty()
            IntegrationResult.Success(id, "Weather for $label: ${current.number("temperature") ?: "unknown"}°C, wind ${current.number("windspeed") ?: "unknown"} km/h.$dailySummary$hourlySummary Forecast data is from Open-Meteo.", mapOf("latitude" to coordinates.first, "longitude" to coordinates.second))
        } catch (exception: Exception) { IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "Weather data could not be read: ${exception.message ?: "invalid response"}.", providerId = id) }
    }
}

class OpenMeteoGeocoder(private val transport: IntegrationHttpTransport) {
    suspend fun resolve(location: String): Pair<String, String>? {
        val response = transport.get("https://geocoding-api.open-meteo.com/v1/search?name=${enc(location)}&count=1&language=en&format=json")
        if (response.code !in 200..299) return null
        return try {
            val result = json.parseToJsonElement(response.body).jsonObject["results"]?.jsonArray?.firstOrNull()?.jsonObject ?: return null
            (result.number("latitude") ?: return null).toString() to (result.number("longitude") ?: return null).toString()
        } catch (_: Exception) { null }
    }
}

class FrankfurterProvider(private val transport: IntegrationHttpTransport) : IntegrationProvider {
    override val id = "frankfurter"
    override val capabilities = setOf(IntegrationCapability.CURRENCY)
    override suspend fun isAvailable() = true
    override suspend fun execute(request: IntegrationRequest): IntegrationResult {
        if (request.operation == "currencies") {
            val response = transport.get("https://api.frankfurter.dev/v1/currencies")
            if (response.code !in 200..299) return httpFailure(id, response)
            return try {
                val codes = json.parseToJsonElement(response.body).jsonObject.keys.sorted().joinToString(", ")
                IntegrationResult.Success(id, "Supported reference currencies: $codes")
            } catch (_: Exception) { IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "Currency list could not be read.", providerId = id) }
        }
        val base = request.parameters["base"]?.uppercase() ?: return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "Tell me the base currency.", providerId = id)
        val quote = request.parameters["quote"]?.uppercase() ?: return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "Tell me the target currency.", providerId = id)
        val date = request.parameters["date"]?.takeIf { it.matches(Regex("\\d{4}-\\d{2}-\\d{2}")) } ?: "latest"
        val response = transport.get("https://api.frankfurter.dev/v1/$date?base=${enc(base)}&symbols=${enc(quote)}")
        if (response.code !in 200..299) return httpFailure(id, response)
        return try {
            val root = json.parseToJsonElement(response.body).jsonObject
            val rate = root["rates"]?.jsonObject?.number(quote) ?: Double.NaN
            if (rate.isNaN()) return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "That currency pair is unsupported.", providerId = id)
            val amount = request.parameters["amount"]?.toDoubleOrNull() ?: 1.0
            val result = amount * rate
            IntegrationResult.Success(id, "Reference exchange rate: ${format(amount)} $base = ${format(result)} $quote. Rate date: ${root.text("date").ifBlank { date }}. This is not a guaranteed transaction rate.", mapOf("base" to base, "quote" to quote, "rate" to rate.toString()))
        } catch (exception: Exception) { IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "Currency data could not be read: ${exception.message ?: "invalid response"}.", providerId = id) }
    }
    companion object { fun format(value: Double): String = "%.4f".format(java.util.Locale.US, value).trimEnd('0').trimEnd('.') }
}

class NasaProvider(private val transport: IntegrationHttpTransport, private val apiKey: String? = null) : IntegrationProvider {
    override val id = "nasa"
    override val capabilities = setOf(IntegrationCapability.KNOWLEDGE)
    override fun supports(request: IntegrationRequest) = request.operation == "apod"
    override suspend fun isAvailable() = !apiKey.isNullOrBlank()
    override suspend fun execute(request: IntegrationRequest): IntegrationResult {
        if (apiKey.isNullOrBlank()) return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.PROVIDER_UNAVAILABLE, "NASA integration is not configured for this build.", providerId = id)
        val response = transport.get("https://api.nasa.gov/planetary/apod?api_key=${enc(apiKey)}")
        if (response.code !in 200..299) return httpFailure(id, response)
        return try {
            val root = json.parseToJsonElement(response.body).jsonObject
            IntegrationResult.Success(id, "NASA Astronomy Picture of the Day (${root.text("date")}): ${root.text("title")}. ${root.text("explanation")}", mapOf("url" to root.text("url"), "mediaType" to root.text("media_type")))
        } catch (exception: Exception) { IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "NASA data could not be read: ${exception.message ?: "invalid response"}.", providerId = id) }
    }
}

class OpenLibraryProvider(private val transport: IntegrationHttpTransport) : IntegrationProvider {
    override val id = "open-library"
    override val capabilities = setOf(IntegrationCapability.KNOWLEDGE)
    override fun supports(request: IntegrationRequest) = request.operation == "books"
    override suspend fun isAvailable() = true
    override suspend fun execute(request: IntegrationRequest): IntegrationResult {
        val query = request.parameters["query"]?.takeIf { it.isNotBlank() } ?: return IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_REQUEST, "Tell me a book title or author to search for.", providerId = id)
        val field = if (request.parameters["author"].isNullOrBlank()) "title" else "author"
        val response = transport.get("https://openlibrary.org/search.json?$field=${enc(query)}&limit=5", mapOf("User-Agent" to "ScrollLess/0.1 (local-first assistant)"))
        if (response.code !in 200..299) return httpFailure(id, response)
        return try {
            val docs = json.parseToJsonElement(response.body).jsonObject["docs"]?.jsonArray ?: JsonArray(emptyList())
            if (docs.size == 0) return IntegrationResult.Success(id, "No books were found for $query.")
            val lines = (0 until minOf(docs.size, 5)).mapNotNull { index ->
                val book = docs[index].jsonObject
                val title = book.text("title").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val authors = book["author_name"]?.jsonArray?.firstOrNull()?.jsonPrimitive?.contentOrNull.orEmpty()
                val coverId = book["cover_i"]?.jsonPrimitive?.intOrNull
                val cover = coverId?.takeIf { it > 0 }?.let { " https://covers.openlibrary.org/b/id/${it}-M.jpg" }.orEmpty()
                "• $title${if (authors.isBlank()) "" else " by $authors"}$cover"
            }
            IntegrationResult.Success(id, "Open Library results for $query:\n${lines.joinToString("\n")}")
        } catch (exception: Exception) { IntegrationResult.Failure(com.scrollless.app.domain.integration.IntegrationStatus.INVALID_RESPONSE, "Book data could not be read: ${exception.message ?: "invalid response"}.", providerId = id) }
    }
}
