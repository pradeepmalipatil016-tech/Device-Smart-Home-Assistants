package com.scrollless.app.domain.featuregap

import java.util.Locale

enum class FeatureGapCategory(val label: String) {
    TRAVEL("Travel"),
    PRODUCTIVITY("Productivity"),
    COMMUNICATION("Communication"),
    HOME_AND_DEVICE("Home & device"),
    OTHER("Other")
}

enum class FeatureGapStatus { NEW, UNDER_REVIEW, PLANNED, IMPLEMENTED, REJECTED }

enum class FeatureAvailability { SUPPORTED, PARTIALLY_SUPPORTED, UNSUPPORTED, TEMPORARILY_UNAVAILABLE, NEEDS_PERMISSION, NEEDS_CONFIRMATION }

data class FeatureGapDetection(
    val availability: FeatureAvailability,
    val featureName: String,
    val category: FeatureGapCategory,
    val description: String,
    val missingCapability: String,
    val detectionSource: String = "assistant"
)

data class FeatureGap(
    val id: String,
    val featureName: String,
    val category: FeatureGapCategory,
    val description: String,
    val missingCapability: String,
    val detectionSource: String,
    val requestCount: Int,
    val firstRequestedAtEpochMs: Long,
    val lastRequestedAtEpochMs: Long,
    val status: FeatureGapStatus = FeatureGapStatus.NEW,
    val priority: Int = 0,
    val userMarkedUnwanted: Boolean = false
)

interface FeatureGapRepository {
    fun list(): List<FeatureGap>
    fun save(featureGap: FeatureGap)
    fun delete(id: String)
    fun clear()
}

interface FeatureGapManager {
    fun record(detection: FeatureGapDetection, nowMs: Long = System.currentTimeMillis()): FeatureGap?
    fun list(): List<FeatureGap>
    fun delete(id: String)
    fun clear()
    fun markUnwanted(id: String)
}

class FeatureGapDeduplicator {
    fun idFor(detection: FeatureGapDetection): String = normalize("${detection.category.name}:${detection.featureName}")

    fun findEquivalent(existing: List<FeatureGap>, detection: FeatureGapDetection): FeatureGap? {
        val id = idFor(detection)
        return existing.firstOrNull { it.id == id || (it.category == detection.category && normalize(it.featureName) == normalize(detection.featureName)) }
    }

    private fun normalize(value: String): String = value.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "-").trim('-')
}

class DefaultFeatureGapManager(
    private val repository: FeatureGapRepository,
    private val deduplicator: FeatureGapDeduplicator = FeatureGapDeduplicator()
) : FeatureGapManager {
    override fun record(detection: FeatureGapDetection, nowMs: Long): FeatureGap? {
        if (detection.availability != FeatureAvailability.UNSUPPORTED && detection.availability != FeatureAvailability.PARTIALLY_SUPPORTED) return null
        val existing = repository.list()
        val match = deduplicator.findEquivalent(existing, detection)
        val first = match?.firstRequestedAtEpochMs ?: nowMs
        val count = (match?.requestCount ?: 0) + 1
        val gap = FeatureGap(
            id = match?.id ?: deduplicator.idFor(detection),
            featureName = match?.featureName ?: detection.featureName,
            category = match?.category ?: detection.category,
            description = match?.description ?: detection.description,
            missingCapability = match?.missingCapability ?: detection.missingCapability,
            detectionSource = match?.detectionSource ?: detection.detectionSource,
            requestCount = count,
            firstRequestedAtEpochMs = first,
            lastRequestedAtEpochMs = nowMs,
            status = match?.status ?: FeatureGapStatus.NEW,
            priority = priority(count, nowMs, first, detection.availability == FeatureAvailability.UNSUPPORTED),
            userMarkedUnwanted = match?.userMarkedUnwanted ?: false
        )
        repository.save(gap)
        return gap
    }

    override fun list(): List<FeatureGap> = repository.list().sortedWith(compareByDescending<FeatureGap> { it.priority }.thenByDescending { it.lastRequestedAtEpochMs })
    override fun delete(id: String) = repository.delete(id)
    override fun clear() = repository.clear()
    override fun markUnwanted(id: String) { repository.list().firstOrNull { it.id == id }?.let { repository.save(it.copy(userMarkedUnwanted = true)) } }

    private fun priority(count: Int, now: Long, first: Long, unsupported: Boolean): Int {
        val ageDays = ((now - first).coerceAtLeast(0L) / 86_400_000L).toInt()
        val recency = (30 - ageDays.coerceAtMost(30))
        return (count * 20 + recency + if (unsupported) 20 else 10).coerceAtMost(100)
    }
}

class FeatureGapDetector {
    fun detect(text: String): FeatureGapDetection? {
        val value = text.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
        if (value.isBlank()) return null
        if (SENSITIVE_TERMS.any { value.contains(it) }) return null
        if (value.contains("permission")) return FeatureGapDetection(FeatureAvailability.NEEDS_PERMISSION, "", FeatureGapCategory.OTHER, "", "")
        if (value.contains("confirm")) return FeatureGapDetection(FeatureAvailability.NEEDS_CONFIRMATION, "", FeatureGapCategory.OTHER, "", "")
        if (value.contains("temporarily") || value.contains("network error") || value.contains("service is down")) return FeatureGapDetection(FeatureAvailability.TEMPORARILY_UNAVAILABLE, "", FeatureGapCategory.OTHER, "", "")
        return when {
            value.contains("train ticket") || value.contains("train tickets") || value.contains("railway ticket") || value.contains("book a train") || value.contains("reserve a train") -> unsupported("Train booking", FeatureGapCategory.TRAVEL, "Book or reserve a train ticket", "Train ticket booking")
            value.contains("youtube") && (value.contains("summar") || value.contains("transcrib") || value.contains("digest")) -> unsupported("YouTube video summarisation", FeatureGapCategory.PRODUCTIVITY, "Summarise the contents of a YouTube video", "YouTube transcript retrieval and summarisation")
            (value.contains("automatically reply") || value.contains("auto-reply")) && value.contains("email") -> unsupported("Email automation", FeatureGapCategory.PRODUCTIVITY, "Automatically reply to emails", "Email account access and automatic reply execution")
            (value.contains("send email") || value.contains("email someone") || value.contains("reply to email")) -> partial("Email messaging", FeatureGapCategory.COMMUNICATION, "Prepare and send an email", "Email composition and sending")
            value.contains("smart home") || value.contains("control my lights") || value.contains("control my thermostat") -> unsupported("Smart-home control", FeatureGapCategory.HOME_AND_DEVICE, "Control connected home devices", "Smart-home device integration")
            else -> null
        }
    }

    private fun unsupported(name: String, category: FeatureGapCategory, description: String, missing: String) = FeatureGapDetection(FeatureAvailability.UNSUPPORTED, name, category, description, missing)
    private fun partial(name: String, category: FeatureGapCategory, description: String, missing: String) = FeatureGapDetection(FeatureAvailability.PARTIALLY_SUPPORTED, name, category, description, missing)

    companion object {
        private val SENSITIVE_TERMS = setOf("password", "passcode", "token", "credit card", "card number", "payment", "otp", "one-time code", "social security")
    }
}
