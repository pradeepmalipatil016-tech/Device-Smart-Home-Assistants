package com.scrollless.app.domain.featuregap

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FeatureGapTest {
    @Test fun detectsGenuineUnsupportedCapability() {
        val result = FeatureGapDetector().detect("Book a train ticket")
        assertNotNull(result)
        assertEquals(FeatureAvailability.UNSUPPORTED, result?.availability)
        assertEquals("Train booking", result?.featureName)
    }

    @Test fun similarWordingIsDeduplicatedAndCounted() {
        val repository = FakeRepository()
        val manager = DefaultFeatureGapManager(repository)
        val detector = FeatureGapDetector()
        manager.record(detector.detect("Book train tickets")!!, 1_000L)
        val second = detector.detect("Can you reserve a train seat?")!!
        val result = manager.record(second, 2_000L)
        assertEquals(1, repository.items.size)
        assertEquals(2, result?.requestCount)
        assertEquals(1_000L, result?.firstRequestedAtEpochMs)
        assertEquals(2_000L, result?.lastRequestedAtEpochMs)
    }

    @Test fun temporaryPermissionAndConfirmationStatesAreNotRecorded() {
        val repository = FakeRepository()
        val manager = DefaultFeatureGapManager(repository)
        val detector = FeatureGapDetector()
        assertEquals(FeatureAvailability.TEMPORARILY_UNAVAILABLE, detector.detect("The service is temporarily unavailable")?.availability)
        assertEquals(FeatureAvailability.NEEDS_PERMISSION, detector.detect("This needs microphone permission")?.availability)
        assertEquals(FeatureAvailability.NEEDS_CONFIRMATION, detector.detect("Please confirm the action")?.availability)
        manager.record(detector.detect("The service is temporarily unavailable")!!, 1L)
        manager.record(detector.detect("This needs microphone permission")!!, 2L)
        manager.record(detector.detect("Please confirm the action")!!, 3L)
        assertTrue(repository.items.isEmpty())
    }

    @Test fun partialCapabilityIsTrackedButSensitiveRequestsAreExcluded() {
        val detector = FeatureGapDetector()
        val partial = detector.detect("Send email to the team")
        assertEquals(FeatureAvailability.PARTIALLY_SUPPORTED, partial?.availability)
        assertNull(detector.detect("Pay my credit card bill"))
    }

    @Test fun deletionClearAndUnwantedFlagStayLocal() {
        val repository = FakeRepository()
        val manager = DefaultFeatureGapManager(repository)
        val gap = manager.record(FeatureGapDetector().detect("Summarise a YouTube video")!!, 1_000L)!!
        manager.markUnwanted(gap.id)
        assertTrue(manager.list().single().userMarkedUnwanted)
        manager.delete(gap.id)
        assertTrue(manager.list().isEmpty())
        manager.record(FeatureGapDetector().detect("Book a train ticket")!!, 2_000L)
        manager.clear()
        assertTrue(manager.list().isEmpty())
    }

    @Test fun prioritisationIsDeterministicAndUnsupportedGetsHigherWeight() {
        val repository = FakeRepository()
        val manager = DefaultFeatureGapManager(repository)
        val detector = FeatureGapDetector()
        val unsupported = manager.record(detector.detect("Book a train ticket")!!, 10_000L)!!
        val partial = manager.record(detector.detect("Send email")!!, 10_000L)!!
        assertTrue(unsupported.priority > partial.priority)
        assertEquals(manager.list().first().id, unsupported.id)
    }

    private class FakeRepository : FeatureGapRepository {
        val items = mutableListOf<FeatureGap>()
        override fun list(): List<FeatureGap> = items.toList()
        override fun save(featureGap: FeatureGap) { items.removeAll { it.id == featureGap.id }; items += featureGap }
        override fun delete(id: String) { items.removeAll { it.id == id } }
        override fun clear() { items.clear() }
    }
}
