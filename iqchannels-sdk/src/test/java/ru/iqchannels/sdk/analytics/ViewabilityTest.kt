package ru.iqchannels.sdk.analytics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewabilityTrackerTest {
    @Test
    fun thresholdReachedByTickEmitsReadWithDurationTest() {
        var clock = 10_000L
        val tracker = ViewabilityTracker(thresholdMs = 1500, now = { clock })
        val reads = mutableListOf<Pair<Long, Int>>()
        tracker.onRead = { id, duration -> reads.add(id to duration) }

        tracker.show(id = 5)
        clock += 1000
        tracker.tick()
        assertTrue(reads.isEmpty())

        clock += 600
        tracker.tick()

        assertEquals(listOf(5L to 1600), reads)
    }

    @Test
    fun hideBeforeThresholdEmitsSkipOnceTest() {
        var clock = 0L
        val tracker = ViewabilityTracker(thresholdMs = 1500, now = { clock })
        val skips = mutableListOf<Pair<Long, AnalyticsSkipReason>>()
        tracker.onSkipped = { id, reason -> skips.add(id to reason) }

        tracker.show(id = 5)
        clock += 700
        tracker.hide(id = 5, reason = AnalyticsSkipReason.SCROLLED_PAST)
        tracker.hide(id = 5, reason = AnalyticsSkipReason.LEFT_CHANNEL)

        assertEquals(1, skips.size)
        assertEquals(AnalyticsSkipReason.SCROLLED_PAST, skips.first().second)
    }

    @Test
    fun reViewAfterSkipCanStillReadTest() {
        var clock = 0L
        val tracker = ViewabilityTracker(thresholdMs = 1000, now = { clock })
        val reads = mutableListOf<Long>()
        val skips = mutableListOf<Long>()
        tracker.onRead = { id, _ -> reads.add(id) }
        tracker.onSkipped = { id, _ -> skips.add(id) }

        tracker.show(id = 5)
        clock += 100
        tracker.hide(id = 5, reason = AnalyticsSkipReason.SCROLLED_PAST)

        tracker.show(id = 5)
        clock += 1200
        tracker.tick()

        assertEquals(listOf(5L), skips)
        assertEquals(listOf(5L), reads)
    }

    @Test
    fun readAndSkipAreMutuallyExclusiveTest() {
        var clock = 0L
        val tracker = ViewabilityTracker(thresholdMs = 500, now = { clock })
        val reads = mutableListOf<Long>()
        val skips = mutableListOf<Long>()
        tracker.onRead = { id, _ -> reads.add(id) }
        tracker.onSkipped = { id, _ -> skips.add(id) }

        tracker.show(id = 5)
        clock += 600
        tracker.tick()
        tracker.hide(id = 5, reason = AnalyticsSkipReason.LEFT_CHANNEL)
        tracker.show(id = 5)
        tracker.hide(id = 5, reason = AnalyticsSkipReason.SCROLLED_PAST)

        assertEquals(listOf(5L), reads)
        assertTrue(skips.isEmpty())
    }

    @Test
    fun flushSkipsVisibleWithReasonTest() {
        var clock = 0L
        val tracker = ViewabilityTracker(thresholdMs = 5000, now = { clock })
        val skips = mutableListOf<Pair<Long, AnalyticsSkipReason>>()
        tracker.onSkipped = { id, reason -> skips.add(id to reason) }

        tracker.show(id = 1)
        tracker.show(id = 2)
        clock += 100
        tracker.flush(reason = AnalyticsSkipReason.APP_BACKGROUND)

        assertEquals(setOf(1L, 2L), skips.map { it.first }.toSet())
        assertTrue(skips.all { it.second == AnalyticsSkipReason.APP_BACKGROUND })
    }

    @Test
    fun repeatedShowDoesNotResetTimerTest() {
        var clock = 0L
        val tracker = ViewabilityTracker(thresholdMs = 1000, now = { clock })
        val reads = mutableListOf<Pair<Long, Int>>()
        tracker.onRead = { id, duration -> reads.add(id to duration) }

        tracker.show(id = 5)
        clock += 800
        tracker.show(id = 5)
        clock += 300
        tracker.tick()

        assertEquals(listOf(5L to 1100), reads)
    }
}

class VisibilityGateTest {
    @Test
    fun updateShowsNewlyVisibleAndHidesGoneTest() {
        val gate = VisibilityGate()

        val first = gate.update(currentlyVisible = setOf(1L, 2L))
        assertEquals(setOf(1L, 2L), first.shown)
        assertTrue(first.hidden.isEmpty())

        val second = gate.update(currentlyVisible = setOf(2L, 3L))
        assertEquals(setOf(3L), second.shown)
        assertEquals(setOf(1L), second.hidden)
    }

    @Test
    fun emptyReportsHideAllTest() {
        val gate = VisibilityGate()
        gate.update(currentlyVisible = setOf(1L, 2L))

        val update = gate.update(currentlyVisible = emptySet())

        assertEquals(setOf(1L, 2L), update.hidden)
        assertTrue(gate.visibleIds.isEmpty())
    }

    @Test
    fun resetReShowsStillVisibleOffersTest() {
        val gate = VisibilityGate()
        gate.update(currentlyVisible = setOf(1L, 2L))

        gate.reset()
        assertTrue(gate.visibleIds.isEmpty())

        val reupdate = gate.update(currentlyVisible = setOf(1L, 2L))
        assertEquals(setOf(1L, 2L), reupdate.shown)
    }

    @Test
    fun unchangedVisibleSetReportsNothingTest() {
        val gate = VisibilityGate()
        gate.update(currentlyVisible = setOf(1L))

        val update = gate.update(currentlyVisible = setOf(1L))

        assertTrue(update.shown.isEmpty())
        assertTrue(update.hidden.isEmpty())
    }
}

class TrackerLifecycleTest {
    @Test
    fun sameContextTwiceDoesNotRecreateTrackerTest() {
        val lifecycle = TrackerLifecycle()

        val first = lifecycle.refresh(channel = "a", thresholdMs = 1500)
        val second = lifecycle.refresh(channel = "a", thresholdMs = 1500)

        assertTrue(first is TrackerLifecycle.RefreshOutcome.Recreated)
        assertTrue(second is TrackerLifecycle.RefreshOutcome.Unchanged)
        assertEquals(
            (first as TrackerLifecycle.RefreshOutcome.Recreated).tracker,
            (second as TrackerLifecycle.RefreshOutcome.Unchanged).tracker,
        )
    }

    @Test
    fun channelChangeRecreatesTrackerWithNewThresholdTest() {
        val lifecycle = TrackerLifecycle()
        lifecycle.refresh(channel = "a", thresholdMs = 1500)

        val outcome = lifecycle.refresh(channel = "b", thresholdMs = 700)

        assertTrue(outcome is TrackerLifecycle.RefreshOutcome.Recreated)
        assertEquals("b", lifecycle.channel)
        assertEquals(700, (outcome as TrackerLifecycle.RefreshOutcome.Recreated).tracker.thresholdMs)
    }

    @Test
    fun nullContextKeepsCurrentStateTest() {
        val lifecycle = TrackerLifecycle()
        lifecycle.refresh(channel = "a", thresholdMs = 1500)

        val outcome = lifecycle.refresh(channel = null, thresholdMs = 0)

        assertFalse(outcome is TrackerLifecycle.RefreshOutcome.Recreated)
        assertEquals("a", lifecycle.channel)
    }
}
