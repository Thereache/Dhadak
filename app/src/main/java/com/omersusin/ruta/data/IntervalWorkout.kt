package com.omersusin.ruta.data

/**
 * Time-based run/walk-style interval plan: [rounds] repeats of
 * [workSeconds] at run pace followed by [restSeconds] easy recovery.
 *
 * Pure and Android-free. The service owns one [IntervalEngine] per active
 * plan and advances it from the workout's moving clock.
 */
data class IntervalPlan(
    val workSeconds: Int,
    val restSeconds: Int,
    val rounds: Int,
) {
    init {
        require(workSeconds in MIN_SECONDS..MAX_SECONDS) { "workSeconds out of range" }
        require(restSeconds in MIN_SECONDS..MAX_SECONDS) { "restSeconds out of range" }
        require(rounds in MIN_ROUNDS..MAX_ROUNDS) { "rounds out of range" }
    }

    val roundSeconds: Long get() = workSeconds.toLong() + restSeconds.toLong()
    val totalSeconds: Long get() = roundSeconds * rounds.toLong()

    companion object {
        const val MIN_SECONDS = 5
        const val MAX_SECONDS = 3_600
        const val MIN_ROUNDS = 1
        const val MAX_ROUNDS = 99

        val PRESETS: List<IntervalPlan> = listOf(
            IntervalPlan(workSeconds = 60, restSeconds = 60, rounds = 8),
            IntervalPlan(workSeconds = 120, restSeconds = 60, rounds = 6),
            IntervalPlan(workSeconds = 300, restSeconds = 60, rounds = 4),
            IntervalPlan(workSeconds = 30, restSeconds = 30, rounds = 10),
        )

        /** Clamps arbitrary input (for example service extras) into a valid plan. */
        fun custom(workSeconds: Int, restSeconds: Int, rounds: Int): IntervalPlan =
            IntervalPlan(
                workSeconds = workSeconds.coerceIn(MIN_SECONDS, MAX_SECONDS),
                restSeconds = restSeconds.coerceIn(MIN_SECONDS, MAX_SECONDS),
                rounds = rounds.coerceIn(MIN_ROUNDS, MAX_ROUNDS),
            )
    }
}

enum class IntervalPhase { WORK, REST, DONE }

/** Immutable snapshot of an interval plan at a given active elapsed second. */
data class IntervalSnapshot(
    val plan: IntervalPlan,
    val phase: IntervalPhase,
    /** 1-based round in progress (or the final round when done). */
    val round: Int,
    val remainingSeconds: Long,
    val phaseDurationSeconds: Long,
    val elapsedSeconds: Long,
) {
    val totalSeconds: Long get() = plan.totalSeconds
    val isComplete: Boolean get() = phase == IntervalPhase.DONE

    /** Progress through the whole session, 0..1. */
    val overallFraction: Float
        get() = if (totalSeconds <= 0L) {
            1f
        } else {
            (elapsedSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
        }

    /** Progress through the current phase, 0..1. */
    val phaseFraction: Float
        get() = if (phaseDurationSeconds <= 0L) {
            1f
        } else {
            (1f - remainingSeconds.toFloat() / phaseDurationSeconds.toFloat()).coerceIn(0f, 1f)
        }
}

/**
 * Mutable run-time wrapper around an [IntervalPlan]. The engine starts at a
 * moving-clock reading, then derives the current phase from any later
 * moving-clock reading. It therefore survives delayed ticks and process
 * pauses without drifting.
 */
class IntervalEngine(val plan: IntervalPlan) {
    private var startedAtActiveSeconds: Long? = null

    val isStarted: Boolean get() = startedAtActiveSeconds != null

    /** Starts once at [activeSeconds]; repeated calls keep the first origin. */
    fun start(activeSeconds: Long) {
        if (startedAtActiveSeconds == null) {
            startedAtActiveSeconds = activeSeconds.coerceAtLeast(0L)
        }
    }

    /** Current snapshot, or null before [start]. */
    fun snapshotAt(activeSeconds: Long): IntervalSnapshot? {
        val origin = startedAtActiveSeconds ?: return null
        val elapsed = (activeSeconds - origin).coerceAtLeast(0L)
        return plan.snapshotAt(elapsed)
    }
}

/** Pure phase math shared by the engine, service, and tests. */
fun IntervalPlan.snapshotAt(elapsedSeconds: Long): IntervalSnapshot {
    val elapsed = elapsedSeconds.coerceAtLeast(0L)
    val total = totalSeconds
    if (elapsed >= total) {
        return IntervalSnapshot(
            plan = this,
            phase = IntervalPhase.DONE,
            round = rounds,
            remainingSeconds = 0L,
            phaseDurationSeconds = 0L,
            elapsedSeconds = total,
        )
    }
    val cycle = roundSeconds
    val roundIndex = (elapsed / cycle).toInt()
    val offset = elapsed % cycle
    return if (offset < workSeconds) {
        IntervalSnapshot(
            plan = this,
            phase = IntervalPhase.WORK,
            round = roundIndex + 1,
            remainingSeconds = workSeconds - offset,
            phaseDurationSeconds = workSeconds.toLong(),
            elapsedSeconds = elapsed,
        )
    } else {
        IntervalSnapshot(
            plan = this,
            phase = IntervalPhase.REST,
            round = roundIndex + 1,
            remainingSeconds = cycle - offset,
            phaseDurationSeconds = restSeconds.toLong(),
            elapsedSeconds = elapsed,
        )
    }
}
