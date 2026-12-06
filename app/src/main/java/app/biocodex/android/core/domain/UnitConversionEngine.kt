package app.biocodex.android.core.domain

import app.biocodex.android.core.database.BiomarkerDefinitionEntity
import app.biocodex.android.core.database.BiomarkerProfilePrefEntity
import app.biocodex.android.core.database.LabResultWithSession
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

enum class BiomarkerFlag(val label: String) {
    CRITICAL_LOW("Critical Low"),
    LOW("Low"),
    NORMAL("Normal"),
    OPTIMAL("Optimal"),
    HIGH("High"),
    CRITICAL_HIGH("Critical High"),
    UNKNOWN("Unclassified");

    val isAbnormal: Boolean
        get() = this == CRITICAL_LOW || this == LOW || this == HIGH || this == CRITICAL_HIGH

    companion object {
        fun fromString(raw: String): BiomarkerFlag = entries.firstOrNull { it.name == raw } ?: UNKNOWN
    }
}

enum class ValueQualifier(val symbol: String) {
    EXACT(""),
    LESS_THAN("<"),
    GREATER_THAN(">"),
    QUALITATIVE("");

    companion object {
        fun fromString(raw: String): ValueQualifier = entries.firstOrNull { it.name == raw } ?: EXACT
    }
}

data class DisplayLabValue(
    val numericValue: Double?,
    val formattedValue: String,
    val displayUnit: String,
    val qualifier: ValueQualifier,
    val wasConverted: Boolean,
    val originalVerbatimNote: String?
)

object UnitConversionEngine {

    /**
     * Parses locale-aware decimal text (accepting either '.' or ',' as decimal separator).
     */
    fun parseLocaleDouble(input: String): Double? {
        val cleaned = input.trim()
            .replace(" ", "")
            .replace(",", ".")
            .removePrefix("<")
            .removePrefix(">")
            .trim()
        return cleaned.toDoubleOrNull()
    }

    /**
     * Converts a value from rawUnit into canonical (SI) unit for uniform indexing and charting.
     * Supports both multiplicative (y = factor * x) and affine offset (e.g. HbA1c: y = factor * (x + offset)).
     */
    fun toCanonical(value: Double, rawUnit: String, def: BiomarkerDefinitionEntity): Double {
        if (unitsEquivalent(rawUnit, def.canonicalUnit)) return value
        if (unitsEquivalent(rawUnit, def.usUnit) && !unitsEquivalent(def.usUnit, def.siUnit)) {
            return (value + def.conversionOffset) * def.usToSiFactor
        }
        return value
    }

    /**
     * Converts a canonical (SI) value into the desired display unit (US or SI).
     */
    fun fromCanonical(canonicalValue: Double, targetUnit: String, def: BiomarkerDefinitionEntity): Double {
        if (unitsEquivalent(targetUnit, def.canonicalUnit)) return canonicalValue
        if (unitsEquivalent(targetUnit, def.usUnit) && def.usToSiFactor != 0.0) {
            return (canonicalValue / def.usToSiFactor) - def.conversionOffset
        }
        return canonicalValue
    }

    /**
     * Resolves which display unit to show for a biomarker given profile system preference & overrides.
     */
    fun resolveDisplayUnit(
        def: BiomarkerDefinitionEntity,
        profileUnitSystem: String,
        pref: BiomarkerProfilePrefEntity? = null
    ): String {
        val override = pref?.overrideDisplayUnit
        if (!override.isNullOrBlank()) return override
        return if (profileUnitSystem == "SI") def.siUnit else def.usUnit
    }

