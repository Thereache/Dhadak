package com.omersusin.ruta.data

/**
 * Local achievements ("badges") and the freeze-aware streak: the whole
 * gamification core is pure functions over stored totals, no server, no
 * account, nothing leaves the phone. Badge families follow the proven
 * pedometer pattern (single day, streak, rolling week, lifetime totals
 * and recorded walks), expressed in Ruta's own words and thresholds.
 *
 * Backward compatibility: every pre-existing badge id stays stable, and
 * [Inputs] keeps its original nine fields first. All new fields have
 * defaults, so older call sites that pass only the scalar aggregates
 * (for example StatsRepository before its Pass 4 wiring) keep working:
 * every new aggregate falls back to the matching scalar field. New
 * call sites should additionally pass [Inputs.dailyStepsByDay],
 * [Inputs.goalSteps], [Inputs.restDays] and [Inputs.walks]; with those,
 * the rolling week, consistency and walk duration badges light up.
 */
object Achievements {

    const val MAX_EARNED_FREEZES: Int = 3

    enum class BadgeIcon { STEP, WALK, DISTANCE, DAY, STREAK, ROUTE, BREAK, CAMERA, MOON }

    /** Shelf grouping, for the Pass 4 badge UI filtering and sections. */
    enum class BadgeFamily { DAILY_STEPS, STREAK, WEEKLY, LIFETIME, WALK, LIFESTYLE }

    /** Which aggregate a badge definition measures. */
    enum class Metric {
        TOTAL_STEPS,
        BEST_DAY_STEPS,
        BEST_STREAK_DAYS,
        ROLLING_WINDOW_STEPS,
        GOAL_DAYS_IN_WINDOW,
        LIFETIME_DISTANCE_METERS,
        WORKOUT_COUNT,
        LONGEST_WALK_METERS,
        LONGEST_WALK_SECONDS,
        BREAK_COUNT,
        PHOTO_MARKER_COUNT,
        NIGHT_WALK_FLAG,
    }

    data class Badge(
        val id: String,
        val title: String,
        val subtitle: String,
        val icon: BadgeIcon,
        /** Short glyph drawn inside the badge circle. */
        val glyph: String,
        val tintHex: Long,
        val family: BadgeFamily = BadgeFamily.LIFESTYLE,
    )

    /**
     * One finished GPS walk, reduced to the two numbers badges need.
     * [durationSeconds] is moving time, mirroring WorkoutEntity where
     * auto-pause is on (wall time minus pauses otherwise).
     */
    data class WalkSummary(
        val distanceMeters: Double,
        val durationSeconds: Long,
    )

    /**
     * Inputs evaluated from Room aggregates (see StatsRepository).
     *
     * The first nine fields are the original scalar shape and are still
     * honoured on their own. The remaining fields unlock the richer
     * families and all default to empty or neutral values:
     * [dailyStepsByDay] feeds the rolling 7 day total, the 5 of 7 days
     * consistency badge and the computed best streak; [walks] feeds the
     * walk count, distance and duration tiers; [lifetimeDistanceMeters]
     * overrides the derived lifetime distance when the caller already
     * owns one (null means derive, see [lifetimeDistanceMeters]).
     */
    data class Inputs(
        val totalSteps: Long,
        val totalDistanceKm: Double,
        val bestDaySteps: Long,
        val workoutCount: Int,
        val longestWorkoutMeters: Double,
        val streakDays: Int,
        val breakCount: Int,
        val photoMarkerCount: Int,
        val hasNightWalk: Boolean,
        val dailyStepsByDay: Map<Long, Long> = emptyMap(),
        /** Daily goal in steps, same unit as the settings goal. */
        val goalSteps: Int = 10_000,
        /** Best goal streak ever, if the caller tracks it separately. */
        val bestStreakDays: Int = 0,
        /** Stride length in metres for the step based lifetime distance. */
        val strideMeters: Float = 0.74f,
        /** Explicit lifetime distance in metres, or null to derive it. */
        val lifetimeDistanceMeters: Double? = null,
        /** Every finished walk, oldest or newest first does not matter. */
        val walks: List<WalkSummary> = emptyList(),
        /** Longest finished walk duration in seconds (moving time). */
        val longestWorkoutSeconds: Long = 0L,
        /** Declared rest epoch days, bridged by the best streak logic. */
        val restDays: Set<Long> = emptySet(),
    )

