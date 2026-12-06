package app.biocodex.android.ui.history

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.biocodex.android.core.database.*
import app.biocodex.android.ui.BioCodexViewModel
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

private data class TimelineItem(
    val id: String,
    val timestamp: Long,
    val badge: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

@Composable
fun HistoryScreen(
    profile: ProfileEntity?,
    medications: List<MedicationEntity>,
    allergies: List<AllergyEntity>,
    conditions: List<ConditionEntity>,
    vaccinations: List<VaccinationEntity>,
    visits: List<DoctorVisitEntity>,
    labSessions: List<LabSessionEntity>,
    documents: List<MedicalDocumentEntity>,
    viewModel: BioCodexViewModel,
    modifier: Modifier = Modifier
) {
    val tabs = listOf("Timeline", "Medications", "Allergies", "Conditions", "Visits", "Vaccines")
    var selectedTab by remember { mutableIntStateOf(0) }

    var showAddMed by remember { mutableStateOf(false) }
    var showAddAllergy by remember { mutableStateOf(false) }
    var showAddCondition by remember { mutableStateOf(false) }
    var showAddVisit by remember { mutableStateOf(false) }
    var showAddVaccine by remember { mutableStateOf(false) }

    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }
    val clinicalColors = LocalClinicalColors.current

    Column(modifier = modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            tabs.forEachIndexed { idx, label ->
                FilterChip(
                    selected = selectedTab == idx,
                    onClick = { selectedTab = idx },
                    label = { Text(label) },
                    modifier = Modifier.testTag("history_tab_${label.lowercase()}")
                )
            }
        }

        when (selectedTab) {
            // 0. Unified Chronological Clinical Timeline
            0 -> {
                val timeline = remember(medications, conditions, vaccinations, visits, labSessions, documents) {
                    buildList {
                        visits.forEach { v ->
                            add(TimelineItem("v_${v.id}", v.visitDate, "Visit", v.clinicianName, "${v.specialty} • ${v.chiefComplaint}".trim(' ', '•'), Icons.Outlined.MedicalServices))
                        }
                        labSessions.forEach { s ->
                            add(TimelineItem("l_${s.id}", s.collectedAt, "Lab Panel", s.labFacility.ifBlank { "Laboratory Report" }, "${s.fastingStatus.replace("_", " ")} • ${s.orderingPhysician}".trim(' ', '•'), Icons.Outlined.Biotech))
                        }
                        medications.forEach { m ->
                            add(TimelineItem("m_${m.id}", m.startDate, if (m.isActive) "Active Med" else "Past Med", "${m.name} ${m.dosage}${m.unit}", "${m.frequency} • ${m.reason}".trim(' ', '•'), Icons.Outlined.Medication))
                        }
                        conditions.forEach { c ->
                            add(TimelineItem("c_${c.id}", c.onsetDate ?: 0L, if (c.isProcedure) "Procedure" else "Condition", c.name, "${c.status} ${if (c.icd10Code.isNotBlank()) "[${c.icd10Code}]" else ""}".trim(), Icons.AutoMirrored.Outlined.Assignment))
                        }
                        vaccinations.forEach { v ->
                            add(TimelineItem("vac_${v.id}", v.administeredDate, "Vaccine", v.vaccineName, "${v.doseNumber} • ${v.facility}".trim(' ', '•'), Icons.Outlined.Vaccines))
                        }
                        documents.forEach { d ->
                            add(TimelineItem("d_${d.id}", d.documentDate, d.docType.replace("_", " "), d.title, d.facilityOrDoctor.ifBlank { "Encrypted Vault Attachment" }, Icons.Outlined.Description))
                        }
                    }.sortedByDescending { it.timestamp }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (timeline.isEmpty()) {
                        item { EmptyHistoryCard("No clinical events yet", "Add medications, visits, conditions, labs, or documents to build your unified longitudinal timeline.") }
                    } else {
                        items(timeline, key = { it.id }) { ev ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer,
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(ev.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(ev.badge.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                            if (ev.timestamp > 0L) {
                                                Text(dateFmt.format(Date(ev.timestamp)), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Text(ev.title, style = MaterialTheme.typography.titleSmall)
                                        if (ev.subtitle.isNotBlank()) {
                                            Text(ev.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1. Medications & Supplements (Active vs Historical + Chart Overlay toggle)
            1 -> {
                val activeMeds = medications.filter { it.isActive }
                val historicalMeds = medications.filter { !it.isActive }
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        SectionActionHeader("Active Medications & Supplements (${activeMeds.size})", "Add Med") { showAddMed = true }
                    }
                    if (activeMeds.isEmpty()) {
                        item { EmptyHistoryCard("No active medications", "Track prescriptions, OTC meds, and supplements with start dates projected onto biomarker charts.") }
                    } else {
                        items(activeMeds, key = { it.id }) { m ->
                            MedicationCard(
                                med = m,
                                dateFmt = dateFmt,
                                onToggleActive = { viewModel.saveMedication(m.copy(isActive = false, endDate = System.currentTimeMillis())) },
                                onToggleChart = { viewModel.saveMedication(m.copy(showOnCharts = !m.showOnCharts)) },
                                onDelete = { viewModel.deleteMedication(m.id) }
                            )
                        }
                    }
                    if (historicalMeds.isNotEmpty()) {
                        item {
                            Spacer(Modifier.height(6.dp))
                            Text("Historical / Discontinued (${historicalMeds.size})", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        items(historicalMeds, key = { it.id }) { m ->
                            MedicationCard(
                                med = m,
                                dateFmt = dateFmt,
                                onToggleActive = { viewModel.saveMedication(m.copy(isActive = true, endDate = null)) },
                                onToggleChart = { viewModel.saveMedication(m.copy(showOnCharts = !m.showOnCharts)) },
                                onDelete = { viewModel.deleteMedication(m.id) }
                            )
                        }
                    }
                }
            }

            // 2. Allergies & Adverse Reactions
            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        SectionActionHeader("Allergies & Adverse Reactions (${allergies.size})", "Add Allergy") { showAddAllergy = true }
                    }
                    if (allergies.isEmpty()) {
                        item {
                            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Confirm NKDA (No Known Drug Allergies)", style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Prints explicitly as 'NKDA' on your Doctor Visit Summary PDF.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = profile?.nkdaConfirmed == true,
                                        onCheckedChange = { viewModel.toggleNkdaConfirmed(it) }
                                    )
                                }
                            }
                        }
                    } else {
                        items(allergies, key = { it.id }) { a ->
                            val isSevere = a.severity == "SEVERE"
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSevere) clinicalColors.criticalContainer.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.surface
                                ),
                                border = BorderStroke(
                                    1.dp,
                                    if (isSevere) clinicalColors.critical.copy(alpha = 0.6f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(a.allergen, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                            Surface(
                                                color = if (isSevere) clinicalColors.critical else clinicalColors.warningContainer,
                                                shape = RoundedCornerShape(6.dp)
                                            ) {
                                                Text(
                                                    a.severity,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = if (isSevere) MaterialTheme.colorScheme.onError else clinicalColors.warning
                                                )
                                            }
                                        }
                                        Text("${a.category} • ${a.verificationStatus}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (a.reaction.isNotBlank()) {
                                            Text("Reaction: ${a.reaction}", style = MaterialTheme.typography.bodySmall)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deleteAllergy(a.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete allergy")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 3. Conditions & Procedures
            3 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        SectionActionHeader("Conditions & Procedures (${conditions.size})", "Add Entry") { showAddCondition = true }
                    }
                    if (conditions.isEmpty()) {
                        item { EmptyHistoryCard("No conditions recorded", "Log chronic diagnoses, ICD-10 codes, or past surgical procedures.") }
                    } else {
                        items(conditions, key = { it.id }) { c ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            buildString {
                                                append(if (c.isProcedure) "Procedure" else c.status.replace("_", " "))
                                                if (c.icd10Code.isNotBlank()) append(" • ICD-10: ${c.icd10Code}")
                                                c.onsetDate?.let { append(" • ${dateFmt.format(Date(it))}") }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        if (c.diagnosingPhysician.isNotBlank()) {
                                            Text(c.diagnosingPhysician, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    IconButton(onClick = { viewModel.deleteCondition(c.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete condition")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 4. Doctor Visits
            4 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        SectionActionHeader("Doctor Visits & Encounters (${visits.size})", "Log Visit") { showAddVisit = true }
                    }
                    if (visits.isEmpty()) {
                        item { EmptyHistoryCard("No doctor visits logged", "Record specialist encounters, chief complaints, action items, and follow-up notes.") }
                    } else {
                        items(visits, key = { it.id }) { v ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(dateFmt.format(Date(v.visitDate)), fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Text("${v.clinicianName}${if (v.specialty.isNotBlank()) " • ${v.specialty}" else ""}", style = MaterialTheme.typography.titleSmall)
                                        if (v.clinic.isNotBlank()) Text(v.clinic, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (v.chiefComplaint.isNotBlank()) Text("Reason: ${v.chiefComplaint}", style = MaterialTheme.typography.bodySmall)
                                        if (v.notes.isNotBlank()) Text(v.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { viewModel.deleteVisit(v.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete visit")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Vaccinations
            5 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        SectionActionHeader("Immunizations & Vaccines (${vaccinations.size})", "Add Vaccine") { showAddVaccine = true }
                    }
                    if (vaccinations.isEmpty()) {
                        item { EmptyHistoryCard("No vaccinations logged", "Maintain lifelong immunization dates, dose numbers, lot numbers, and facilities.") }
                    } else {
                        items(vaccinations, key = { it.id }) { v ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                        Text(v.vaccineName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "${dateFmt.format(Date(v.administeredDate))}${if (v.doseNumber.isNotBlank()) " • ${v.doseNumber}" else ""}",
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        val meta = listOf(v.manufacturer, v.lotNumber.takeIf { it.isNotBlank() }?.let { "Lot $it" }, v.facility)
                                            .filterNotNull().filter { it.isNotBlank() }.joinToString(" • ")
                                        if (meta.isNotBlank()) Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(onClick = { viewModel.deleteVaccination(v.id) }) {
                                        Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete vaccine")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    val activeProfileId = profile?.id ?: return

    if (showAddMed) {
        AddMedicationDialog(
            profileId = activeProfileId,
            onDismiss = { showAddMed = false },
            onSave = { viewModel.saveMedication(it); showAddMed = false }
        )
    }
    if (showAddAllergy) {
        AddAllergyDialog(
            profileId = activeProfileId,
            onDismiss = { showAddAllergy = false },
            onSave = { viewModel.saveAllergy(it); showAddAllergy = false }
        )
    }
    if (showAddCondition) {
        AddConditionDialog(
            profileId = activeProfileId,
            onDismiss = { showAddCondition = false },
            onSave = { viewModel.saveCondition(it); showAddCondition = false }
        )
    }
    if (showAddVisit) {
        AddVisitDialog(
            profileId = activeProfileId,
            onDismiss = { showAddVisit = false },
            onSave = { viewModel.saveVisit(it); showAddVisit = false }
        )
    }
    if (showAddVaccine) {
        AddVaccineDialog(
            profileId = activeProfileId,
            onDismiss = { showAddVaccine = false },
            onSave = { viewModel.saveVaccination(it); showAddVaccine = false }
        )
    }
}

@Composable
private fun SectionActionHeader(title: String, buttonText: String, onAdd: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        FilledTonalButton(onClick = onAdd) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(Modifier.width(4.dp))
            Text(buttonText)
        }
    }
}

@Composable
private fun EmptyHistoryCard(title: String, subtitle: String) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun MedicationCard(
    med: MedicationEntity,
    dateFmt: SimpleDateFormat,
    onToggleActive: () -> Unit,
    onToggleChart: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("${med.name} • ${med.dosage} ${med.unit}", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "${med.frequency} • ${med.category.lowercase().replaceFirstChar { it.uppercase() }} • Started ${dateFmt.format(Date(med.startDate))}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (med.reason.isNotBlank()) {
                        Text("Indication: ${med.reason}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete medication")
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = med.showOnCharts,
                    onClick = onToggleChart,
                    label = { Text("Overlay on Charts", style = MaterialTheme.typography.labelSmall) }
                )
                OutlinedButton(onClick = onToggleActive) {
                    Text(if (med.isActive) "Mark Stopped" else "Reactivate", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

@Composable
private fun AddMedicationDialog(profileId: String, onDismiss: () -> Unit, onSave: (MedicationEntity) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dosage by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf("mg") }
    var frequency by remember { mutableStateOf("Once daily") }
    var category by remember { mutableStateOf("PRESCRIPTION") }
    var reason by remember { mutableStateOf("") }
    var showOnCharts by remember { mutableStateOf(true) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Medication / Supplement") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = dosage, onValueChange = { dosage = it }, label = { Text("Dose") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = unit, onValueChange = { unit = it }, label = { Text("Unit") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = frequency, onValueChange = { frequency = it }, label = { Text("Frequency / Schedule") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("PRESCRIPTION" to "Rx", "OTC" to "OTC", "SUPPLEMENT" to "Supplement").forEach { (k, lbl) ->
                        FilterChip(selected = category == k, onClick = { category = k }, label = { Text(lbl) })
                    }
                }
                OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Reason / Condition") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showOnCharts, onCheckedChange = { showOnCharts = it })
                    Text("Overlay start date on biomarker charts", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        MedicationEntity(
                            id = UUID.randomUUID().toString(), profileId = profileId,
                            name = name.trim(), dosage = dosage.trim(), unit = unit.trim(),
                            frequency = frequency.trim(), category = category,
                            startDate = System.currentTimeMillis(), isActive = true,
                            reason = reason.trim(), showOnCharts = showOnCharts
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddAllergyDialog(profileId: String, onDismiss: () -> Unit, onSave: (AllergyEntity) -> Unit) {
    var allergen by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("DRUG") }
    var reaction by remember { mutableStateOf("") }
    var severity by remember { mutableStateOf("SEVERE") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Allergy / Adverse Reaction") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = allergen, onValueChange = { allergen = it }, label = { Text("Allergen (e.g., Penicillin, Peanuts)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("DRUG" to "Drug", "FOOD" to "Food", "ENVIRONMENTAL" to "Env").forEach { (k, lbl) ->
                        FilterChip(selected = category == k, onClick = { category = k }, label = { Text(lbl) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("MILD" to "Mild", "MODERATE" to "Moderate", "SEVERE" to "Severe").forEach { (k, lbl) ->
                        FilterChip(selected = severity == k, onClick = { severity = k }, label = { Text(lbl) })
                    }
                }
                OutlinedTextField(value = reaction, onValueChange = { reaction = it }, label = { Text("Manifestation (e.g., Anaphylaxis, Hives)") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        AllergyEntity(
                            id = UUID.randomUUID().toString(), profileId = profileId,
                            allergen = allergen.trim(), category = category,
                            reaction = reaction.trim(), severity = severity
                        )
                    )
                },
                enabled = allergen.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddConditionDialog(profileId: String, onDismiss: () -> Unit, onSave: (ConditionEntity) -> Unit) {
    var name by remember { mutableStateOf("") }
    var icd10 by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("ACTIVE") }
    var isProcedure by remember { mutableStateOf(false) }
    var physician by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Condition or Procedure") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !isProcedure, onClick = { isProcedure = false }, label = { Text("Diagnosis") })
                    FilterChip(selected = isProcedure, onClick = { isProcedure = true }, label = { Text("Surgery / Procedure") })
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Name") }, singleLine = true)
                OutlinedTextField(value = icd10, onValueChange = { icd10 = it }, label = { Text("ICD-10 Code (Optional)") }, singleLine = true)
                if (!isProcedure) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("ACTIVE" to "Active", "IN_REMISSION" to "Remission", "RESOLVED" to "Resolved").forEach { (k, lbl) ->
                            FilterChip(selected = status == k, onClick = { status = k }, label = { Text(lbl) })
                        }
                    }
                }
                OutlinedTextField(value = physician, onValueChange = { physician = it }, label = { Text("Physician / Surgeon") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        ConditionEntity(
                            id = UUID.randomUUID().toString(), profileId = profileId,
                            name = name.trim(), icd10Code = icd10.trim(),
                            status = if (isProcedure) "RESOLVED" else status,
                            isProcedure = isProcedure, onsetDate = System.currentTimeMillis(),
                            diagnosingPhysician = physician.trim()
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddVisitDialog(profileId: String, onDismiss: () -> Unit, onSave: (DoctorVisitEntity) -> Unit) {
    var clinician by remember { mutableStateOf("") }
    var specialty by remember { mutableStateOf("") }
    var clinic by remember { mutableStateOf("") }
    var complaint by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Doctor Visit") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = clinician, onValueChange = { clinician = it }, label = { Text("Clinician Name") }, singleLine = true)
                OutlinedTextField(value = specialty, onValueChange = { specialty = it }, label = { Text("Specialty (e.g., Endocrinology)") }, singleLine = true)
                OutlinedTextField(value = clinic, onValueChange = { clinic = it }, label = { Text("Clinic / Hospital") }, singleLine = true)
                OutlinedTextField(value = complaint, onValueChange = { complaint = it }, label = { Text("Chief Complaint / Reason") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Visit Notes & Action Items") }, maxLines = 3)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        DoctorVisitEntity(
                            id = UUID.randomUUID().toString(), profileId = profileId,
                            visitDate = System.currentTimeMillis(), clinicianName = clinician.trim(),
                            specialty = specialty.trim(), clinic = clinic.trim(),
                            chiefComplaint = complaint.trim(), notes = notes.trim()
                        )
                    )
                },
                enabled = clinician.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddVaccineDialog(profileId: String, onDismiss: () -> Unit, onSave: (VaccinationEntity) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf("") }
    var lot by remember { mutableStateOf("") }
    var manufacturer by remember { mutableStateOf("") }
    var facility by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Log Vaccination") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Vaccine Name") }, singleLine = true)
                OutlinedTextField(value = dose, onValueChange = { dose = it }, label = { Text("Dose / Booster") }, singleLine = true)
                OutlinedTextField(value = manufacturer, onValueChange = { manufacturer = it }, label = { Text("Manufacturer") }, singleLine = true)
                OutlinedTextField(value = lot, onValueChange = { lot = it }, label = { Text("Lot / Batch Number") }, singleLine = true)
                OutlinedTextField(value = facility, onValueChange = { facility = it }, label = { Text("Clinic / Pharmacy") }, singleLine = true)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        VaccinationEntity(
                            id = UUID.randomUUID().toString(), profileId = profileId,
                            vaccineName = name.trim(), doseNumber = dose.trim(),
                            administeredDate = System.currentTimeMillis(),
                            lotNumber = lot.trim(), manufacturer = manufacturer.trim(),
                            facility = facility.trim()
                        )
                    )
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
