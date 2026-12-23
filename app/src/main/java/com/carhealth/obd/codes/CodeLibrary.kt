package com.carhealth.obd.codes

enum class Severity(val label: String) {
    STOP("Stop driving"),
    SOON("Fix soon"),
    PLAN("Plan a repair"),
    UNKNOWN("Severity not known"),
}

/** The part of the car a problem belongs to, in everyday words. */
enum class Area(val label: String) {
    ENGINE("Engine"),
    FUEL_AIR("Fuel and air"),
    EXHAUST("Exhaust"),
    COOLING("Cooling"),
    GEARBOX("Gearbox"),
    BRAKES("Brakes and stability"),
    ELECTRICAL("Electrics"),
    BODY("Body and cabin"),
    TYRES("Tyres"),
}

data class CodeInfo(
    val code: String,
    val title: String,
    val severity: Severity,
    val area: Area,
    val meaning: String,
    val causes: List<String>,
    val action: String,
    val tests: List<String>,
    val avoid: String?,
    /** False when only the code's structure is known, not its exact meaning. */
    val exact: Boolean,
)

/** Offline explanations, read from the text files in resources/codes. */
object CodeLibrary {
    private class Family(
        val severity: Severity,
        val area: Area,
        val meaning: String,
        val causes: List<String>,
        val action: String,
        val tests: List<String>,
        val avoid: String,
    )

    private val families: Map<String, Family> by lazy {
        val mechanic = rows("mechanic.txt", 3).associateBy { it[0] }
        rows("families.txt", 6).associate { row ->
            val advice = mechanic.getValue(row[0])
            row[0] to Family(
                Severity.valueOf(row[1]), Area.valueOf(row[2]), row[3], items(row[4]), row[5], items(advice[1]), advice[2],
            )
        }
    }

    private val known: Map<String, CodeInfo> by lazy {
        rows("codes.txt", 3).associate { (code, title, familyKey) ->
            val f = families.getValue(familyKey)
            code to CodeInfo(code, title, f.severity, f.area, f.meaning, f.causes, f.action, f.tests, f.avoid, exact = true)
        }
    }

    private fun items(text: String) = text.split(';').map { it.trim() }

    val all: List<CodeInfo> by lazy { known.values.sortedBy { it.code } }

    private val pattern = Regex("[PCBU][0-3][0-9A-F]{3}")

    fun isValid(code: String): Boolean = pattern.matches(code)

    fun lookup(code: String): CodeInfo = known[code] ?: describeByStructure(code)

    fun search(query: String): List<CodeInfo> {
        val text = query.trim()
        if (text.isEmpty()) return all
        val hits = all.filter { it.code.startsWith(text, ignoreCase = true) || it.title.contains(text, ignoreCase = true) }
        val code = text.uppercase()
        return if (hits.isEmpty() && isValid(code)) listOf(lookup(code)) else hits
    }

    private fun describeByStructure(code: String): CodeInfo {
        val makerSpecific = isMakerSpecific(code)
        val area = when (code[0]) {
            'P' -> if (makerSpecific) "Engine or gearbox" else powertrainArea(code[2])
            'C' -> "Brakes, steering or suspension"
            'B' -> "Body and cabin, which includes airbags"
            else -> "Communication between control units"
        }
        return CodeInfo(
            code = code,
            title = if (makerSpecific) "Manufacturer code: $area" else area,
            severity = Severity.UNKNOWN,
            area = when (code[0]) {
                'P' -> if (!makerSpecific && code[2] in '7'..'9') Area.GEARBOX else Area.ENGINE
                'C' -> Area.BRAKES
                'B' -> Area.BODY
                else -> Area.ELECTRICAL
            },
            meaning = if (makerSpecific) {
                "The carmaker defines this code, so its exact meaning depends on the make and model."
            } else {
                "This is a standard code, but this app has no detailed entry for it yet."
            },
            causes = emptyList(),
            action = "Look up $code with your car's make and model, or ask a workshop to read it with a brand-specific scanner.",
            tests = listOf("A scan with a brand-specific scanner", "The printed fault description for $code"),
            avoid = "Any part before the workshop shows what $code means on your car",
            exact = false,
        )
    }

    private fun isMakerSpecific(code: String): Boolean = when (code[0]) {
        'P' -> code[1] == '1' || (code[1] == '3' && code[2] in '0'..'3')
        else -> code[1] == '1' || code[1] == '2'
    }

    private fun powertrainArea(digit: Char): String = when (digit) {
        '0', '1', '2' -> "Fuel and air metering"
        '3' -> "Ignition system or misfire"
        '4' -> "Emission controls"
        '5' -> "Speed, idle control and inputs"
        '6' -> "Engine computer and outputs"
        '7', '8', '9' -> "Gearbox"
        'A', 'B', 'C' -> "Hybrid or electric drive"
        else -> "Engine or gearbox"
    }

    private fun rows(file: String, columns: Int): List<List<String>> {
        val stream = checkNotNull(CodeLibrary::class.java.getResourceAsStream("/codes/$file")) { "Missing $file" }
        return stream.bufferedReader().useLines { lines ->
            lines.filter { it.isNotBlank() && !it.startsWith("#") }
                .map { line -> line.split('|').also { check(it.size == columns) { "Bad row in $file: $line" } } }
                .toList()
        }
    }
}
