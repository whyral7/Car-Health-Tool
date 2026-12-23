package com.carhealth.obd.protocol

/** Live readings the app shows. Formulas follow SAE J1979. */
enum class LivePid(
    val pid: Int,
    val label: String,
    val unit: String,
    private val size: Int,
    val decimals: Int = 0,
    private val formula: (List<Int>) -> Double,
) {
    RPM(0x0C, "Engine speed", "rpm", 2, formula = { word(it) / 4.0 }),
    SPEED(0x0D, "Road speed", "km/h", 1, formula = { it[0].toDouble() }),
    COOLANT(0x05, "Coolant", "°C", 1, formula = { it[0] - 40.0 }),
    VOLTAGE(0x42, "System voltage", "V", 2, 1, { word(it) / 1000.0 }),
    LOAD(0x04, "Engine load", "%", 1, formula = { it[0] * 100 / 255.0 }),
    THROTTLE(0x11, "Throttle", "%", 1, formula = { it[0] * 100 / 255.0 }),
    INTAKE_TEMP(0x0F, "Intake air", "°C", 1, formula = { it[0] - 40.0 }),
    OIL_TEMP(0x5C, "Engine oil", "°C", 1, formula = { it[0] - 40.0 }),
    FUEL_LEVEL(0x2F, "Fuel level", "%", 1, formula = { it[0] * 100 / 255.0 }),
    SHORT_TRIM(0x06, "Short fuel trim", "%", 1, 1, { it[0] * 100 / 128.0 - 100 }),
    LONG_TRIM(0x07, "Long fuel trim", "%", 1, 1, { it[0] * 100 / 128.0 - 100 });

    fun decode(data: List<Int>): Double? = if (data.size < size) null else formula(data)
}

/** Single values read during a scan and not shown as gauges. */
internal object ScanPid {
    const val KM_WITH_LIGHT = 0x21
    const val WARM_UPS_SINCE_CLEAR = 0x30
    const val KM_SINCE_CLEAR = 0x31
    const val ODOMETER = 0xA6
}

internal fun word(data: List<Int>): Int = data[0] * 256 + data[1]
