package app.biocodex.android.feature.ocr

import android.content.Context
import app.biocodex.android.core.database.BiomarkerDefinitionEntity
import app.biocodex.android.core.domain.UnitConversionEngine
import app.biocodex.android.core.domain.ValueQualifier
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import java.io.ByteArrayInputStream

enum class ExtractionConfidence(val label: String) {
    HIGH("High"),
    CHECK_UNIT("Check Unit"),
    VERIFY("Verify Value")
}

data class ExtractedLabCandidate(
    val id: String,
    val matchedBiomarker: BiomarkerDefinitionEntity,
    val rawValueText: String,
    val parsedValue: Double?,
    val qualifier: ValueQualifier,
    val detectedUnit: String,
    val refLowText: String,
    val refHighText: String,
    val confidence: ExtractionConfidence,
    val plausibilityWarning: String?,
    val sourceLine: String,
    val isSelected: Boolean = true
)

data class PdfExtractionOutcome(
    val fullText: String,
    val pageCount: Int,
    val candidates: List<ExtractedLabCandidate>,
    val detectedFacility: String
)

/**
 * Tier-1 100% Offline Digital PDF Text Extractor & Heuristic Clinical Table Parser.
 * Uses FOSS PdfBox-Android (Apache 2.0) — zero cloud APIs, zero proprietary ML Kit.
 * Extracted candidates ALWAYS route through the mandatory Human-in-the-Loop Verification UI.
 */
object PdfLabTextParser {

    @Volatile
    private var pdfBoxInitialized = false

    private val lineValueRegex = Regex(
        """(?<qual>[<>]?)\s*(?<val>\d+(?:[.,]\d+)?)\s*(?<unit>[a-zA-Zµμ/%0-9^.*]+(?:/[a-zA-Zµμ0-9^.*]+)?)?(?:\s+.*?(?<low>\d+(?:[.,]\d+)?)\s*[-–to]+\s*(?<high>\d+(?:[.,]\d+)?))?"""
    )

    private val knownFacilities = listOf(
        "Quest Diagnostics", "LabCorp", "Synlab", "BioReference", "Sonic Healthcare",
        "Mayo Clinic Laboratories", "ARUP", "Eurofins", "LifeLabs", "Dynacare"
    )

    fun extractPdfTextAndParseLabs(
        context: Context,
        pdfBytes: ByteArray,
        catalog: List<BiomarkerDefinitionEntity>
    ): PdfExtractionOutcome {
        if (!pdfBoxInitialized) {
            synchronized(this) {
                if (!pdfBoxInitialized) {
                    PDFBoxResourceLoader.init(context.applicationContext)
                    pdfBoxInitialized = true
                }
            }
        }
        val (fullText, pageCount) = try {
            PDDocument.load(ByteArrayInputStream(pdfBytes)).use { document ->
                val stripper = PDFTextStripper()
                val text = stripper.getText(document) ?: ""
                text to document.numberOfPages.coerceAtLeast(1)
            }
        } catch (_: Exception) {
            "" to 1
        }
        return parseTextToCandidates(fullText, pageCount, catalog)
    }

    fun parseTextToCandidates(
        rawText: String,
        pageCount: Int = 1,
        catalog: List<BiomarkerDefinitionEntity>
    ): PdfExtractionOutcome {
        val facility = knownFacilities.firstOrNull { rawText.contains(it, ignoreCase = true) } ?: ""
        if (rawText.isBlank()) {
            return PdfExtractionOutcome("", pageCount, emptyList(), facility)
        }

        // Precompute normalized aliases for fast matching
        val jsonStringRegex = Regex("\"((?:[^\"\\\\]|\\\\.)*)\"")
        val catalogMatchers = catalog.map { def ->
            val aliases = mutableListOf(def.name)
            jsonStringRegex.findAll(def.aliasesJson).forEach { m ->
                aliases.add(m.groupValues[1].replace("\\\"", "\""))
            }
            val cleaned = aliases
                .map { it.trim() }
                .filter { it.length >= 2 }
                .sortedByDescending { it.length }
            def to cleaned
        }

        val candidates = mutableListOf<ExtractedLabCandidate>()
        val matchedIds = mutableSetOf<String>()
        val lines = rawText.lines().map { it.trim() }.filter { it.length >= 4 }

        for ((idx, line) in lines.withIndex()) {
            val lower = line.lowercase()
            // Find best matching biomarker alias that appears near the start of the line
            var bestDef: BiomarkerDefinitionEntity? = null
            var bestAliasEnd = -1
            var bestAliasLen = 0

            for ((def, aliases) in catalogMatchers) {
                if (def.id in matchedIds) continue
                for (alias in aliases) {
                    val aLower = alias.lowercase()
                    val pos = lower.indexOf(aLower)
                    if (pos in 0..22) {
                        val beforeOk = pos == 0 || !lower[pos - 1].isLetterOrDigit()
                        val endPos = pos + aLower.length
                        val afterOk = endPos == lower.length || !lower[endPos].isLetterOrDigit()
                        if (beforeOk && afterOk && aLower.length > bestAliasLen) {
                            bestDef = def
                            bestAliasEnd = endPos
                            bestAliasLen = aLower.length
                        }
                    }
                }
            }

            if (bestDef != null && bestAliasEnd >= 0) {
                val remainder = line.substring(bestAliasEnd).trim()
                val match = lineValueRegex.find(remainder) ?: continue
                val qualRaw = match.groups["qual"]?.value.orEmpty()
                val valText = match.groups["val"]?.value.orEmpty()
                val parsedVal = UnitConversionEngine.parseLocaleDouble(valText) ?: continue
                val detectedUnitRaw = match.groups["unit"]?.value.orEmpty()
                val lowText = match.groups["low"]?.value.orEmpty()
                val highText = match.groups["high"]?.value.orEmpty()

                val qualifier = when (qualRaw) {
                    "<" -> ValueQualifier.LESS_THAN
                    ">" -> ValueQualifier.GREATER_THAN
                    else -> ValueQualifier.EXACT
                }

                val unitMatchesKnown = detectedUnitRaw.isNotBlank() && (
                    UnitConversionEngine.unitsEquivalent(detectedUnitRaw, bestDef.usUnit) ||
                        UnitConversionEngine.unitsEquivalent(detectedUnitRaw, bestDef.siUnit)
                    )
                val resolvedUnit = when {
                    unitMatchesKnown && UnitConversionEngine.unitsEquivalent(detectedUnitRaw, bestDef.siUnit) -> bestDef.siUnit
                    unitMatchesKnown -> bestDef.usUnit
                    else -> bestDef.usUnit
                }

                val plausibility = UnitConversionEngine.checkPlausibilityWarning(parsedVal, resolvedUnit, bestDef)
                val confidence = when {
                    plausibility != null -> ExtractionConfidence.VERIFY
                    unitMatchesKnown -> ExtractionConfidence.HIGH
                    else -> ExtractionConfidence.CHECK_UNIT
                }

                matchedIds.add(bestDef.id)
                candidates.add(
                    ExtractedLabCandidate(
                        id = "cand_${idx}_${bestDef.id}",
                        matchedBiomarker = bestDef,
                        rawValueText = valText,
                        parsedValue = parsedVal,
                        qualifier = qualifier,
                        detectedUnit = resolvedUnit,
                        refLowText = lowText,
                        refHighText = highText,
                        confidence = confidence,
                        plausibilityWarning = plausibility,
                        sourceLine = line
                    )
                )
            }
        }

        return PdfExtractionOutcome(
            fullText = rawText,
            pageCount = pageCount,
            candidates = candidates,
            detectedFacility = facility
        )
    }
}