    /**
     * Machine readable side of a badge: stable id, shelf family, the
     * [target] in the same unit as [AchievementProgress.current]
     * (steps for step badges, days for streaks, metres for distance
     * badges, seconds for duration badges) and a short English [unit]
     * label for Pass 4 progress text.
     */
    data class BadgeDefinition(
        val id: String,
        val family: BadgeFamily,
        val target: Double,
        val unit: String,
        val metric: Metric,
    )

    /**
     * Progress of one badge against one [Inputs] snapshot. [fraction]
     * is clamped to 0..1 (same rule as StepProgress) and every current
     * value is a lifetime maximum, so a fraction never goes backwards
     * as history grows. Empty history yields current 0 and fraction 0.
     */
    data class AchievementProgress(
        val id: String,
        val unlocked: Boolean,
        val current: Double,
        val target: Double,
        val fraction: Float,
    )

    private data class CatalogEntry(val badge: Badge, val definition: BadgeDefinition)

    // One entry per badge: the display badge and its definition travel
    // together so the two lists can never drift apart. Existing ids,
    // titles and thresholds are unchanged; new tiers slot in between.
    // StatsScreen renders localized titles and subtitles from string
    // resources keyed by badge id; add those strings with any new badge.
    private val catalog: List<CatalogEntry> = listOf(
        CatalogEntry(
            Badge("first_steps", "First Steps", "Your first step was saved", BadgeIcon.STEP, "1", 0xFFE8502F, BadgeFamily.LIFETIME),
            BadgeDefinition("first_steps", BadgeFamily.LIFETIME, 1.0, "steps", Metric.TOTAL_STEPS),
        ),
        CatalogEntry(
            Badge("day_10k", "10K Day", "10,000 steps in a day", BadgeIcon.DAY, "10K", 0xFFE8502F, BadgeFamily.DAILY_STEPS),
            BadgeDefinition("day_10k", BadgeFamily.DAILY_STEPS, 10_000.0, "steps", Metric.BEST_DAY_STEPS),
        ),
        CatalogEntry(
            Badge("day_15k", "15K Day", "15,000 steps in a day", BadgeIcon.DAY, "15K", 0xFF0E7C66, BadgeFamily.DAILY_STEPS),
            BadgeDefinition("day_15k", BadgeFamily.DAILY_STEPS, 15_000.0, "steps", Metric.BEST_DAY_STEPS),
        ),
        CatalogEntry(
            Badge("day_20k", "20K Day", "20,000 steps in a day", BadgeIcon.DAY, "20K", 0xFFE9A13B, BadgeFamily.DAILY_STEPS),
            BadgeDefinition("day_20k", BadgeFamily.DAILY_STEPS, 20_000.0, "steps", Metric.BEST_DAY_STEPS),
        ),
        CatalogEntry(
            Badge("day_30k", "Ultra Day", "30,000 steps in a day", BadgeIcon.DAY, "30K", 0xFF7C3AED, BadgeFamily.DAILY_STEPS),
            BadgeDefinition("day_30k", BadgeFamily.DAILY_STEPS, 30_000.0, "steps", Metric.BEST_DAY_STEPS),
        ),
        CatalogEntry(
            Badge("day_50k", "50K Day", "50,000 steps in a day", BadgeIcon.DAY, "50K", 0xFFE8502F, BadgeFamily.DAILY_STEPS),
            BadgeDefinition("day_50k", BadgeFamily.DAILY_STEPS, 50_000.0, "steps", Metric.BEST_DAY_STEPS),
        ),
        CatalogEntry(
            Badge("streak_3", "3 Day Streak", "You reached your goal 3 days in a row", BadgeIcon.STREAK, "3", 0xFFE8502F, BadgeFamily.STREAK),
            BadgeDefinition("streak_3", BadgeFamily.STREAK, 3.0, "days", Metric.BEST_STREAK_DAYS),
        ),
        CatalogEntry(
            Badge("streak_7", "7 Day Streak", "You reached your goal 7 days in a row", BadgeIcon.STREAK, "7", 0xFFE8502F, BadgeFamily.STREAK),
            BadgeDefinition("streak_7", BadgeFamily.STREAK, 7.0, "days", Metric.BEST_STREAK_DAYS),
        ),
        CatalogEntry(
            Badge("streak_14", "14 Day Streak", "You reached your goal 14 days in a row", BadgeIcon.STREAK, "14", 0xFF0E7C66, BadgeFamily.STREAK),
            BadgeDefinition("streak_14", BadgeFamily.STREAK, 14.0, "days", Metric.BEST_STREAK_DAYS),
        ),
        CatalogEntry(
            Badge("streak_30", "30 Day Streak", "You reached your goal 30 days in a row", BadgeIcon.STREAK, "30", 0xFF2456C8, BadgeFamily.STREAK),
            BadgeDefinition("streak_30", BadgeFamily.STREAK, 30.0, "days", Metric.BEST_STREAK_DAYS),
        ),
        CatalogEntry(
            Badge("streak_100", "100 Day Streak", "You reached your goal 100 days in a row", BadgeIcon.STREAK, "100", 0xFF7C3AED, BadgeFamily.STREAK),
            BadgeDefinition("streak_100", BadgeFamily.STREAK, 100.0, "days", Metric.BEST_STREAK_DAYS),
        ),
        CatalogEntry(
            Badge("week_70k", "70K Week", "70,000 steps in 7 days", BadgeIcon.DAY, "70K", 0xFFE9A13B, BadgeFamily.WEEKLY),
            BadgeDefinition("week_70k", BadgeFamily.WEEKLY, 70_000.0, "steps", Metric.ROLLING_WINDOW_STEPS),
        ),
        CatalogEntry(
            Badge("goal_5_in_7", "5 Days a Week", "You reached your goal 5 of 7 days", BadgeIcon.STREAK, "5/7", 0xFF2FA84F, BadgeFamily.WEEKLY),
            BadgeDefinition("goal_5_in_7", BadgeFamily.WEEKLY, 5.0, "days", Metric.GOAL_DAYS_IN_WINDOW),
        ),
        CatalogEntry(
            Badge("steps_1m", "1 Million Steps", "You reached 1,000,000 total steps", BadgeIcon.STEP, "1M", 0xFF2456C8, BadgeFamily.LIFETIME),
            BadgeDefinition("steps_1m", BadgeFamily.LIFETIME, 1_000_000.0, "steps", Metric.TOTAL_STEPS),
        ),
        CatalogEntry(
            Badge("km_10", "10 Kilometers", "You covered 10 km in total", BadgeIcon.DISTANCE, "10", 0xFFE9A13B, BadgeFamily.LIFETIME),
            BadgeDefinition("km_10", BadgeFamily.LIFETIME, 10_000.0, "meters", Metric.LIFETIME_DISTANCE_METERS),
        ),
        CatalogEntry(
            Badge("km_42_2", "Marathon Distance", "You covered 42.2 km in total", BadgeIcon.DISTANCE, "42.2", 0xFFE8502F, BadgeFamily.LIFETIME),
            BadgeDefinition("km_42_2", BadgeFamily.LIFETIME, 42_200.0, "meters", Metric.LIFETIME_DISTANCE_METERS),
        ),
        CatalogEntry(
            Badge("km_100", "100 Kilometers", "You covered 100 km in total", BadgeIcon.ROUTE, "100", 0xFF2456C8, BadgeFamily.LIFETIME),
            BadgeDefinition("km_100", BadgeFamily.LIFETIME, 100_000.0, "meters", Metric.LIFETIME_DISTANCE_METERS),
        ),
        CatalogEntry(
            Badge("km_500", "500 Kilometers", "You covered 500 km in total", BadgeIcon.ROUTE, "500", 0xFF7C3AED, BadgeFamily.LIFETIME),
            BadgeDefinition("km_500", BadgeFamily.LIFETIME, 500_000.0, "meters", Metric.LIFETIME_DISTANCE_METERS),
        ),
        CatalogEntry(
            Badge("first_walk", "First Run", "Your first GPS run is done", BadgeIcon.WALK, "1", 0xFF2FA84F, BadgeFamily.WALK),
            BadgeDefinition("first_walk", BadgeFamily.WALK, 1.0, "runs", Metric.WORKOUT_COUNT),
        ),
        CatalogEntry(
            Badge("walks_10", "10 Runs", "You recorded 10 GPS runs", BadgeIcon.WALK, "10", 0xFF2FA84F, BadgeFamily.WALK),
            BadgeDefinition("walks_10", BadgeFamily.WALK, 10.0, "runs", Metric.WORKOUT_COUNT),
        ),
        CatalogEntry(
            Badge("walks_50", "50 Runs", "You recorded 50 GPS runs", BadgeIcon.WALK, "50", 0xFF0E7C66, BadgeFamily.WALK),
            BadgeDefinition("walks_50", BadgeFamily.WALK, 50.0, "runs", Metric.WORKOUT_COUNT),
        ),
        CatalogEntry(
            Badge("walks_100", "100 Runs", "You recorded 100 GPS runs", BadgeIcon.WALK, "100", 0xFF2456C8, BadgeFamily.WALK),
            BadgeDefinition("walks_100", BadgeFamily.WALK, 100.0, "runs", Metric.WORKOUT_COUNT),
        ),
        CatalogEntry(
            Badge("walk_5km", "5K Run", "You ran 5 km in one go", BadgeIcon.ROUTE, "5K", 0xFF2FA84F, BadgeFamily.WALK),
            BadgeDefinition("walk_5km", BadgeFamily.WALK, 5_000.0, "meters", Metric.LONGEST_WALK_METERS),
        ),
        CatalogEntry(
            Badge("long_walk", "10K Run", "You ran 10 km in one go", BadgeIcon.ROUTE, "10K", 0xFFE9A13B, BadgeFamily.WALK),
            BadgeDefinition("long_walk", BadgeFamily.WALK, 10_000.0, "meters", Metric.LONGEST_WALK_METERS),
        ),
        CatalogEntry(
            Badge("walk_21_1km", "Half Marathon Run", "You ran 21.1 km in one go", BadgeIcon.ROUTE, "21.1", 0xFF0E7C66, BadgeFamily.WALK),
            BadgeDefinition("walk_21_1km", BadgeFamily.WALK, 21_100.0, "meters", Metric.LONGEST_WALK_METERS),
        ),
        CatalogEntry(
            Badge("walk_42_2km", "Marathon Run", "You ran 42.2 km in one go", BadgeIcon.ROUTE, "42.2", 0xFF7C3AED, BadgeFamily.WALK),
            BadgeDefinition("walk_42_2km", BadgeFamily.WALK, 42_200.0, "meters", Metric.LONGEST_WALK_METERS),
        ),
        CatalogEntry(
            Badge("walk_1h", "1 Hour Run", "You moved for 1 hour in one go", BadgeIcon.WALK, "1h", 0xFFE9A13B, BadgeFamily.WALK),
            BadgeDefinition("walk_1h", BadgeFamily.WALK, 3_600.0, "seconds", Metric.LONGEST_WALK_SECONDS),
        ),
        CatalogEntry(
            Badge("walk_2h", "2 Hour Run", "You moved for 2 hours in one go", BadgeIcon.WALK, "2h", 0xFF2456C8, BadgeFamily.WALK),
            BadgeDefinition("walk_2h", BadgeFamily.WALK, 7_200.0, "seconds", Metric.LONGEST_WALK_SECONDS),
        ),
        CatalogEntry(
            Badge("breaks_10", "Break Master", "10 break points were marked", BadgeIcon.BREAK, "10", 0xFF0E7C66, BadgeFamily.LIFESTYLE),
            BadgeDefinition("breaks_10", BadgeFamily.LIFESTYLE, 10.0, "breaks", Metric.BREAK_COUNT),
        ),
        CatalogEntry(
            Badge("photo_first", "Photo Point", "Your first photo marker", BadgeIcon.CAMERA, "◎", 0xFF7C3AED, BadgeFamily.LIFESTYLE),
            BadgeDefinition("photo_first", BadgeFamily.LIFESTYLE, 1.0, "markers", Metric.PHOTO_MARKER_COUNT),
        ),
        CatalogEntry(
            Badge("night_owl", "Night Runner", "You went for a run after midnight", BadgeIcon.MOON, "☾", 0xFF2456C8, BadgeFamily.LIFESTYLE),
            BadgeDefinition("night_owl", BadgeFamily.LIFESTYLE, 1.0, "runs", Metric.NIGHT_WALK_FLAG),
        ),
    )