    /**
     * Formats a lab result for display while preserving verbatim lab accuracy whenever the active
     * display unit matches the originally entered unit (zero floating-point drift).
     */
    fun formatResultForDisplay(
        result: LabResultWithSession,
        def: BiomarkerDefinitionEntity,
        targetUnit: String
    ): DisplayLabValue {
        val qual = ValueQualifier.fromString(result.valueQualifier)
        if (qual == ValueQualifier.QUALITATIVE) {
            return DisplayLabValue(
                numericValue = null,
                formattedValue = result.qualitativeText?.ifBlank { "Recorded" } ?: "Recorded",
                displayUnit = "",
                qualifier = qual,
                wasConverted = false,
                originalVerbatimNote = null
            )
        }
        val raw = result.rawValue
        val canonical = result.canonicalValue
        if (raw == null && canonical == null) {
            return DisplayLabValue(null, "—", targetUnit, qual, false, null)
        }
        val matchesRaw = raw != null && unitsEquivalent(result.rawUnit, targetUnit)
        val valueToShow = when {
            matchesRaw -> raw!!
            canonical != null -> fromCanonical(canonical, targetUnit, def)
            else -> raw!!
        }
        val formattedNum = formatDecimal(valueToShow, def.decimalPrecision)
        val prefixed = if (qual.symbol.isNotEmpty()) "${qual.symbol}$formattedNum" else formattedNum
        val verbatim = if (!matchesRaw && raw != null) {
            "Entered as ${qual.symbol}${formatDecimal(raw, def.decimalPrecision)} ${result.rawUnit}"
        } else {
            null
        }
        return DisplayLabValue(
            numericValue = valueToShow,
            formattedValue = prefixed,
            displayUnit = targetUnit,
            qualifier = qual,
            wasConverted = !matchesRaw,
            originalVerbatimNote = verbatim
        )
    }

    fun formatDecimal(value: Double, precision: Int): String {
        if (value.isNaN() || value.isInfinite()) return "—"
        val safePrec = precision.coerceIn(0, 4)
        return BigDecimal.valueOf(value)
            .setScale(safePrec, RoundingMode.HALF_UP)
            .stripTrailingZeros()
            .let { bd ->
                // Keep plain string without scientific notation and preserve clean formatting
                val plain = bd.toPlainString()
                if (safePrec > 0 && !plain.contains(".") && abs(value) < 10.0) {
                    BigDecimal.valueOf(value).setScale(minOf(safePrec, 2), RoundingMode.HALF_UP).toPlainString()
                } else {
                    plain
                }
            }
    }

    fun unitsEquivalent(a: String, b: String): Boolean {
        val na = normalizeUnit(a)
        val nb = normalizeUnit(b)
        if (na == nb) return true
        // Clinical 1:1 equivalent aliases
        val equivalentPairs = setOf(
            setOf("miu/l", "uiu/ml", "mu/l"),
            setOf("ng/ml", "ug/l"),
            setOf("pg/ml", "ng/l"),
            setOf("iu/ml", "kiu/l"),
            setOf("k/ul", "10^9/l", "10*3/ul", "x10e3/ul"),
            setOf("m/ul", "10^12/l", "10*6/ul", "x10e6/ul"),
            setOf("meq/l", "mmol/l"),
            setOf("ug/g", "mg/kg"),
            setOf("ug/ml", "mg/l")
        )
        return equivalentPairs.any { na in it && nb in it }
    }

    private fun normalizeUnit(u: String): String = u.trim()
        .lowercase()
        .replace("µ", "u")
        .replace("μ", "u")
        .replace(" ", "")

    fun defaultRefRangeInUnit(
        def: BiomarkerDefinitionEntity,
        referenceSex: String,
        targetUnit: String
    ): Pair<Double?, Double?> {
        val lowUs = if (referenceSex == "MALE") def.defaultMaleLowUs else def.defaultFemaleLowUs ?: def.defaultMaleLowUs
        val highUs = if (referenceSex == "MALE") def.defaultMaleHighUs else def.defaultFemaleHighUs ?: def.defaultMaleHighUs
        val low = lowUs?.let {
            val c = toCanonical(it, def.usUnit, def)
            fromCanonical(c, targetUnit, def)
        }
        val high = highUs?.let {
            val c = toCanonical(it, def.usUnit, def)
            fromCanonical(c, targetUnit, def)
        }
        return low to high
    }

