package app.biocodex.android.core.pdf

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import app.biocodex.android.core.database.AllergyEntity
import app.biocodex.android.core.database.BiomarkerDefinitionEntity
import app.biocodex.android.core.database.BiomarkerProfilePrefEntity
import app.biocodex.android.core.database.ConditionEntity
import app.biocodex.android.core.database.DoctorVisitEntity
import app.biocodex.android.core.database.LabResultWithSession
import app.biocodex.android.core.database.MedicationEntity
import app.biocodex.android.core.database.ProfileEntity
import app.biocodex.android.core.domain.BiomarkerFlag
import app.biocodex.android.core.domain.UnitConversionEngine
import java.io.ByteArrayOutputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class SummaryPageSize(val label: String, val widthPt: Int, val heightPt: Int) {
    US_LETTER("US Letter (8.5×11 in)", 612, 792),
    A4("A4 (210×297 mm)", 595, 842)
}

enum class SummaryLabSelection(val label: String) {
    ABNORMAL_ONLY("Abnormal & Out-of-Range"),
    PINNED_BIOMARKERS("Pinned Watchlist"),
    ALL_RECENT("All Recent Biomarkers")
}

data class DoctorSummaryConfig(
    val pageSize: SummaryPageSize = SummaryPageSize.US_LETTER,
    val includePatientHeader: Boolean = true,
    val includeEmergencyContact: Boolean = true,
    val includeAllergies: Boolean = true,
    val includeConditions: Boolean = true,
    val includeMedications: Boolean = true,
    val includeLabs: Boolean = true,
    val includeRecentVisits: Boolean = true,
    val labSelection: SummaryLabSelection = SummaryLabSelection.ABNORMAL_ONLY
)

data class GeneratedSummaryPdf(
    val pdfBytes: ByteArray,
    val pageCount: Int,
    val overflowedSinglePage: Boolean
)

/**
 * Generates a crisp, monochrome-friendly, printer-safe clinical 1-page "Doctor Visit Summary" PDF
 * using native android.graphics.pdf.PdfDocument — including inline vector mini-sparklines.
 */
object DoctorSummaryPdfGenerator {

    private val shortDateFmt: SimpleDateFormat
        get() = SimpleDateFormat("MMM dd, yyyy", Locale.US)
    private val tinyDateFmt: SimpleDateFormat
        get() = SimpleDateFormat("MM/yy", Locale.US)