    /** Display shelf, in catalog order (StatsScreen chunks this by 3). */
    val allBadges: List<Badge> = catalog.map { it.badge }

    /** Machine readable catalog, aligned index by index with [allBadges]. */
    val definitions: List<BadgeDefinition> = catalog.map { it.definition }

    /** Alias for [definitions], for call sites that expect the all* name. */
    val allDefinitions: List<BadgeDefinition> get() = definitions

    fun earnedBadges(input: Inputs): Set<String> =
        progressFor(input).filter { it.unlocked }.map { it.id }.toSet()

    /** Progress for every badge, in [allBadges] order. */
    fun progressFor(input: Inputs): List<AchievementProgress> = catalog.map { entry ->
        val current = currentValue(entry.definition.metric, input)
        val target = entry.definition.target
        AchievementProgress(
            id = entry.definition.id,
            unlocked = target > 0.0 && current >= target,
            current = current,
            target = target,
            fraction = fractionOf(current, target),
        )
    }

    /** Progress for one badge id, or null when the id is unknown. */
    fun progressFor(input: Inputs, badgeId: String): AchievementProgress? =
        progressFor(input).firstOrNull { it.id == badgeId }

    /**
     * Earned streak freezes: one freeze banked per full 7 day best
     * streak, capped at [MAX_EARNED_FREEZES] (3). Pure inventory math
     * only, it does not change [StreakCalculator.currentStreak].
     *
     * How Pass 4 consumes it: compute the best streak (for example via
     * [bestStreakDays] over the same inputs, or a stored best streak),
     * call freezesEarned(bestStreakDays), and show or spend that bank
     * in the streak UI. The current streak calculator still bridges at
     * most one missed day per 7 day block on its own; spending banked
     * freezes beyond that stays a deliberate Pass 4 service decision,
     * not a silent change to streak counting.
     */
    fun freezesEarned(bestStreakDays: Int): Int =
        (bestStreakDays.coerceAtLeast(0) / 7).coerceAtMost(MAX_EARNED_FREEZES)

