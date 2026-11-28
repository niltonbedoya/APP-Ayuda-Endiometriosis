package com.ayudaendo.shared.workout

/**
 * What one exercise asks for: [sets] sets of [amount] seconds ([DoseKind.TIME]) or repetitions ([DoseKind.REPS]).
 * Impossible values throw [IllegalArgumentException] (a Swift `throws`); a plan from [SessionExercise.timerPlan] is
 * always valid because catalog entries are.
 */
data class TimerPlan @Throws(IllegalArgumentException::class) constructor(
    val exerciseId: String,
    val sets: Int,
    val doseKind: DoseKind,
    val amount: Int,
    val restSeconds: Int,
) {
    init {
        require(sets >= 1) { "sets must be >= 1, was $sets" }
        require(amount >= 1) { "amount must be >= 1, was $amount" }
        require(restSeconds >= 0) { "restSeconds must be >= 0, was $restSeconds" }
    }

    companion object {
        /**
         * The non-throwing factory for Swift, where neither `copy` nor an unannotated constructor call may throw:
         * null for impossible values, the same rules as `init`.
         */
        fun orNull(exerciseId: String, sets: Int, doseKind: DoseKind, amount: Int, restSeconds: Int): TimerPlan? =
            if (sets >= 1 && amount >= 1 && restSeconds >= 0) TimerPlan(exerciseId, sets, doseKind, amount, restSeconds) else null
    }
}

enum class TimerPhase { WORK, REST, FINISHED }

/**
 * The set timer (P6-S5) as a pure state machine; each app drives [tick] once a second while [counting]. A timed dose
 * counts its work seconds down, then the rest; a repetition dose waits for [completeSet] and then counts the rest.
 * There is no rest after the last set. [remainingSeconds] is null while nothing counts down (repetitions, or
 * finished). [set] stays within 1..[TimerPlan.sets] in every phase: finishing keeps the last set, so it can be shown
 * as is. No transition throws.
 */
data class SetTimerState(
    val plan: TimerPlan,
    val set: Int,
    val phase: TimerPhase,
    val remainingSeconds: Int?,
    val paused: Boolean = false,
) {
    /** True while a countdown runs: the ticker only needs to run then. */
    val counting: Boolean get() = remainingSeconds != null && !paused && phase != TimerPhase.FINISHED

    /** One second passed. */
    fun tick(): SetTimerState {
        val remaining = remainingSeconds
        if (!counting || remaining == null) return this
        val left = remaining - 1
        if (left > 0) return copy(remainingSeconds = left)
        return when (phase) {
            TimerPhase.WORK -> afterWork()
            TimerPhase.REST -> nextSet()
            TimerPhase.FINISHED -> this
        }
    }

    /** "Serie hecha": ends the current work phase (repetitions, or a timed set the user ends early). */
    fun completeSet(): SetTimerState = if (phase == TimerPhase.WORK) afterWork() else this

    fun skipRest(): SetTimerState = if (phase == TimerPhase.REST) nextSet() else this

    fun pause(): SetTimerState = if (phase == TimerPhase.FINISHED) this else copy(paused = true)

    fun resume(): SetTimerState = copy(paused = false)

    fun finish(): SetTimerState = copy(phase = TimerPhase.FINISHED, remainingSeconds = null, paused = false)

    private fun afterWork(): SetTimerState = when {
        set >= plan.sets -> finish()
        plan.restSeconds == 0 -> nextSet()
        else -> copy(phase = TimerPhase.REST, remainingSeconds = plan.restSeconds)
    }

    private fun nextSet(): SetTimerState = work(plan, set + 1).copy(paused = paused)

    companion object {
        fun start(plan: TimerPlan): SetTimerState = work(plan, 1)

        private fun work(plan: TimerPlan, set: Int) = SetTimerState(
            plan = plan,
            set = set,
            phase = TimerPhase.WORK,
            remainingSeconds = if (plan.doseKind == DoseKind.TIME) plan.amount else null,
        )
    }
}
