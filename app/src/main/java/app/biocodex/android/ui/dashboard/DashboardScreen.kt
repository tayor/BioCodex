package app.biocodex.android.ui.dashboard

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.biocodex.android.core.crypto.VaultMeta
import app.biocodex.android.core.database.*
import app.biocodex.android.core.domain.BiomarkerFlag
import app.biocodex.android.core.domain.UnitConversionEngine
import app.biocodex.android.ui.components.BiomarkerStatusBadge
import app.biocodex.android.ui.components.InlineSparklineCanvas
import app.biocodex.android.ui.theme.ClinicalCompactValueStyle
import app.biocodex.android.ui.theme.ClinicalValueTextStyle
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

@Composable
fun DashboardScreen(
    profile: ProfileEntity?,
    vaultMeta: VaultMeta?,
    allergies: List<AllergyEntity>,
    medications: List<MedicationEntity>,
    labResults: List<LabResultWithSession>,
    definitions: List<BiomarkerDefinitionEntity>,
    prefs: List<BiomarkerProfilePrefEntity>,
    documents: List<MedicalDocumentEntity>,
    onOpenBiomarker: (String) -> Unit,
    onOpenDoctorSummary: () -> Unit,
    onOpenLabEntry: () -> Unit,
    onOpenSettingsBackup: () -> Unit,
    onOpenCompare: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clinicalColors = LocalClinicalColors.current
    val defsById = remember(definitions) { definitions.associateBy { it.id } }
    val prefsById = remember(prefs) { prefs.associateBy { it.biomarkerId } }
    val unitSystem = profile?.preferredUnitSystem ?: "US_CONVENTIONAL"

    val groupedByBio = remember(labResults) {
        labResults.groupBy { it.biomarkerId }.mapValues { (_, list) ->
            list.sortedByDescending { it.collectedAt }
        }
    }

    val pinnedIds = remember(prefs, groupedByBio) {
        val explicit = prefs.filter { it.isPinned }.map { it.biomarkerId }
        if (explicit.isNotEmpty()) explicit else groupedByBio.keys.take(4)
    }

    val abnormalRecent = remember(groupedByBio) {
        groupedByBio.values
            .map { it.first() }
            .filter { BiomarkerFlag.fromString(it.flagStatus).isAbnormal }
            .sortedByDescending { it.collectedAt }
    }

    val severeAllergies = remember(allergies) { allergies.filter { it.severity == "SEVERE" } }
    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // 1. Severe Allergy Clinical Banner
        if (severeAllergies.isNotEmpty()) {
            item {
                Surface(
                    color = clinicalColors.criticalContainer,
                    border = BorderStroke(1.dp, clinicalColors.critical.copy(alpha = 0.55f)),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Filled.WarningAmber,
                            contentDescription = "Severe Allergy Alert",
                            tint = clinicalColors.critical
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "SEVERE ALLERGY ALERT",
                                style = MaterialTheme.typography.labelLarge,
                                color = clinicalColors.critical
                            )
                            Text(
                                severeAllergies.joinToString(" • ") {
                                    if (it.reaction.isNotBlank()) "${it.allergen} (${it.reaction})" else it.allergen
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = clinicalColors.critical
                            )
                        }
                    }
                }
            }
        }

        // 2. Hero Doctor Visit Summary CTA + Vault Posture Card
        item {
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    MaterialTheme.colorScheme.tertiary.copy(alpha = 0.06f)
                                )
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.WifiOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        "Air-Gapped Vault",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        "${medications.count { it.isActive }} Meds",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    shape = RoundedCornerShape(999.dp)
                                ) {
                                    Text(
                                        "${documents.size} Docs",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                "Doctor Visit Clinical Brief",
                                style = MaterialTheme.typography.titleLarge
                            )
                            Text(
                                "Generate a crisp, printable 1-page offline PDF with allergies, active medications, conditions, and inline biomarker sparklines.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = onOpenDoctorSummary,
                                modifier = Modifier
                                    .weight(1.3f)
                                    .height(48.dp)
                                    .testTag("dashboard_summary_pdf_button")
                            ) {
                                Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Generate PDF")
                            }
                            OutlinedButton(
                                onClick = onOpenLabEntry,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dashboard_log_labs_button")
                            ) {
                                Icon(Icons.Filled.AddChart, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Log Labs")
                            }
                        }
                    }
                }
            }
        }

        // 3. Backup Health Freshness Indicator
        item {
            val lastBackup = vaultMeta?.lastBackupTimestamp ?: 0L
            val pendingRecs = vaultMeta?.recordsSinceLastBackup ?: 0
            val backupStatusText = if (lastBackup == 0L) {
                "No encrypted .biocodex backup exported yet ($pendingRecs unsaved changes)"
            } else {
                val days = ((System.currentTimeMillis() - lastBackup) / 86_400_000L).coerceAtLeast(0)
                "Last encrypted backup: ${if (days == 0L) "Today" else "$days day(s) ago"} • $pendingRecs new record(s)"
            }
            val needsBackup = lastBackup == 0L || pendingRecs >= 5

            Surface(
                color = if (needsBackup) clinicalColors.warningContainer.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(onClick = onOpenSettingsBackup)
                    .testTag("backup_health_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        if (needsBackup) Icons.Outlined.Backup else Icons.Outlined.VerifiedUser,
                        contentDescription = null,
                        tint = if (needsBackup) clinicalColors.warning else clinicalColors.optimal,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        backupStatusText,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Open backup settings",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 4. Pinned Biomarkers Watchlist Grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Pinned Biomarkers", style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = onOpenCompare) {
                    Icon(Icons.AutoMirrored.Outlined.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Compare")
                }
            }
        }

        if (pinnedIds.isEmpty()) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Outlined.Biotech,
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text("No Biomarkers Tracked Yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Log your first lab panel or import a digital PDF report to see longitudinal sparklines here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            val rows = pinnedIds.chunked(2)
            items(rows) { pair ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    pair.forEach { bioId ->
                        val def = defsById[bioId]
                        val historyDesc = groupedByBio[bioId].orEmpty()
                        val pref = prefsById[bioId]
                        if (def != null) {
                            PinnedBiomarkerCard(
                                def = def,
                                pref = pref,
                                historyDesc = historyDesc,
                                unitSystem = unitSystem,
                                onClick = { onOpenBiomarker(bioId) },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }

        // 5. Attention / Out of Range Feed
        item {
            Spacer(Modifier.height(4.dp))
            Text(
                "Attention / Out of Range (${abnormalRecent.size})",
                style = MaterialTheme.typography.titleMedium
            )
        }

        if (abnormalRecent.isEmpty()) {
            item {
                Surface(
                    color = clinicalColors.optimalContainer.copy(alpha = 0.55f),
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.CheckCircleOutline, contentDescription = null, tint = clinicalColors.optimal)
                        Text(
                            if (labResults.isEmpty()) "All clear — log lab results to monitor reference intervals."
                            else "All most-recent biomarkers are within lab reference intervals.",
                            style = MaterialTheme.typography.bodySmall,
                            color = clinicalColors.optimal
                        )
                    }
                }
            }
        } else {
            items(abnormalRecent, key = { it.resultId }) { res ->
                val def = defsById[res.biomarkerId] ?: return@items
                val pref = prefsById[res.biomarkerId]
                val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, unitSystem, pref)
                val disp = UnitConversionEngine.formatResultForDisplay(res, def, targetUnit)
                val flag = BiomarkerFlag.fromString(res.flagStatus)

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBiomarker(def.id) }
                        .testTag("abnormal_card_${def.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(def.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "${dateFmt.format(Date(res.collectedAt))} • ${res.labFacility.ifBlank { "Lab" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                "${disp.formattedValue} ${disp.displayUnit}",
                                style = ClinicalCompactValueStyle
                            )
                            Spacer(Modifier.height(3.dp))
                            BiomarkerStatusBadge(flag = flag)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PinnedBiomarkerCard(
    def: BiomarkerDefinitionEntity,
    pref: BiomarkerProfilePrefEntity?,
    historyDesc: List<LabResultWithSession>,
    unitSystem: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val clinicalColors = LocalClinicalColors.current
    val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, unitSystem, pref)
    val latest = historyDesc.firstOrNull()
    val previous = historyDesc.getOrNull(1)
    val disp = latest?.let { UnitConversionEngine.formatResultForDisplay(it, def, targetUnit) }
    val flag = latest?.let { BiomarkerFlag.fromString(it.flagStatus) } ?: BiomarkerFlag.UNKNOWN

    val deltaText = remember(latest, previous) {
        val cur = latest?.canonicalValue
        val prev = previous?.canonicalValue
        if (cur != null && prev != null && abs(prev) > 1e-6) {
            val pct = ((cur - prev) / abs(prev)) * 100.0
            val sign = if (pct >= 0) "+" else ""
            "$sign${pct.toInt()}%"
        } else null
    }

    val sparkColor = when (flag) {
        BiomarkerFlag.OPTIMAL -> clinicalColors.optimal
        BiomarkerFlag.HIGH, BiomarkerFlag.LOW -> clinicalColors.warning
        BiomarkerFlag.CRITICAL_HIGH, BiomarkerFlag.CRITICAL_LOW -> clinicalColors.critical
        else -> MaterialTheme.colorScheme.primary
    }

    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier
            .clickable(onClick = onClick)
            .testTag("pinned_card_${def.id}")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                def.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        disp?.formattedValue ?: "—",
                        style = ClinicalValueTextStyle,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        targetUnit,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(bottom = 3.dp)
                    )
                }
                deltaText?.let {
                    Text(
                        it,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            InlineSparklineCanvas(
                values = historyDesc.reversed().mapNotNull { it.canonicalValue },
                refLow = latest?.labRefLowCanonical,
                refHigh = latest?.labRefHighCanonical,
                lineColor = sparkColor,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
            )

            BiomarkerStatusBadge(flag = flag)
        }
    }
}