    /** [freezesEarned] over the effective best streak of [input]. */
    fun freezesEarned(input: Inputs): Int = freezesEarned(bestStreakDays(input))

    /**
     * Effective best streak in goal days: the largest of the stored
     * [Inputs.bestStreakDays], the current streak [Inputs.streakDays]
     * (so pre-existing streak badges behave exactly as before for
     * scalar only call sites) and the best streak computed from
     * [Inputs.dailyStepsByDay] with [Inputs.restDays] bridging.
     */
    fun bestStreakDays(input: Inputs): Int {
        val computed = if (input.dailyStepsByDay.isEmpty() || input.goalSteps <= 0) {
            0
        } else {
            StreakCalculator.bestStreak(
                stepsByDay = input.dailyStepsByDay,
                goalSteps = input.goalSteps,
                restDays = input.restDays,
            )
        }
        return maxOf(input.bestStreakDays, input.streakDays, computed).coerceAtLeast(0)
    }

    /**
     * Effective lifetime distance in metres. An explicit
     * [Inputs.lifetimeDistanceMeters] wins. Otherwise this is the
     * larger of the two distance truths the app already keeps: the
     * GPS finished walk total ([Inputs.totalDistanceKm], or the sum of
     * [Inputs.walks]) and the step estimate (total steps times
     * [Inputs.strideMeters], via DistanceUnits). Taking the larger
     * source can only unlock badges earlier than the old GPS only
     * rule, never later, so existing km badges are never revoked.
     */
    fun lifetimeDistanceMeters(input: Inputs): Double {
        input.lifetimeDistanceMeters?.let { return it.coerceAtLeast(0.0) }
        val gpsMeters = maxOf(
            input.totalDistanceKm.coerceAtLeast(0.0) * 1000.0,
            input.walks.sumOf { it.distanceMeters.coerceAtLeast(0.0) },
        )
        val stepMeters = DistanceUnits.estimatedMeters(
            steps = effectiveTotalSteps(input).coerceAtLeast(0L),
            strideMeters = input.strideMeters,
        )
        return maxOf(gpsMeters, stepMeters).coerceAtLeast(0.0)
    }

