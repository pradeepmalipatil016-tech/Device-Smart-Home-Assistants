package com.scrollless.app.domain.personalization

import com.scrollless.app.domain.integration.IntegrationCapability
import com.scrollless.app.domain.integration.IntegrationRequest

enum class PersonalizationKey(val storageKey: String, val label: String) {
    LANGUAGE("language", "Response language"),
    WEATHER_LOCATION("weather_location", "Weather location"),
    CURRENCY("currency", "Preferred currency"),
    RESPONSE_STYLE("response_style", "Response style")
}

enum class PreferenceSource { EXPLICIT, INFERRED }

data class LearnedPreference(
    val key: PersonalizationKey,
    val value: String,
    val confidence: Double,
    val source: PreferenceSource,
    val updatedAtEpochMs: Long
)

data class CommandPattern(
    val pattern: String,
    val count: Int,
    val confidence: Double,
    val updatedAtEpochMs: Long
)

data class FileAccessReference(
    val reference: String,
    val category: String,
    val count: Int,
    val updatedAtEpochMs: Long
)

data class PersonalizationSettings(val enabled: Boolean = true)

interface UserPreferenceRepository {
    fun settings(): PersonalizationSettings
    fun setEnabled(enabled: Boolean)
    fun preferences(): List<LearnedPreference>
    fun preference(key: PersonalizationKey): LearnedPreference?
    fun savePreference(preference: LearnedPreference)
    fun deletePreference(key: PersonalizationKey)
    fun clearLearnedData()
    fun commandPatterns(): List<CommandPattern>
    fun recordCommand(pattern: CommandPattern)
    fun fileReferences(): List<FileAccessReference>
    fun recordFileReference(reference: FileAccessReference)
}

data class PersonalizationSuggestion(val request: IntegrationRequest, val usedKeys: Set<PersonalizationKey> = emptySet())

interface PersonalizationEngine {
    fun settings(): PersonalizationSettings
    fun setEnabled(enabled: Boolean)
    fun preferences(): List<LearnedPreference>
    fun saveExplicitPreference(key: PersonalizationKey, value: String)
    fun deletePreference(key: PersonalizationKey)
    fun clearAllLearnedData()
    fun recordCommand(text: String)
    fun recordFileAccess(reference: String, category: String)
    fun applySuggestions(request: IntegrationRequest): PersonalizationSuggestion
}

class AdaptivePersonalizationEngine(private val repository: UserPreferenceRepository) : PersonalizationEngine {
    override fun settings(): PersonalizationSettings = repository.settings()
    override fun setEnabled(enabled: Boolean) = repository.setEnabled(enabled)
    override fun preferences(): List<LearnedPreference> = repository.preferences()

    override fun saveExplicitPreference(key: PersonalizationKey, value: String) {
        if (!settings().enabled || value.isBlank()) return
        repository.savePreference(LearnedPreference(key, value.trim(), 1.0, PreferenceSource.EXPLICIT, System.currentTimeMillis()))
    }

    override fun deletePreference(key: PersonalizationKey) = repository.deletePreference(key)
    override fun clearAllLearnedData() = repository.clearLearnedData()

    override fun recordCommand(text: String) {
        if (!settings().enabled || text.isBlank() || SENSITIVE_ACTIONS.any { text.contains(it, ignoreCase = true) }) return
        val pattern = classify(text) ?: return
        val previous = repository.commandPatterns().firstOrNull { it.pattern == pattern }
        val count = (previous?.count ?: 0) + 1
        repository.recordCommand(CommandPattern(pattern, count, (0.2 + count * 0.15).coerceAtMost(0.95), System.currentTimeMillis()))
    }

    override fun recordFileAccess(reference: String, category: String) {
        if (!settings().enabled || reference.isBlank() || SENSITIVE_ACTIONS.any { reference.contains(it, ignoreCase = true) }) return
        val previous = repository.fileReferences().firstOrNull { it.reference == reference && it.category == category }
        repository.recordFileReference(FileAccessReference(reference, category, (previous?.count ?: 0) + 1, System.currentTimeMillis()))
    }

    override fun applySuggestions(request: IntegrationRequest): PersonalizationSuggestion {
        if (!settings().enabled) return PersonalizationSuggestion(request)
        val values = request.parameters.toMutableMap()
        val used = mutableSetOf<PersonalizationKey>()
        if (request.capability == IntegrationCapability.WEATHER && values["location"].isNullOrBlank()) {
            repository.preference(PersonalizationKey.WEATHER_LOCATION)?.value?.let { values["location"] = it; used += PersonalizationKey.WEATHER_LOCATION }
        }
        if (request.capability == IntegrationCapability.CURRENCY && values["quote"].isNullOrBlank()) {
            repository.preference(PersonalizationKey.CURRENCY)?.value?.let { values["quote"] = it; used += PersonalizationKey.CURRENCY }
        }
        return PersonalizationSuggestion(request.copy(parameters = values), used)
    }

    /** Stores only a coarse behavioral category; raw commands and message text are never persisted. */
    private fun classify(text: String): String? {
        val value = text.lowercase()
        return when {
            value.contains("weather") || value.contains("forecast") -> "information:weather"
            value.contains("currency") || value.contains("exchange rate") || value.contains("convert ") -> "information:currency"
            value.contains("book") || value.contains("nasa") || value.contains("astronomy") -> "information:knowledge"
            value.contains("follow up") || value.contains("what about") || value.contains("and tomorrow") -> "conversation:follow-up"
            value.contains("settings") || value.contains("wifi") || value.contains("bluetooth") -> "device:settings"
            value.contains("battery") || value.contains("device information") -> "device:status"
            else -> null
        }
    }

    companion object {
        private val SENSITIVE_ACTIONS = setOf("send", "message", "call", "delete", "share", "password", "security", "payment", "transfer")
    }
}
