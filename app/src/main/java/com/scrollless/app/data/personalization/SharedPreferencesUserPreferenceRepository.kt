package com.scrollless.app.data.personalization

import android.content.Context
import com.scrollless.app.domain.personalization.CommandPattern
import com.scrollless.app.domain.personalization.FileAccessReference
import com.scrollless.app.domain.personalization.LearnedPreference
import com.scrollless.app.domain.personalization.PersonalizationKey
import com.scrollless.app.domain.personalization.PersonalizationSettings
import com.scrollless.app.domain.personalization.PreferenceSource
import com.scrollless.app.domain.personalization.UserPreferenceRepository

class SharedPreferencesUserPreferenceRepository(context: Context) : UserPreferenceRepository {
    private val preferences = context.applicationContext.getSharedPreferences("scrollless_personalization", Context.MODE_PRIVATE)
    private val preferencePrefix = "preference_"
    private val commandPrefix = "command_"
    private val filePrefix = "file_"

    override fun settings() = PersonalizationSettings(preferences.getBoolean("enabled", true))
    override fun setEnabled(enabled: Boolean) { preferences.edit().putBoolean("enabled", enabled).apply() }

    override fun preferences(): List<LearnedPreference> = PersonalizationKey.entries.mapNotNull(::preference)
    override fun preference(key: PersonalizationKey): LearnedPreference? {
        val value = preferences.getString(preferencePrefix + key.storageKey, null) ?: return null
        return LearnedPreference(
            key, value,
            preferences.getFloat(preferencePrefix + key.storageKey + "_confidence", 0f).toDouble(),
            runCatching { PreferenceSource.valueOf(preferences.getString(preferencePrefix + key.storageKey + "_source", PreferenceSource.INFERRED.name)!!) }.getOrDefault(PreferenceSource.INFERRED),
            preferences.getLong(preferencePrefix + key.storageKey + "_updated", 0L)
        )
    }
    override fun savePreference(preference: LearnedPreference) {
        preferences.edit()
            .putString(preferencePrefix + preference.key.storageKey, preference.value)
            .putFloat(preferencePrefix + preference.key.storageKey + "_confidence", preference.confidence.toFloat())
            .putString(preferencePrefix + preference.key.storageKey + "_source", preference.source.name)
            .putLong(preferencePrefix + preference.key.storageKey + "_updated", preference.updatedAtEpochMs).apply()
    }
    override fun deletePreference(key: PersonalizationKey) { preferences.edit().remove(preferencePrefix + key.storageKey).remove(preferencePrefix + key.storageKey + "_confidence").remove(preferencePrefix + key.storageKey + "_source").remove(preferencePrefix + key.storageKey + "_updated").apply() }
    override fun clearLearnedData() {
        val editor = preferences.edit()
        preferences.all.keys.filter { it.startsWith(commandPrefix) || it.startsWith(filePrefix) }.forEach(editor::remove)
        PersonalizationKey.entries.filter { preference(it)?.source != PreferenceSource.EXPLICIT }.forEach { key ->
            editor.remove(preferencePrefix + key.storageKey)
            editor.remove(preferencePrefix + key.storageKey + "_confidence")
            editor.remove(preferencePrefix + key.storageKey + "_source")
            editor.remove(preferencePrefix + key.storageKey + "_updated")
        }
        editor.apply()
    }

    override fun commandPatterns(): List<CommandPattern> = preferences.all.keys.filter { it.startsWith(commandPrefix) }.mapNotNull { key ->
        val pattern = key.removePrefix(commandPrefix)
        CommandPattern(pattern, preferences.getInt(key + "_count", 0), preferences.getFloat(key + "_confidence", 0f).toDouble(), preferences.getLong(key + "_updated", 0L))
    }
    override fun recordCommand(pattern: CommandPattern) { val key = commandPrefix + pattern.pattern; preferences.edit().putInt(key + "_count", pattern.count).putFloat(key + "_confidence", pattern.confidence.toFloat()).putLong(key + "_updated", pattern.updatedAtEpochMs).apply() }
    override fun fileReferences(): List<FileAccessReference> = preferences.all.keys.filter { it.startsWith(filePrefix) }.mapNotNull { key ->
        val raw = key.removePrefix(filePrefix).split("|", limit = 2)
        if (raw.size != 2) null else FileAccessReference(raw[0], raw[1], preferences.getInt(key + "_count", 0), preferences.getLong(key + "_updated", 0L))
    }
    override fun recordFileReference(reference: FileAccessReference) { val key = filePrefix + reference.reference + "|" + reference.category; preferences.edit().putInt(key + "_count", reference.count).putLong(key + "_updated", reference.updatedAtEpochMs).apply() }
}