    fun generate(
        profile: ProfileEntity,
        allergies: List<AllergyEntity>,
        conditions: List<ConditionEntity>,
        medications: List<MedicationEntity>,
        labResults: List<LabResultWithSession>,
        definitionsById: Map<String, BiomarkerDefinitionEntity>,
        prefsById: Map<String, BiomarkerProfilePrefEntity>,
        visits: List<DoctorVisitEntity>,
        config: DoctorSummaryConfig
    ): GeneratedSummaryPdf {
        val doc = PdfDocument()
        try {
        val pageW = config.pageSize.widthPt
        val pageH = config.pageSize.heightPt
        val margin = 34f
        val contentW = pageW - margin * 2f
        val footerReserve = 30f
        val maxY = pageH - margin - footerReserve

        var pageNum = 1
        var currentPage = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
        var canvas = currentPage.canvas
        var y = margin

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 79, 85)
            textSize = 15f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(74, 88, 96)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val sectionPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 79, 85)
            textSize = 9.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 32, 36)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val bodyBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(25, 32, 36)
            textSize = 8.5f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 28, 32)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
        }
        val monoBoldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(20, 28, 32)
            textSize = 8.2f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        val rulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(204, 214, 218)
            strokeWidth = 0.8f
        }
        val accentRulePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(11, 110, 110)
            strokeWidth = 1.6f
        }

        fun drawFooter(c: Canvas, pNum: Int) {
            val fy = pageH - margin - 6f
            c.drawLine(margin, fy - 12f, pageW - margin, fy - 12f, rulePaint)
            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(100, 110, 118)
                textSize = 7.0f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.ITALIC)
            }
            c.drawText(
                "Patient-maintained personal record generated offline by BioCodex. Verify critical values against original lab reports.",
                margin,
                fy,
                footerPaint
            )
            val pageStr = "Page $pNum"
            c.drawText(pageStr, pageW - margin - footerPaint.measureText(pageStr), fy, footerPaint)
        }

        fun ensureSpace(neededHeight: Float) {
            if (y + neededHeight > maxY) {
                drawFooter(canvas, pageNum)
                doc.finishPage(currentPage)
                pageNum++
                currentPage = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, pageNum).create())
                canvas = currentPage.canvas
                y = margin
            }
        }

        fun drawSectionHeader(title: String) {
            ensureSpace(22f)
            y += 6f
            canvas.drawText(title.uppercase(Locale.US), margin, y + 9f, sectionPaint)
            canvas.drawLine(margin, y + 13f, pageW - margin, y + 13f, rulePaint)
            y += 20f
        }

        // 1. Header Banner
        canvas.drawText("DOCTOR VISIT CLINICAL SUMMARY", margin, y + 12f, titlePaint)
        val genDate = "Generated ${shortDateFmt.format(Date())}"
        canvas.drawText(genDate, pageW - margin - subtitlePaint.measureText(genDate), y + 12f, subtitlePaint)
        y += 18f
        canvas.drawLine(margin, y, pageW - margin, y, accentRulePaint)
        y += 12f

        // 2. Patient Demographics
        if (config.includePatientHeader) {
            val dobText = profile.dateOfBirthEpochDay?.let {
                val millis = it * 86_400_000L
                val ageYears = ((System.currentTimeMillis() - millis) / (365.25 * 86_400_000.0)).toInt().coerceAtLeast(0)
                "${shortDateFmt.format(Date(millis))} (${ageYears}y)"
            } ?: "Not recorded"
            val blood = profile.bloodType.replace("_POS", "+").replace("_NEG", "-").replace("UNKNOWN", "Unknown")
            val sex = profile.referenceSex.lowercase().replaceFirstChar { it.uppercase() }

            canvas.drawText("Patient: ${profile.displayName}", margin, y + 9f, bodyBoldPaint)
            val rightMeta = "DOB: $dobText   |   Ref Sex: $sex   |   Blood Type: $blood"
            canvas.drawText(rightMeta, pageW - margin - bodyPaint.measureText(rightMeta), y + 9f, bodyPaint)
            y += 14f

            if (config.includeEmergencyContact && profile.emergencyContact.isNotBlank()) {
                canvas.drawText("Emergency Contact: ${profile.emergencyContact}", margin, y + 8f, subtitlePaint)
                y += 12f
            }
            y += 4f
        }

        // 3. Allergies Banner (Always highlighted at top)
        if (config.includeAllergies) {
            val hasSevere = allergies.any { it.severity == "SEVERE" }
            val boxBg = Paint().apply {
                color = if (hasSevere) Color.rgb(253, 236, 236) else Color.rgb(243, 247, 247)
            }
            val boxStroke = Paint().apply {
                style = Paint.Style.STROKE
                strokeWidth = 1.1f
                color = if (hasSevere) Color.rgb(186, 26, 26) else Color.rgb(160, 178, 182)
            }
            val allergyTitlePaint = Paint(bodyBoldPaint).apply {
                color = if (hasSevere) Color.rgb(175, 20, 20) else Color.rgb(25, 38, 42)
            }

            val allergyLines = if (allergies.isEmpty()) {
                listOf(
                    if (profile.nkdaConfirmed) "NKDA — No Known Drug Allergies (patient-confirmed)"
                    else "Allergies: Not Recorded"
                )
            } else {
                allergies.map { a ->
                    val sev = if (a.severity == "SEVERE") "[SEVERE] " else "[${a.severity.lowercase().replaceFirstChar { it.uppercase() }}] "
                    val react = if (a.reaction.isNotBlank()) " — ${a.reaction}" else ""
                    "$sev${a.allergen} (${a.category.lowercase()})$react"
                }
            }
            val boxHeight = 16f + allergyLines.size * 11.5f
            ensureSpace(boxHeight + 8f)
            canvas.drawRect(margin, y, pageW - margin, y + boxHeight, boxBg)
            canvas.drawRect(margin, y, pageW - margin, y + boxHeight, boxStroke)
            canvas.drawText("ALLERGIES & ADVERSE REACTIONS", margin + 8f, y + 11f, allergyTitlePaint)
            var ay = y + 22f
            for (line in allergyLines) {
                val p = if (line.startsWith("[SEVERE]")) allergyTitlePaint else bodyPaint
                canvas.drawText(truncateToWidth(line, p, contentW - 16f), margin + 8f, ay, p)
                ay += 11.5f
            }
            y += boxHeight + 8f
        }

        // 4. Active Conditions & Surgical History
        if (config.includeConditions) {
            val activeConds = conditions.filter { it.status != "RESOLVED" || it.isProcedure }
            drawSectionHeader("Active Conditions & Key Procedures")
            if (activeConds.isEmpty()) {
                canvas.drawText("No active conditions or procedures recorded.", margin, y + 8f, subtitlePaint)
                y += 14f
            } else {
                for (c in activeConds.take(10)) {
                    ensureSpace(13f)
                    val tag = if (c.isProcedure) "Procedure" else c.status.replace("_", " ").lowercase().replaceFirstChar { it.uppercase() }
                    val icd = if (c.icd10Code.isNotBlank()) " [${c.icd10Code}]" else ""
                    val dateStr = c.onsetDate?.let { " • ${shortDateFmt.format(Date(it))}" } ?: ""
                    val line = "• ${c.name}$icd ($tag)$dateStr"
                    canvas.drawText(truncateToWidth(line, bodyPaint, contentW), margin, y + 8f, bodyPaint)
                    y += 12f
                }
            }
        }

        // 5. Active Medications & Supplements Table
        if (config.includeMedications) {
            val activeMeds = medications.filter { it.isActive }
            drawSectionHeader("Current Medications & Supplements (${activeMeds.size})")
            if (activeMeds.isEmpty()) {
                canvas.drawText("No active medications or supplements recorded.", margin, y + 8f, subtitlePaint)
                y += 14f
            } else {
                // Table header
                ensureSpace(16f)
                val colMed = margin
                val colDose = margin + contentW * 0.36f
                val colFreq = margin + contentW * 0.56f
                val colStart = margin + contentW * 0.80f
                canvas.drawText("Medication / Supplement", colMed, y + 8f, bodyBoldPaint)
                canvas.drawText("Dose", colDose, y + 8f, bodyBoldPaint)
                canvas.drawText("Schedule", colFreq, y + 8f, bodyBoldPaint)
                canvas.drawText("Started", colStart, y + 8f, bodyBoldPaint)
                y += 12f
                canvas.drawLine(margin, y, pageW - margin, y, rulePaint)
                y += 4f

                for (m in activeMeds.take(14)) {
                    ensureSpace(13f)
                    val catBadge = if (m.category == "SUPPLEMENT") " (Supp)" else ""
                    canvas.drawText(truncateToWidth("${m.name}$catBadge", bodyPaint, contentW * 0.34f), colMed, y + 8f, bodyPaint)
                    canvas.drawText(truncateToWidth("${m.dosage} ${m.unit}", monoPaint, contentW * 0.19f), colDose, y + 8f, monoPaint)
                    canvas.drawText(truncateToWidth(m.frequency, bodyPaint, contentW * 0.23f), colFreq, y + 8f, bodyPaint)
                    canvas.drawText(shortDateFmt.format(Date(m.startDate)), colStart, y + 8f, monoPaint)
                    y += 12.5f
                }
            }
        }

        // 6. Key & Recent Abnormal Lab Trends with Inline Vector Mini-Sparklines
        if (config.includeLabs) {
            val grouped = labResults.groupBy { it.biomarkerId }
                .mapNotNull { (bioId, list) ->
                    val def = definitionsById[bioId] ?: return@mapNotNull null
                    val sorted = list.sortedByDescending { it.collectedAt }
                    val latest = sorted.first()
                    val pref = prefsById[bioId]
                    val include = when (config.labSelection) {
                        SummaryLabSelection.ABNORMAL_ONLY -> BiomarkerFlag.fromString(latest.flagStatus).isAbnormal
                        SummaryLabSelection.PINNED_BIOMARKERS -> pref?.isPinned == true
                        SummaryLabSelection.ALL_RECENT -> true
                    }
                    if (!include) null else Triple(def, pref, sorted)
                }
                .sortedByDescending { (_, _, list) -> list.first().collectedAt }
                .take(12)

            drawSectionHeader("Key Biomarker Trends — ${config.labSelection.label} (${grouped.size})")
            if (grouped.isEmpty()) {
                canvas.drawText("No lab results matching selected filter.", margin, y + 8f, subtitlePaint)
                y += 14f
            } else {
                ensureSpace(16f)
                val cName = margin
                val cLatest = margin + contentW * 0.30f
                val cPrev = margin + contentW * 0.50f
                val cRef = margin + contentW * 0.69f
                val cSpark = margin + contentW * 0.85f
                val sparkW = contentW * 0.14f

                canvas.drawText("Biomarker", cName, y + 8f, bodyBoldPaint)
                canvas.drawText("Latest Result", cLatest, y + 8f, bodyBoldPaint)
                canvas.drawText("Prior Values", cPrev, y + 8f, bodyBoldPaint)
                canvas.drawText("Lab Ref", cRef, y + 8f, bodyBoldPaint)
                canvas.drawText("Trend", cSpark, y + 8f, bodyBoldPaint)
                y += 12f
                canvas.drawLine(margin, y, pageW - margin, y, rulePaint)
                y += 4f

                for ((def, pref, historyDesc) in grouped) {
                    ensureSpace(18f)
                    val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, profile.preferredUnitSystem, pref)
                    val latest = historyDesc.first()
                    val latestDisp = UnitConversionEngine.formatResultForDisplay(latest, def, targetUnit)
                    val flag = BiomarkerFlag.fromString(latest.flagStatus)

                    val flagSuffix = when (flag) {
                        BiomarkerFlag.HIGH, BiomarkerFlag.CRITICAL_HIGH -> " ▲"
                        BiomarkerFlag.LOW, BiomarkerFlag.CRITICAL_LOW -> " ▼"
                        else -> ""
                    }
                    val latestPaint = if (flag.isAbnormal) {
                        Paint(monoBoldPaint).apply { color = Color.rgb(175, 24, 24) }
                    } else monoBoldPaint

                    canvas.drawText(truncateToWidth(def.name, bodyPaint, contentW * 0.29f), cName, y + 10f, bodyPaint)
                    canvas.drawText(
                        truncateToWidth("${latestDisp.formattedValue} $targetUnit$flagSuffix", latestPaint, contentW * 0.19f),
                        cLatest,
                        y + 10f,
                        latestPaint
                    )

                    val priors = historyDesc.drop(1).take(2).joinToString(" | ") { prev ->
                        val d = UnitConversionEngine.formatResultForDisplay(prev, def, targetUnit)
                        "${d.formattedValue} (${tinyDateFmt.format(Date(prev.collectedAt))})"
                    }.ifBlank { "—" }
                    canvas.drawText(truncateToWidth(priors, monoPaint, contentW * 0.18f), cPrev, y + 10f, monoPaint)

                    val lowDisp = latest.labRefLowCanonical?.let {
                        UnitConversionEngine.formatDecimal(UnitConversionEngine.fromCanonical(it, targetUnit, def), def.decimalPrecision)
                    }
                    val highDisp = latest.labRefHighCanonical?.let {
                        UnitConversionEngine.formatDecimal(UnitConversionEngine.fromCanonical(it, targetUnit, def), def.decimalPrecision)
                    }
                    val refText = when {
                        lowDisp != null && highDisp != null -> "$lowDisp–$highDisp"
                        highDisp != null -> "<$highDisp"
                        lowDisp != null -> ">$lowDisp"
                        else -> "—"
                    }
                    canvas.drawText(truncateToWidth(refText, monoPaint, contentW * 0.15f), cRef, y + 10f, monoPaint)

                    // Draw inline vector mini-sparkline directly on PDF Canvas!
                    val chronNumeric = historyDesc.reversed().mapNotNull { it.canonicalValue }
                    drawPdfSparkline(
                        canvas = canvas,
                        left = cSpark,
                        top = y + 2f,
                        width = sparkW,
                        height = 12f,
                        values = chronNumeric,
                        refLow = latest.labRefLowCanonical,
                        refHigh = latest.labRefHighCanonical,
                        isAbnormal = flag.isAbnormal
                    )
                    y += 17f
                }
            }
        }

        // 7. Recent Specialist Visits
        if (config.includeRecentVisits && visits.isNotEmpty()) {
            drawSectionHeader("Recent Clinical Encounters")
            for (v in visits.take(4)) {
                ensureSpace(15f)
                val spec = if (v.specialty.isNotBlank()) " (${v.specialty})" else ""
                val complaint = if (v.chiefComplaint.isNotBlank()) " — ${v.chiefComplaint}" else ""
                val line = "${shortDateFmt.format(Date(v.visitDate))} • ${v.clinicianName}$spec$complaint"
                canvas.drawText(truncateToWidth(line, bodyPaint, contentW), margin, y + 8f, bodyPaint)
                y += 13f
            }
        }

        drawFooter(canvas, pageNum)
        doc.finishPage(currentPage)

        val baos = ByteArrayOutputStream()
        doc.writeTo(baos)

        return GeneratedSummaryPdf(
            pdfBytes = baos.toByteArray(),
            pageCount = pageNum,
            overflowedSinglePage = pageNum > 1
        )
        } finally {
            doc.close()
        }
    }

    private fun drawPdfSparkline(
        canvas: Canvas,
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        values: List<Double>,
        refLow: Double?,
        refHigh: Double?,
        isAbnormal: Boolean
    ) {
        if (values.isEmpty()) return
        val allBounds = buildList {
            addAll(values)
            if (refLow != null) add(refLow)
            if (refHigh != null) add(refHigh)
        }
        val minVal = allBounds.min()
        val maxVal = allBounds.max()
        val range = (maxVal - minVal).takeIf { it > 1e-6 } ?: 1.0

        fun yFor(v: Double): Float {
            val norm = ((v - minVal) / range).toFloat().coerceIn(0f, 1f)
            return top + height - (norm * height)
        }

        // Subtle reference band fill
        if (refLow != null && refHigh != null) {
            val bandPaint = Paint().apply {
                color = Color.rgb(232, 241, 241)
                style = Paint.Style.FILL
            }
            canvas.drawRect(left, yFor(refHigh), left + width, yFor(refLow), bandPaint)
        }

        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (isAbnormal) Color.rgb(180, 35, 35) else Color.rgb(11, 110, 110)
            strokeWidth = 1.2f
            style = Paint.Style.STROKE
        }
        val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = linePaint.color
            style = Paint.Style.FILL
        }

        if (values.size == 1) {
            canvas.drawCircle(left + width / 2f, yFor(values[0]), 2.0f, dotPaint)
            return
        }

        val path = Path()
        val step = width / (values.size - 1).coerceAtLeast(1)
        values.forEachIndexed { idx, v ->
            val px = left + idx * step
            val py = yFor(v)
            if (idx == 0) path.moveTo(px, py) else path.lineTo(px, py)
        }
        canvas.drawPath(path, linePaint)
        // Highlight latest point
        canvas.drawCircle(left + width, yFor(values.last()), 2.0f, dotPaint)
    }

    private fun truncateToWidth(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 3 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }
}

/**
 * Offline Android PrintManager adapter for direct Wi-Fi Direct / USB / Mopria printing
 * with zero app network permissions.
 */
class BioCodexPrintAdapter(
    private val context: Context,
    private val jobName: String,
    private val pdfBytes: ByteArray
) : PrintDocumentAdapter() {

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("$jobName.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(PrintDocumentInfo.PAGE_COUNT_UNKNOWN)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        try {
            FileOutputStream(destination.fileDescriptor).use { out ->
                out.write(pdfBytes)
                out.flush()
            }
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: Exception) {
            callback.onWriteFailed(e.message)
        }
    }
}