    /**
     * Largest step total inside any rolling [windowDays] long window
     * (a window ending on day d covers d minus windowDays plus 1
     * through d, missing days count as 0). Negative day values count
     * as 0. Empty history and non-positive windows return 0.
     */
    fun maxRollingWindowSteps(stepsByDay: Map<Long, Long>, windowDays: Long = 7L): Long {
        if (windowDays <= 0L || stepsByDay.isEmpty()) return 0L
        val entries = stepsByDay.entries
            .sortedBy { it.key }
            .map { it.key to it.value.coerceAtLeast(0L) }
        var best = 0L
        var windowSum = 0L
        var left = 0
        for (right in entries.indices) {
            windowSum += entries[right].second
            val earliest = entries[right].first - windowDays + 1L
            while (left <= right && entries[left].first < earliest) {
                windowSum -= entries[left].second
                left++
            }
            if (windowSum > best) best = windowSum
        }
        return best
    }

    /**
     * Most goal days (steps at or above [goalSteps]) inside any rolling
     * [windowDays] long window. A non-positive goal counts nothing, so
     * a missing goal can never satisfy a consistency badge.
     */
    fun maxGoalDaysInWindow(
        stepsByDay: Map<Long, Long>,
        goalSteps: Int,
        windowDays: Long = 7L,
    ): Int {
        if (windowDays <= 0L || goalSteps <= 0 || stepsByDay.isEmpty()) return 0
        val goalDays = stepsByDay.entries
            .filter { it.value >= goalSteps.toLong() }
            .map { it.key }
            .sorted()
        var best = 0
        var left = 0
        for (right in goalDays.indices) {
            val earliest = goalDays[right] - windowDays + 1L
            while (left <= right && goalDays[left] < earliest) left++
            val inWindow = right - left + 1
            if (inWindow > best) best = inWindow
        }
        return best
    }

