package ru.iqchannels.sdk.analytics

class ViewabilityTracker(
    val thresholdMs: Int,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    var onRead: ((id: Long, visibleDurationMs: Int) -> Unit)? = null
    var onSkipped: ((id: Long, reason: AnalyticsSkipReason) -> Unit)? = null

    private val visibleSince = mutableMapOf<Long, Long>()
    private val read = mutableSetOf<Long>()
    private val skipped = mutableSetOf<Long>()

    fun show(id: Long) {
        if (id in read || visibleSince.containsKey(id)) {
            return
        }
        visibleSince[id] = now()
    }

    fun hide(
        id: Long,
        reason: AnalyticsSkipReason,
    ) {
        val since = visibleSince.remove(id) ?: return

        val duration = (now() - since).toInt()
        if (duration >= thresholdMs) {
            markRead(id, durationMs = duration)
        } else {
            emitSkipped(id, reason)
        }
    }

    fun tick() {
        val current = now()
        for ((id, since) in visibleSince.toList()) {
            val duration = (current - since).toInt()
            if (duration >= thresholdMs) {
                visibleSince.remove(id)
                markRead(id, durationMs = duration)
            }
        }
    }

    fun flush(reason: AnalyticsSkipReason) {
        for (id in visibleSince.keys.toList()) {
            hide(id, reason)
        }
    }

    private fun markRead(
        id: Long,
        durationMs: Int,
    ) {
        if (id in read) {
            return
        }
        read.add(id)
        onRead?.invoke(id, durationMs)
    }

    private fun emitSkipped(
        id: Long,
        reason: AnalyticsSkipReason,
    ) {
        if (id in read || id in skipped) {
            return
        }
        skipped.add(id)
        onSkipped?.invoke(id, reason)
    }
}

class VisibilityGate {
    var visibleIds: Set<Long> = emptySet()
        private set

    fun update(currentlyVisible: Set<Long>): Diff {
        val shown = currentlyVisible - visibleIds
        val hidden = visibleIds - currentlyVisible
        visibleIds = currentlyVisible
        return Diff(shown, hidden)
    }

    fun reset() {
        visibleIds = emptySet()
    }

    data class Diff(val shown: Set<Long>, val hidden: Set<Long>)
}

class TrackerLifecycle {
    sealed class RefreshOutcome {
        object None : RefreshOutcome()

        data class Unchanged(val tracker: ViewabilityTracker) : RefreshOutcome()

        data class Recreated(val tracker: ViewabilityTracker) : RefreshOutcome()
    }

    var tracker: ViewabilityTracker? = null
        private set

    var channel: String? = null
        private set

    fun refresh(
        channel: String?,
        thresholdMs: Int,
    ): RefreshOutcome {
        val target = channel ?: return RefreshOutcome.None
        val existing = tracker?.takeIf { this.channel == target }
        return if (existing != null) {
            RefreshOutcome.Unchanged(existing)
        } else {
            recreate(target, thresholdMs)
        }
    }

    private fun recreate(
        channel: String,
        thresholdMs: Int,
    ): RefreshOutcome.Recreated {
        val newTracker = ViewabilityTracker(thresholdMs)
        tracker = newTracker
        this.channel = channel
        return RefreshOutcome.Recreated(newTracker)
    }
}
