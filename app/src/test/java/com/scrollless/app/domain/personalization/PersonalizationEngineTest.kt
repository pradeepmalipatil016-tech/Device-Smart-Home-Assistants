package com.scrollless.app.domain.personalization

import com.scrollless.app.domain.integration.IntegrationCapability
import com.scrollless.app.domain.integration.IntegrationRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PersonalizationEngineTest {
    @Test fun explicitPreferencesAreImmediateAndDistinguishable() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)
        engine.saveExplicitPreference(PersonalizationKey.WEATHER_LOCATION, "Delhi")
        val preference = engine.preferences().single()
        assertEquals("Delhi", preference.value)
        assertEquals(PreferenceSource.EXPLICIT, preference.source)
        assertEquals(1.0, preference.confidence, 0.0)
    }

    @Test fun repeatedSafeCommandsIncreaseConfidenceAndSensitiveActionsAreIgnored() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)
        repeat(3) { engine.recordCommand("Open settings") }
        engine.recordCommand("Send a message to Alex")
        val pattern = repository.commandPatterns().single()
        assertEquals("device:settings", pattern.pattern)
        assertEquals(3, pattern.count)
        assertTrue(pattern.confidence > 0.5)
    }

    @Test fun behavioralLearningStoresOnlyCoarseSignalsAndNeverExposesCommandHistory() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)

        engine.recordCommand("What's the weather in Bengaluru?")

        assertEquals("information:weather", repository.commandPatterns().single().pattern)
        assertTrue(engine.preferences().isEmpty())
    }

    @Test fun disabledPersonalizationDoesNotLearnOrSuggest() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)
        engine.setEnabled(false)
        engine.saveExplicitPreference(PersonalizationKey.CURRENCY, "INR")
        engine.recordCommand("Open settings")
        val request = IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("amount" to "100", "base" to "USD"))
        assertTrue(engine.preferences().isEmpty())
        assertTrue(repository.commandPatterns().isEmpty())
        assertFalse(engine.applySuggestions(request).request.parameters.containsKey("quote"))
    }

    @Test fun suggestionsNeverOverrideExplicitCurrentRequest() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)
        engine.saveExplicitPreference(PersonalizationKey.CURRENCY, "INR")
        val request = IntegrationRequest(IntegrationCapability.CURRENCY, "convert", mapOf("amount" to "1", "base" to "USD", "quote" to "EUR"))
        assertEquals("EUR", engine.applySuggestions(request).request.parameters["quote"])
    }

    @Test fun deleteAndClearRemoveOnlyLearnedData() {
        val repository = FakeRepository()
        val engine = AdaptivePersonalizationEngine(repository)
        engine.saveExplicitPreference(PersonalizationKey.CURRENCY, "INR")
        repository.savePreference(LearnedPreference(PersonalizationKey.WEATHER_LOCATION, "Delhi", 0.65, PreferenceSource.INFERRED, 1L))
        engine.recordCommand("Open settings")
        assertEquals(2, engine.preferences().size)
        engine.clearAllLearnedData()
        assertEquals("INR", engine.preferences().single().value)
        assertTrue(repository.commandPatterns().isEmpty())
        assertTrue(engine.settings().enabled)
    }

    private class FakeRepository : UserPreferenceRepository {
        private var enabled = true
        private val preferences = mutableMapOf<PersonalizationKey, LearnedPreference>()
        private val commands = mutableMapOf<String, CommandPattern>()
        private val files = mutableMapOf<String, FileAccessReference>()
        override fun settings() = PersonalizationSettings(enabled)
        override fun setEnabled(enabled: Boolean) { this.enabled = enabled }
        override fun preferences() = preferences.values.toList()
        override fun preference(key: PersonalizationKey) = preferences[key]
        override fun savePreference(preference: LearnedPreference) { preferences[preference.key] = preference }
        override fun deletePreference(key: PersonalizationKey) { preferences.remove(key) }
        override fun clearLearnedData() { preferences.entries.removeIf { it.value.source == PreferenceSource.INFERRED }; commands.clear(); files.clear() }
        override fun commandPatterns() = commands.values.toList()
        override fun recordCommand(pattern: CommandPattern) { commands[pattern.pattern] = pattern }
        override fun fileReferences() = files.values.toList()
        override fun recordFileReference(reference: FileAccessReference) { files[reference.reference + reference.category] = reference }
    }
}
