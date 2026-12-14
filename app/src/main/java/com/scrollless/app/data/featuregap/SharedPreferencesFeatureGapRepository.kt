package com.scrollless.app.data.featuregap

import android.content.Context
import com.scrollless.app.domain.featuregap.FeatureGap
import com.scrollless.app.domain.featuregap.FeatureGapCategory
import com.scrollless.app.domain.featuregap.FeatureGapRepository
import com.scrollless.app.domain.featuregap.FeatureGapStatus

class SharedPreferencesFeatureGapRepository(context: Context) : FeatureGapRepository {
    private val preferences = context.applicationContext.getSharedPreferences("scrollless_feature_gaps", Context.MODE_PRIVATE)
    private val idsKey = "ids"

    override fun list(): List<FeatureGap> = preferences.getStringSet(idsKey, emptySet()).orEmpty().mapNotNull(::read)
    override fun save(featureGap: FeatureGap) {
        val editor = preferences.edit()
        val prefix = "gap_${featureGap.id}_"
        editor.putString(prefix + "name", featureGap.featureName)
            .putString(prefix + "category", featureGap.category.name)
            .putString(prefix + "description", featureGap.description)
            .putString(prefix + "missing", featureGap.missingCapability)
            .putString(prefix + "source", featureGap.detectionSource)
            .putInt(prefix + "count", featureGap.requestCount)
            .putLong(prefix + "first", featureGap.firstRequestedAtEpochMs)
            .putLong(prefix + "last", featureGap.lastRequestedAtEpochMs)
            .putString(prefix + "status", featureGap.status.name)
            .putInt(prefix + "priority", featureGap.priority)
            .putBoolean(prefix + "unwanted", featureGap.userMarkedUnwanted)
            .putStringSet(idsKey, preferences.getStringSet(idsKey, emptySet()).orEmpty() + featureGap.id)
            .apply()
    }
    override fun delete(id: String) {
        val editor = preferences.edit()
        val prefix = "gap_${id}_"
        listOf("name", "category", "description", "missing", "source", "count", "first", "last", "status", "priority", "unwanted").forEach { editor.remove(prefix + it) }
        editor.putStringSet(idsKey, preferences.getStringSet(idsKey, emptySet()).orEmpty() - id).apply()
    }
    override fun clear() { preferences.edit().clear().apply() }

    private fun read(id: String): FeatureGap? {
        val prefix = "gap_${id}_"
        val name = preferences.getString(prefix + "name", null) ?: return null
        return runCatching {
            FeatureGap(id, name, FeatureGapCategory.valueOf(preferences.getString(prefix + "category", FeatureGapCategory.OTHER.name)!!), preferences.getString(prefix + "description", "")!!, preferences.getString(prefix + "missing", "")!!, preferences.getString(prefix + "source", "assistant")!!, preferences.getInt(prefix + "count", 1), preferences.getLong(prefix + "first", 0L), preferences.getLong(prefix + "last", 0L), FeatureGapStatus.valueOf(preferences.getString(prefix + "status", FeatureGapStatus.NEW.name)!!), preferences.getInt(prefix + "priority", 0), preferences.getBoolean(prefix + "unwanted", false))
        }.getOrNull()
    }
}