    /**
     * Checks physiological plausibility to catch common OCR / manual decimal shift errors
     * (e.g. Potassium = 42 instead of 4.2, Sodium = 1400 instead of 140).
     */
    fun checkPlausibilityWarning(
        value: Double,
        unit: String,
        def: BiomarkerDefinitionEntity
    ): String? {
        if (value < 0) return "Negative value entered — verify against lab report."
        val canonical = toCanonical(value, unit, def)
        val refLowUs = def.defaultFemaleLowUs ?: def.defaultMaleLowUs
        val refHighUs = def.defaultMaleHighUs ?: def.defaultFemaleHighUs
        if (refLowUs != null && refHighUs != null && refHighUs > 0) {
            val refHighCan = toCanonical(refHighUs, def.usUnit, def)
            val refLowCan = toCanonical(refLowUs, def.usUnit, def)
            if (canonical > refHighCan * 8.0 && refHighCan > 1.0) {
                return "Unusually high value (>8x normal upper bound) — check decimal point."
            }
            if (refLowCan > 10.0 && canonical < refLowCan * 0.15) {
                return "Unusually low value (<15% of normal lower bound) — check unit or decimal point."
            }
        }
        return null
    }
}

object ReferenceRangeEvaluator {

    /**
     * Evaluates a biomarker's clinical flag against lab reference range and optional Personal Optimal range.
     */
    fun evaluateFlag(
        canonicalValue: Double?,
        qualifier: ValueQualifier,
        labLowCanonical: Double?,
        labHighCanonical: Double?,
        optimalLowCanonical: Double? = null,
        optimalHighCanonical: Double? = null
    ): BiomarkerFlag {
        if (canonicalValue == null || qualifier == ValueQualifier.QUALITATIVE) {
            return BiomarkerFlag.UNKNOWN
        }
        val span = if (labLowCanonical != null && labHighCanonical != null && labHighCanonical > labLowCanonical) {
            labHighCanonical - labLowCanonical
        } else {
            null
        }

        // Handle censored inequality values cleanly (e.g. eGFR > 90 is normal if low is 60; hs-CRP < 0.3 is optimal)
        if (qualifier == ValueQualifier.LESS_THAN) {
            if (labHighCanonical != null && canonicalValue <= labHighCanonical) {
                if (optimalHighCanonical != null && canonicalValue <= optimalHighCanonical) {
                    return BiomarkerFlag.OPTIMAL
                }
                return BiomarkerFlag.NORMAL
            }
        }
        if (qualifier == ValueQualifier.GREATER_THAN) {
            if (labLowCanonical != null && canonicalValue >= labLowCanonical && (labHighCanonical == null || canonicalValue <= labHighCanonical)) {
                return BiomarkerFlag.NORMAL
            }
        }

        if (labLowCanonical != null && canonicalValue < labLowCanonical) {
            val criticalThreshold = if (span != null) labLowCanonical - span * 0.35 else labLowCanonical * 0.65
            return if (canonicalValue < criticalThreshold) BiomarkerFlag.CRITICAL_LOW else BiomarkerFlag.LOW
        }
        if (labHighCanonical != null && canonicalValue > labHighCanonical) {
            val criticalThreshold = if (span != null) labHighCanonical + span * 0.50 else labHighCanonical * 1.50
            return if (canonicalValue > criticalThreshold) BiomarkerFlag.CRITICAL_HIGH else BiomarkerFlag.HIGH
        }

        if (optimalLowCanonical != null && optimalHighCanonical != null) {
            if (canonicalValue in optimalLowCanonical..optimalHighCanonical) {
                return BiomarkerFlag.OPTIMAL
            }
        }

        return if (labLowCanonical != null || labHighCanonical != null) BiomarkerFlag.NORMAL else BiomarkerFlag.UNKNOWN
    }
}