    private fun fractionOf(current: Double, target: Double): Float {
        if (target <= 0.0 || current <= 0.0) return 0f
        return (current / target).toFloat().coerceIn(0f, 1f)
    }

    private fun effectiveTotalSteps(input: Inputs): Long = maxOf(
        input.totalSteps,
        input.dailyStepsByDay.values.sumOf { it.coerceAtLeast(0L) },
    )

    private fun effectiveBestDaySteps(input: Inputs): Long = maxOf(
        input.bestDaySteps,
        input.dailyStepsByDay.values.maxOfOrNull { it.coerceAtLeast(0L) } ?: 0L,
    )

    private fun effectiveWorkoutCount(input: Inputs): Int =
        maxOf(input.workoutCount, input.walks.size)

    private fun effectiveLongestWalkMeters(input: Inputs): Double = maxOf(
        input.longestWorkoutMeters,
        input.walks.maxOfOrNull { it.distanceMeters } ?: 0.0,
    ).coerceAtLeast(0.0)

    private fun effectiveLongestWalkSeconds(input: Inputs): Long = maxOf(
        input.longestWorkoutSeconds,
        input.walks.maxOfOrNull { it.durationSeconds } ?: 0L,
    ).coerceAtLeast(0L)

    private fun currentValue(metric: Metric, input: Inputs): Double = when (metric) {
        Metric.TOTAL_STEPS -> effectiveTotalSteps(input).coerceAtLeast(0L).toDouble()
        Metric.BEST_DAY_STEPS -> effectiveBestDaySteps(input).coerceAtLeast(0L).toDouble()
        Metric.BEST_STREAK_DAYS -> bestStreakDays(input).toDouble()
        Metric.ROLLING_WINDOW_STEPS -> maxRollingWindowSteps(input.dailyStepsByDay, 7L).toDouble()
        Metric.GOAL_DAYS_IN_WINDOW ->
            maxGoalDaysInWindow(input.dailyStepsByDay, input.goalSteps, 7L).toDouble()
        Metric.LIFETIME_DISTANCE_METERS -> lifetimeDistanceMeters(input)
        Metric.WORKOUT_COUNT -> effectiveWorkoutCount(input).coerceAtLeast(0).toDouble()
        Metric.LONGEST_WALK_METERS -> effectiveLongestWalkMeters(input)
        Metric.LONGEST_WALK_SECONDS -> effectiveLongestWalkSeconds(input).toDouble()
        Metric.BREAK_COUNT -> input.breakCount.coerceAtLeast(0).toDouble()
        Metric.PHOTO_MARKER_COUNT -> input.photoMarkerCount.coerceAtLeast(0).toDouble()
        Metric.NIGHT_WALK_FLAG -> if (input.hasNightWalk) 1.0 else 0.0
    }
}

