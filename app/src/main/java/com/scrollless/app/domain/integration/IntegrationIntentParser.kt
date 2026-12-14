package com.scrollless.app.domain.integration

class IntegrationIntentParser {
    fun parse(text: String): IntegrationRequest? {
        val input = text.trim()
        val lower = input.lowercase()
        if (lower.contains("weather") || lower.contains("forecast")) {
            val location = Regex("\\b(?:in|for)\\s+(.+?)(?:\\s+(?:today|tomorrow|this week))?$", RegexOption.IGNORE_CASE).find(input)?.groupValues?.get(1)?.trim()
            return IntegrationRequest(IntegrationCapability.WEATHER, "forecast", location?.let { mapOf("location" to it) } ?: emptyMap())
        }
        val currency = Regex("(?:convert\\s+)?(?:([0-9]+(?:\\.[0-9]+)?)\\s*)?([A-Za-z]{3})\\s+(?:to|into)\\s+([A-Za-z]{3})", RegexOption.IGNORE_CASE).find(input)
        val naturalCurrency = Regex("convert\\s+([0-9]+(?:\\.[0-9]+)?)\\s+(?:dollars?|usd)", RegexOption.IGNORE_CASE).find(input)
        if (currency != null || naturalCurrency != null || (lower.contains("exchange rate") && Regex("\\b[A-Za-z]{3}\\b.*\\b[A-Za-z]{3}\\b").containsMatchIn(input))) {
            if (naturalCurrency != null && currency == null) return IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("amount" to naturalCurrency.groupValues[1], "base" to "USD"))
            val match = currency ?: Regex("\\b([A-Za-z]{3})\\b.*\\b([A-Za-z]{3})\\b", RegexOption.IGNORE_CASE).find(input)!!
            val groups = match.groupValues
            return if (currency != null) IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("amount" to (groups[1].ifBlank { "1" }), "base" to groups[2], "quote" to groups[3]))
            else IntegrationRequest(IntegrationCapability.CURRENCY, "latest", mapOf("amount" to "1", "base" to groups[1], "quote" to groups[2]))
        }
        if (lower.contains("nasa") || lower.contains("astronomy picture") || lower.contains("picture of the day")) return IntegrationRequest(IntegrationCapability.KNOWLEDGE, "apod")
        if (lower.contains("book") && (lower.contains("find") || lower.contains("search") || lower.contains("show"))) {
            val author = Regex("\\bby\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.groupValues?.get(1)?.trim()
            val query = if (author != null) author else Regex("(?:about|for|books?\\s+on)\\s+(.+)$", RegexOption.IGNORE_CASE).find(input)?.groupValues?.get(1)?.trim()
            return IntegrationRequest(IntegrationCapability.KNOWLEDGE, "books", buildMap { query?.let { put("query", it) }; if (author != null) put("author", author) })
        }
        return null
    }
}
