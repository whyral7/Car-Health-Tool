package com.carhealth.obd.auto

import androidx.annotation.DrawableRes
import androidx.car.app.model.CarColor
import com.carhealth.obd.R
import com.carhealth.obd.codes.Severity
import com.carhealth.obd.health.Band
import com.carhealth.obd.health.Verdict
import com.carhealth.obd.ui.DarkTones
import com.carhealth.obd.ui.LightTones
import com.carhealth.obd.ui.Tone
import com.carhealth.obd.ui.Tones
import com.carhealth.obd.ui.icon

/** The state of one line on the car's screen. Each has its own shape as well as its own colour, like on the phone. */
enum class Mark(@param:DrawableRes val icon: Int, @param:DrawableRes val tile: Int, val carColor: CarColor, private val tone: (Tones) -> Tone) {
    STOP(Severity.STOP.icon(), R.drawable.auto_stop, CarColor.RED, Tones::stop),
    SOON(Severity.SOON.icon(), R.drawable.auto_soon, CarColor.YELLOW, Tones::soon),
    PLAN(Severity.PLAN.icon(), R.drawable.auto_plan, CarColor.BLUE, Tones::plan),
    GOOD(Band.NORMAL.icon(), R.drawable.auto_good, CarColor.GREEN, Tones::good),
    QUIET(Severity.UNKNOWN.icon(), R.drawable.auto_quiet, CarColor.DEFAULT, Tones::quiet),
    OFF(R.drawable.ic_plug, R.drawable.auto_off, CarColor.DEFAULT, Tones::quiet);

    /** For a badge with a white sign on it. */
    val deep get() = tone(LightTones).strong

    /** For a dot on the car, which stands on a dark floor. */
    val bright get() = tone(DarkTones).strong
}

val Severity.mark get() = when (this) {
    Severity.STOP -> Mark.STOP
    Severity.SOON -> Mark.SOON
    Severity.PLAN -> Mark.PLAN
    Severity.UNKNOWN -> Mark.QUIET
}

val Band.mark get() = when (this) {
    Band.BAD -> Mark.STOP
    Band.WATCH -> Mark.SOON
    Band.NORMAL -> Mark.GOOD
    Band.INFO -> Mark.QUIET
}

val Verdict.mark get() = when (this) {
    Verdict.STOP -> Mark.STOP
    Verdict.SOON, Verdict.INCOMPLETE -> Mark.SOON
    Verdict.PLAN -> Mark.PLAN
    Verdict.CLEAR -> Mark.GOOD
    Verdict.LOOK, Verdict.NOT_CHECKED -> Mark.QUIET
}