/**
 * Current goal streak with freeze days: one missed day per week (by
 * epoch-day/7 block) keeps the streak alive instead of resetting it,
 * rest days are a feature, not a failure.
 */
object StreakCalculator {

    fun currentStreak(
        stepsByDay: Map<Long, Long>,
        todayEpochDay: Long,
        goalSteps: Int,
        freezesPerWeek: Int = 1,
        restDays: Set<Long> = emptySet(),
    ): Int {
        fun isGoalDay(epochDay: Long): Boolean =
            (stepsByDay[epochDay] ?: 0L) >= goalSteps.toLong()

        var day = todayEpochDay
        // Today not completed yet doesn't break the streak (a goal-met
        // rest day still counts via the loop below).
        if (!isGoalDay(day)) day -= 1

        var streak = 0
        val frozenWeeks = mutableSetOf<Long>()
        while (true) {
            when {
                isGoalDay(day) -> {
                    streak++
                    day -= 1
                }
                day in restDays -> {
                    // Declared rest (sick/break mode): bridges like a
                    // freeze but never consumes the weekly freeze.
                    // No streak>0 requirement: a rest head must not
                    // break an otherwise intact streak either.
                    day -= 1
                }
                streak > 0 && frozenWeeks.count { it == Math.floorDiv(day, 7L) } < freezesPerWeek &&
                    Math.floorDiv(day, 7L) !in frozenWeeks -> {
                    // Freeze bridges the gap: streak continues but the
                    // frozen day itself does not increment the count.
                    frozenWeeks += Math.floorDiv(day, 7L)
                    day -= 1
                }
                else -> break
            }
        }
        return streak
    }

    /**
     * Longest goal streak anywhere in [stepsByDay], using the same
     * bridging rules as [currentStreak] read forwards: a declared rest
     * day never counts and never breaks a run, and one missed day per
     * epoch-day/7 block bridges a run that already has a goal day
     * (that frozen day does not increment the count). A second missed
     * day in the same block, or any missed day before the first goal
     * day of a run, resets the run. Missing days count as 0 steps.
     * There is no today anchor: history after the last recorded day
     * neither extends nor breaks the best run.
     */
    fun bestStreak(
        stepsByDay: Map<Long, Long>,
        goalSteps: Int,
        restDays: Set<Long> = emptySet(),
        freezesPerWeek: Int = 1,
    ): Int {
        if (goalSteps <= 0 || stepsByDay.isEmpty()) return 0
        val firstDay = stepsByDay.keys.minOrNull() ?: return 0
        val lastDay = stepsByDay.keys.maxOrNull() ?: return 0

        var best = 0
        var run = 0
        val frozenWeeks = mutableSetOf<Long>()
        var day = firstDay
        while (day <= lastDay) {
            when {
                (stepsByDay[day] ?: 0L) >= goalSteps.toLong() -> {
                    run++
                    if (run > best) best = run
                }
                day in restDays -> {
                    // Declared rest bridges without counting, exactly
                    // as in currentStreak.
                }
                run > 0 && freezesPerWeek > 0 && Math.floorDiv(day, 7L) !in frozenWeeks -> {
                    frozenWeeks += Math.floorDiv(day, 7L)
                }
                else -> {
                    run = 0
                    frozenWeeks.clear()
                }
            }
            day++
        }
        return best
    }
}
