package app.biocodex.android.ui.biomarkers

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CompareArrows
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.biocodex.android.core.database.*
import app.biocodex.android.core.domain.*
import app.biocodex.android.ui.BioCodexViewModel
import app.biocodex.android.ui.LabEntryItemDraft
import app.biocodex.android.ui.components.*
import app.biocodex.android.ui.theme.ClinicalCompactValueStyle
import app.biocodex.android.ui.theme.ClinicalValueTextStyle
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BiomarkersDirectoryScreen(
    profile: ProfileEntity?,
    definitions: List<BiomarkerDefinitionEntity>,
    prefs: List<BiomarkerProfilePrefEntity>,
    labResults: List<LabResultWithSession>,
    onOpenBiomarker: (String) -> Unit,
    onOpenLabEntry: () -> Unit,
    onOpenCompare: () -> Unit,
    onCreateCustomBiomarker: (String, String, String, String, Double, Double?, Double?) -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var showOnlyLogged by remember { mutableStateOf(false) }
    var showCustomDialog by remember { mutableStateOf(false) }

    val unitSystem = profile?.preferredUnitSystem ?: "US_CONVENTIONAL"
    val prefsById = remember(prefs) { prefs.associateBy { it.biomarkerId } }
    val latestByBio = remember(labResults) {
        labResults.groupBy { it.biomarkerId }.mapValues { (_, list) ->
            list.maxByOrNull { it.collectedAt }
        }
    }

    val filtered = remember(definitions, searchQuery, selectedCategory, showOnlyLogged, latestByBio) {
        definitions.filter { def ->
            val catOk = selectedCategory == "All" || def.category == selectedCategory
            val loggedOk = !showOnlyLogged || latestByBio[def.id] != null
            val q = searchQuery.trim()
            val queryOk = q.isBlank() ||
                def.name.contains(q, ignoreCase = true) ||
                def.aliasesJson.contains(q, ignoreCase = true) ||
                (def.loincCode?.contains(q, ignoreCase = true) == true) ||
                def.category.contains(q, ignoreCase = true)
            catOk && loggedOk && queryOk
        }.sortedWith(
            compareByDescending<BiomarkerDefinitionEntity> { latestByBio[it.id] != null }
                .thenBy { it.category }
                .thenBy { it.name }
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // Search & Quick Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search ${definitions.size} biomarkers, aliases, LOINC…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("biomarker_search_input")
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = showOnlyLogged,
                    onClick = { showOnlyLogged = !showOnlyLogged },
                    label = { Text("Logged (${latestByBio.size})") },
                    leadingIcon = { Icon(Icons.Outlined.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = onOpenCompare,
                    label = { Text("Compare") },
                    leadingIcon = { Icon(Icons.AutoMirrored.Outlined.CompareArrows, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = onOpenLabEntry,
                    label = { Text("Log Panel") },
                    leadingIcon = { Icon(Icons.Outlined.AddChart, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                AssistChip(
                    onClick = { showCustomDialog = true },
                    label = { Text("+ Custom") },
                    leadingIcon = { Icon(Icons.Outlined.Science, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                (listOf("All") + BiomarkerCatalogSeed.categories).forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat) }
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(filtered, key = { it.id }) { def ->
                val latest = latestByBio[def.id]
                val pref = prefsById[def.id]
                val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, unitSystem, pref)
                val disp = latest?.let { UnitConversionEngine.formatResultForDisplay(it, def, targetUnit) }
                val flag = latest?.let { BiomarkerFlag.fromString(it.flagStatus) }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBiomarker(def.id) }
                        .testTag("biomarker_row_${def.id}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(def.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (pref?.isPinned == true) {
                                    Icon(Icons.Filled.PushPin, contentDescription = "Pinned", modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                            Text(
                                buildString {
                                    append(def.category)
                                    if (!def.loincCode.isNullOrBlank()) append(" • LOINC ${def.loincCode}")
                                    append(" • $targetUnit")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        if (disp != null && flag != null) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${disp.formattedValue} ${disp.displayUnit}", style = ClinicalCompactValueStyle)
                                Spacer(Modifier.height(2.dp))
                                BiomarkerStatusBadge(flag = flag)
                            }
                        } else {
                            Text(
                                "No results",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCustomDialog) {
        CustomBiomarkerDialog(
            onDismiss = { showCustomDialog = false },
            onCreate = { name, cat, us, si, factor, low, high ->
                onCreateCustomBiomarker(name, cat, us, si, factor, low, high)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun CustomBiomarkerDialog(
    onDismiss: () -> Unit,
    onCreate: (String, String, String, String, Double, Double?, Double?) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Coagulation & Specialty") }
    var usUnit by remember { mutableStateOf("ng/mL") }
    var siUnit by remember { mutableStateOf("ng/mL") }
    var factorText by remember { mutableStateOf("1.0") }
    var lowText by remember { mutableStateOf("") }
    var highText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Custom Biomarker") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Biomarker Name") }, singleLine = true)
                OutlinedTextField(value = category, onValueChange = { category = it }, label = { Text("Category") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = usUnit, onValueChange = { usUnit = it }, label = { Text("US Unit") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = siUnit, onValueChange = { siUnit = it }, label = { Text("SI Unit") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(
                    value = factorText,
                    onValueChange = { factorText = it },
                    label = { Text("US → SI Multiplier (1.0 if same)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lowText, onValueChange = { lowText = it }, label = { Text("Ref Low (US)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true
                    )
                    OutlinedTextField(
                        value = highText, onValueChange = { highText = it }, label = { Text("Ref High (US)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.weight(1f), singleLine = true
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(
                        name, category, usUnit, siUnit,
                        UnitConversionEngine.parseLocaleDouble(factorText) ?: 1.0,
                        UnitConversionEngine.parseLocaleDouble(lowText),
                        UnitConversionEngine.parseLocaleDouble(highText)
                    )
                },
                enabled = name.isNotBlank() && usUnit.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiomarkerDetailScreen(
    biomarkerId: String,
    profile: ProfileEntity?,
    definitions: List<BiomarkerDefinitionEntity>,
    prefs: List<BiomarkerProfilePrefEntity>,
    labResults: List<LabResultWithSession>,
    medications: List<MedicationEntity>,
    viewModel: BioCodexViewModel,
    onBack: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenDocument: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    val def = remember(definitions, biomarkerId) { definitions.firstOrNull { it.id == biomarkerId } }
    if (def == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Biomarker not found") }
        return
    }

    val pref = remember(prefs, biomarkerId) { prefs.firstOrNull { it.biomarkerId == biomarkerId } }
    val unitSystem = profile?.preferredUnitSystem ?: "US_CONVENTIONAL"
    val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, unitSystem, pref)

    val allHistoryAsc = remember(labResults, biomarkerId) {
        labResults.filter { it.biomarkerId == biomarkerId }.sortedBy { it.collectedAt }
    }

    var timeframe by remember { mutableStateOf("3Y") }
    var showLabBand by remember { mutableStateOf(true) }
    var showOptimalBand by remember { mutableStateOf(true) }
    var showMedEvents by remember { mutableStateOf(true) }
    var showOptimalDialog by remember { mutableStateOf(false) }
    var showAddResultDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val cutoff = when (timeframe) {
        "6M" -> now - 183L * 86_400_000L
        "1Y" -> now - 365L * 86_400_000L
        "3Y" -> now - 3L * 365L * 86_400_000L
        "5Y" -> now - 5L * 365L * 86_400_000L
        else -> 0L
    }

    val filteredAsc = remember(allHistoryAsc, cutoff) {
        allHistoryAsc.filter { it.collectedAt >= cutoff }
    }

    var selectedId by remember(filteredAsc) { mutableStateOf(filteredAsc.lastOrNull()?.resultId) }
    val selectedEntry = remember(filteredAsc, selectedId) {
        filteredAsc.firstOrNull { it.resultId == selectedId } ?: filteredAsc.lastOrNull()
    }

    val chartPoints = remember(filteredAsc, targetUnit) {
        filteredAsc.mapNotNull { r ->
            val disp = UnitConversionEngine.formatResultForDisplay(r, def, targetUnit)
            val num = disp.numericValue ?: return@mapNotNull null
            TrendChartPoint(
                resultId = r.resultId,
                timestamp = r.collectedAt,
                displayValue = num,
                formattedValue = disp.formattedValue,
                flag = BiomarkerFlag.fromString(r.flagStatus),
                qualifier = ValueQualifier.fromString(r.valueQualifier),
                labRefLowDisplay = r.labRefLowCanonical?.let { UnitConversionEngine.fromCanonical(it, targetUnit, def) },
                labRefHighDisplay = r.labRefHighCanonical?.let { UnitConversionEngine.fromCanonical(it, targetUnit, def) }
            )
        }
    }

    val optLowDisp = pref?.optimalLowCanonical?.let { UnitConversionEngine.fromCanonical(it, targetUnit, def) }
    val optHighDisp = pref?.optimalHighCanonical?.let { UnitConversionEngine.fromCanonical(it, targetUnit, def) }

    val medEvents = remember(medications, cutoff) {
        medications
            .filter { it.showOnCharts && it.startDate >= cutoff }
            .map { ChartInterventionEvent(it.id, it.startDate, "${it.name} ${it.dosage}${it.unit}") }
    }

    val latest = allHistoryAsc.lastOrNull()
    val latestDisp = latest?.let { UnitConversionEngine.formatResultForDisplay(it, def, targetUnit) }
    val latestFlag = latest?.let { BiomarkerFlag.fromString(it.flagStatus) } ?: BiomarkerFlag.UNKNOWN
    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy", Locale.US) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(def.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${def.category}${def.loincCode?.let { " • LOINC $it" } ?: ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (!UnitConversionEngine.unitsEquivalent(def.usUnit, def.siUnit)) {
                        TextButton(
                            onClick = {
                                val nextUnit = if (UnitConversionEngine.unitsEquivalent(targetUnit, def.usUnit)) def.siUnit else def.usUnit
                                viewModel.setBiomarkerDisplayUnitOverride(def.id, nextUnit)
                            }
                        ) {
                            Text(targetUnit, fontFamily = MonoFontFamily)
                        }
                    }
                    IconButton(onClick = { viewModel.toggleBiomarkerPin(def.id) }) {
                        Icon(
                            if (pref?.isPinned == true) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = "Pin biomarker to Dashboard",
                            tint = if (pref?.isPinned == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 84.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Latest Header Summary Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(latestDisp?.formattedValue ?: "—", style = ClinicalValueTextStyle)
                                Text(targetUnit, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            BiomarkerStatusBadge(flag = latestFlag)
                        }

                        if (latestDisp?.originalVerbatimNote != null) {
                            Text(
                                latestDisp.originalVerbatimNote,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            val labLowStr = latest?.labRefLowCanonical?.let {
                                UnitConversionEngine.formatDecimal(UnitConversionEngine.fromCanonical(it, targetUnit, def), def.decimalPrecision)
                            }
                            val labHighStr = latest?.labRefHighCanonical?.let {
                                UnitConversionEngine.formatDecimal(UnitConversionEngine.fromCanonical(it, targetUnit, def), def.decimalPrecision)
                            }
                            Text(
                                "Lab Ref: ${labLowStr ?: "—"} – ${labHighStr ?: "—"}",
                                fontFamily = MonoFontFamily,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { showOptimalDialog = true }) {
                                Text(
                                    if (optLowDisp != null && optHighDisp != null)
                                        "Optimal: ${UnitConversionEngine.formatDecimal(optLowDisp, def.decimalPrecision)}–${UnitConversionEngine.formatDecimal(optHighDisp, def.decimalPrecision)}"
                                    else "+ Set Optimal Band",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }

            // Timeframe Selector + Compare CTA
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf("6M", "1Y", "3Y", "5Y", "All").forEach { tf ->
                            FilterChip(
                                selected = timeframe == tf,
                                onClick = { timeframe = tf },
                                label = { Text(tf, style = MaterialTheme.typography.labelSmall) }
                            )
                        }
                    }
                    IconButton(onClick = onOpenCompare) {
                        Icon(Icons.AutoMirrored.Outlined.CompareArrows, contentDescription = "Compare biomarkers")
                    }
                }
            }

            // Interactive Multi-Year Trend Chart Card
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (chartPoints.isEmpty()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(160.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "No numeric lab points in this timeframe.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            MultiYearTrendChart(
                                biomarkerName = def.name,
                                unitLabel = targetUnit,
                                points = chartPoints,
                                optimalLowDisplay = optLowDisp,
                                optimalHighDisplay = optHighDisp,
                                interventionEvents = medEvents,
                                showLabBand = showLabBand,
                                showOptimalBand = showOptimalBand,
                                showEvents = showMedEvents,
                                selectedResultId = selectedId,
                                onSelectPoint = { selectedId = it },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(selected = showLabBand, onClick = { showLabBand = !showLabBand }, label = { Text("Lab Band") })
                            FilterChip(selected = showOptimalBand, onClick = { showOptimalBand = !showOptimalBand }, label = { Text("Optimal Band") })
                            FilterChip(selected = showMedEvents, onClick = { showMedEvents = !showMedEvents }, label = { Text("Med Events") })
                        }
                    }
                }
            }

            // Selected Point Callout Inspection Card
            if (selectedEntry != null) {
                item {
                    val selDisp = UnitConversionEngine.formatResultForDisplay(selectedEntry, def, targetUnit)
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "Selected: ${dateFmt.format(Date(selectedEntry.collectedAt))}",
                                    style = MaterialTheme.typography.labelLarge
                                )
                                Text(
                                    "${selDisp.formattedValue} ${selDisp.displayUnit}",
                                    style = ClinicalCompactValueStyle
                                )
                            }
                            Text(
                                "${selectedEntry.labFacility.ifBlank { "Lab" }} • ${selectedEntry.fastingStatus.replace("_", " ")}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            selDisp.originalVerbatimNote?.let { note ->
                                Text(note, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                            selectedEntry.linkedDocumentId?.let { docId ->
                                OutlinedButton(onClick = { onOpenDocument(docId) }) {
                                    Icon(Icons.Outlined.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("View Attached Encrypted PDF")
                                }
                            }
                        }
                    }
                }
            }

            // History Log Header + Quick Add
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("History Log (${allHistoryAsc.size})", style = MaterialTheme.typography.titleMedium)
                    FilledTonalButton(
                        onClick = { showAddResultDialog = true },
                        modifier = Modifier.testTag("add_single_result_button")
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Result")
                    }
                }
            }

            items(allHistoryAsc.reversed(), key = { it.resultId }) { item ->
                val disp = UnitConversionEngine.formatResultForDisplay(item, def, targetUnit)
                val flag = BiomarkerFlag.fromString(item.flagStatus)
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedId = item.resultId }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dateFmt.format(Date(item.collectedAt)), style = MaterialTheme.typography.titleSmall)
                            Text(
                                item.labFacility.ifBlank { "Laboratory Result" },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Column(horizontalAlignment = Alignment.End) {
                                Text("${disp.formattedValue} ${disp.displayUnit}", style = ClinicalCompactValueStyle)
                                BiomarkerStatusBadge(flag = flag)
                            }
                            IconButton(onClick = { viewModel.deleteLabResult(item.resultId) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete entry", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showOptimalDialog) {
        var optLowText by remember { mutableStateOf(optLowDisp?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "") }
        var optHighText by remember { mutableStateOf(optHighDisp?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "") }
        AlertDialog(
            onDismissRequest = { showOptimalDialog = false },
            title = { Text("Personal Optimal Range ($targetUnit)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Set a personal target band for ${def.name}. Displayed alongside lab reference bounds on trend charts.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = optLowText,
                        onValueChange = { optLowText = it },
                        label = { Text("Optimal Low ($targetUnit)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                    OutlinedTextField(
                        value = optHighText,
                        onValueChange = { optHighText = it },
                        label = { Text("Optimal High ($targetUnit)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    viewModel.updateBiomarkerOptimalRange(
                        biomarkerId = def.id,
                        optLowInDisplayUnit = UnitConversionEngine.parseLocaleDouble(optLowText),
                        optHighInDisplayUnit = UnitConversionEngine.parseLocaleDouble(optHighText),
                        displayUnit = targetUnit
                    )
                    showOptimalDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showOptimalDialog = false }) { Text("Cancel") } }
        )
    }

    if (showAddResultDialog) {
        QuickSingleResultDialog(
            def = def,
            defaultUnit = targetUnit,
            referenceSex = profile?.referenceSex ?: "FEMALE",
            onDismiss = { showAddResultDialog = false },
            onSave = { valText, unit, qual, refLow, refHigh, facility, fasting ->
                viewModel.saveLabSessionBatch(
                    collectedAt = System.currentTimeMillis(),
                    labFacility = facility,
                    orderingPhysician = "",
                    fastingStatus = fasting,
                    notes = "",
                    entries = listOf(
                        LabEntryItemDraft(
                            biomarkerId = def.id,
                            rawValueText = valText,
                            unit = unit,
                            qualifier = qual,
                            qualitativeText = if (qual == ValueQualifier.QUALITATIVE) valText else null,
                            labRefLowText = refLow,
                            labRefHighText = refHigh
                        )
                    )
                )
                showAddResultDialog = false
            }
        )
    }
}

@Composable
private fun QuickSingleResultDialog(
    def: BiomarkerDefinitionEntity,
    defaultUnit: String,
    referenceSex: String,
    onDismiss: () -> Unit,
    onSave: (String, String, ValueQualifier, String, String, String, String) -> Unit
) {
    val defaultRange = remember(def, defaultUnit, referenceSex) {
        UnitConversionEngine.defaultRefRangeInUnit(def, referenceSex, defaultUnit)
    }
    var valueText by remember { mutableStateOf("") }
    var unit by remember { mutableStateOf(defaultUnit) }
    var qualifier by remember { mutableStateOf(ValueQualifier.EXACT) }
    var refLow by remember { mutableStateOf(defaultRange.first?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "") }
    var refHigh by remember { mutableStateOf(defaultRange.second?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "") }
    var facility by remember { mutableStateOf("") }
    var fasting by remember { mutableStateOf("FASTING") }

    val parsed = UnitConversionEngine.parseLocaleDouble(valueText)
    val plausibility = parsed?.let { UnitConversionEngine.checkPlausibilityWarning(it, unit, def) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add ${def.name}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ValueQualifier.entries.forEach { q ->
                        FilterChip(
                            selected = qualifier == q,
                            onClick = { qualifier = q },
                            label = { Text(if (q == ValueQualifier.EXACT) "=" else if (q == ValueQualifier.QUALITATIVE) "Qual" else q.symbol) }
                        )
                    }
                }
                OutlinedTextField(
                    value = valueText,
                    onValueChange = { valueText = it },
                    label = { Text(if (qualifier == ValueQualifier.QUALITATIVE) "Qualitative Result (e.g. Negative)" else "Value ($unit)") },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (qualifier == ValueQualifier.QUALITATIVE) KeyboardType.Text else KeyboardType.Decimal
                    ),
                    singleLine = true
                )
                if (plausibility != null) {
                    Text(plausibility, style = MaterialTheme.typography.bodySmall, color = LocalClinicalColors.current.warning)
                }
                if (!UnitConversionEngine.unitsEquivalent(def.usUnit, def.siUnit)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = unit == def.usUnit, onClick = { unit = def.usUnit }, label = { Text(def.usUnit) })
                        FilterChip(selected = unit == def.siUnit, onClick = { unit = def.siUnit }, label = { Text(def.siUnit) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = refLow, onValueChange = { refLow = it }, label = { Text("Lab Low") }, modifier = Modifier.weight(1f), singleLine = true)
                    OutlinedTextField(value = refHigh, onValueChange = { refHigh = it }, label = { Text("Lab High") }, modifier = Modifier.weight(1f), singleLine = true)
                }
                OutlinedTextField(value = facility, onValueChange = { facility = it }, label = { Text("Lab Provider (e.g., Quest)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FASTING" to "Fasting", "NON_FASTING" to "Non-Fasting").forEach { (k, lbl) ->
                        FilterChip(selected = fasting == k, onClick = { fasting = k }, label = { Text(lbl) })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(valueText, unit, qualifier, refLow, refHigh, facility, fasting) },
                enabled = valueText.isNotBlank() && (qualifier == ValueQualifier.QUALITATIVE || parsed != null)
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiomarkerCompareScreen(
    profile: ProfileEntity?,
    definitions: List<BiomarkerDefinitionEntity>,
    labResults: List<LabResultWithSession>,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val unitSystem = profile?.preferredUnitSystem ?: "US_CONVENTIONAL"
    val defsById = remember(definitions) { definitions.associateBy { it.id } }
    val grouped = remember(labResults) { labResults.groupBy { it.biomarkerId } }
    val loggedDefs = remember(grouped, defsById) {
        grouped.keys.mapNotNull { defsById[it] }.sortedBy { it.name }
    }

    var selectedIds by remember(loggedDefs) { mutableStateOf(loggedDefs.take(2).map { it.id }) }
    val seriesColors = listOf(
        MaterialTheme.colorScheme.primary,
        LocalClinicalColors.current.warning,
        MaterialTheme.colorScheme.tertiary
    )

    val seriesData = remember(selectedIds, grouped, defsById, unitSystem) {
        selectedIds.mapIndexedNotNull { idx, bioId ->
            val def = defsById[bioId] ?: return@mapIndexedNotNull null
            val unit = UnitConversionEngine.resolveDisplayUnit(def, unitSystem)
            val pts = grouped[bioId].orEmpty().mapNotNull { r ->
                val disp = UnitConversionEngine.formatResultForDisplay(r, def, unit)
                disp.numericValue?.let { r.collectedAt to it }
            }
            CompareSeriesData(bioId, def.name, unit, seriesColors[idx % seriesColors.size], pts)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Compare Biomarkers (2–3)") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (seriesData.isEmpty()) {
                            Text("Select up to 3 logged biomarkers below to overlay their relative trends.")
                        } else {
                            MultiBiomarkerCompareChart(series = seriesData, modifier = Modifier.fillMaxWidth())
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                seriesData.forEach { s ->
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Surface(color = s.color, shape = RoundedCornerShape(4.dp), modifier = Modifier.size(12.dp)) {}
                                        Text("${s.name} (${s.unit}) • ${s.points.size} pts", style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Text("Select Analytes (Max 3)", style = MaterialTheme.typography.titleMedium)
            }

            items(loggedDefs, key = { it.id }) { def ->
                val isSelected = def.id in selectedIds
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            selectedIds = when {
                                isSelected -> selectedIds - def.id
                                selectedIds.size < 3 -> selectedIds + def.id
                                else -> selectedIds.drop(1) + def.id
                            }
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(def.name, style = MaterialTheme.typography.titleSmall)
                            Text("${def.category} • ${grouped[def.id]?.size ?: 0} results", style = MaterialTheme.typography.bodySmall)
                        }
                        Checkbox(checked = isSelected, onCheckedChange = null)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LabBatchEntryScreen(
    profile: ProfileEntity?,
    definitions: List<BiomarkerDefinitionEntity>,
    viewModel: BioCodexViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val unitSystem = profile?.preferredUnitSystem ?: "US_CONVENTIONAL"
    val sex = profile?.referenceSex ?: "FEMALE"
    val defsById = remember(definitions) { definitions.associateBy { it.id } }

    var labFacility by remember { mutableStateOf("") }
    var orderingPhysician by remember { mutableStateOf("") }
    var fastingStatus by remember { mutableStateOf("FASTING") }
    var notes by remember { mutableStateOf("") }
    var selectedTemplateId by remember { mutableStateOf(BiomarkerCatalogSeed.panelTemplates.first().id) }

    val draftValues = remember { mutableStateMapOf<String, String>() }
    val draftUnits = remember { mutableStateMapOf<String, String>() }
    val draftQualifiers = remember { mutableStateMapOf<String, ValueQualifier>() }
    val draftLow = remember { mutableStateMapOf<String, String>() }
    val draftHigh = remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var extraBiomarkerIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var addPickerSearch by remember { mutableStateOf("") }
    var showAddPicker by remember { mutableStateOf(false) }

    val activeTemplate = remember(selectedTemplateId) {
        BiomarkerCatalogSeed.panelTemplates.firstOrNull { it.id == selectedTemplateId }
    }
    val visibleIds = remember(activeTemplate, extraBiomarkerIds) {
        ((activeTemplate?.biomarkerIds ?: emptyList()) + extraBiomarkerIds).distinct()
    }

    val enteredCount = visibleIds.count { !draftValues[it].isNullOrBlank() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Log Lab Panel") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    Button(
                        onClick = {
                            val entries = visibleIds.mapNotNull { bioId ->
                                val rawText = draftValues[bioId]?.trim().orEmpty()
                                if (rawText.isBlank()) return@mapNotNull null
                                val def = defsById[bioId] ?: return@mapNotNull null
                                val unit = draftUnits[bioId] ?: UnitConversionEngine.resolveDisplayUnit(def, unitSystem)
                                val qual = draftQualifiers[bioId] ?: ValueQualifier.EXACT
                                LabEntryItemDraft(
                                    biomarkerId = bioId,
                                    rawValueText = rawText,
                                    unit = unit,
                                    qualifier = qual,
                                    qualitativeText = if (qual == ValueQualifier.QUALITATIVE) rawText else null,
                                    labRefLowText = draftLow[bioId].orEmpty(),
                                    labRefHighText = draftHigh.value[bioId].orEmpty()
                                )
                            }
                            viewModel.saveLabSessionBatch(
                                collectedAt = System.currentTimeMillis(),
                                labFacility = labFacility,
                                orderingPhysician = orderingPhysician,
                                fastingStatus = fastingStatus,
                                notes = notes,
                                entries = entries,
                                onComplete = onBack
                            )
                        },
                        enabled = enteredCount > 0,
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .testTag("save_lab_panel_button")
                    ) {
                        Text("Save ($enteredCount)")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 48.dp)
        ) {
            // Session Metadata
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Lab Session Details", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = labFacility,
                            onValueChange = { labFacility = it },
                            label = { Text("Lab Facility (Quest, LabCorp, Synlab…)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = orderingPhysician,
                            onValueChange = { orderingPhysician = it },
                            label = { Text("Ordering Physician (Optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("FASTING" to "Fasting", "NON_FASTING" to "Non-Fasting", "UNKNOWN" to "Unknown").forEach { (k, lbl) ->
                                FilterChip(selected = fastingStatus == k, onClick = { fastingStatus = k }, label = { Text(lbl) })
                            }
                        }
                    }
                }
            }

            // Panel Template Picker
            item {
                Text("Quick-Entry Panel Templates", style = MaterialTheme.typography.titleSmall)
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BiomarkerCatalogSeed.panelTemplates.forEach { tpl ->
                        FilterChip(
                            selected = selectedTemplateId == tpl.id,
                            onClick = { selectedTemplateId = tpl.id },
                            label = { Text(tpl.name) }
                        )
                    }
                }
            }

            // Individual Analyte Inputs
            items(visibleIds, key = { it }) { bioId ->
                val def = defsById[bioId] ?: return@items
                val curUnit = draftUnits[bioId] ?: UnitConversionEngine.resolveDisplayUnit(def, unitSystem)
                val curQual = draftQualifiers[bioId] ?: ValueQualifier.EXACT
                val curVal = draftValues[bioId].orEmpty()
                val defRange = UnitConversionEngine.defaultRefRangeInUnit(def, sex, curUnit)
                val parsed = UnitConversionEngine.parseLocaleDouble(curVal)
                val warning = parsed?.let { UnitConversionEngine.checkPlausibilityWarning(it, curUnit, def) }

                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(def.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            if (!UnitConversionEngine.unitsEquivalent(def.usUnit, def.siUnit)) {
                                TextButton(onClick = {
                                    draftUnits[bioId] = if (curUnit == def.usUnit) def.siUnit else def.usUnit
                                }) {
                                    Text(curUnit, fontFamily = MonoFontFamily)
                                }
                            } else {
                                Text(curUnit, fontFamily = MonoFontFamily, style = MaterialTheme.typography.labelSmall)
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = curVal,
                                onValueChange = { draftValues[bioId] = it },
                                label = { Text("Result ($curUnit)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(1.4f)
                            )
                            OutlinedTextField(
                                value = draftLow[bioId] ?: "",
                                onValueChange = { draftLow[bioId] = it },
                                placeholder = { Text(defRange.first?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "Low") },
                                label = { Text("Ref L") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                            OutlinedTextField(
                                value = draftHigh.value[bioId] ?: "",
                                onValueChange = { draftHigh.value = draftHigh.value + (bioId to it) },
                                placeholder = { Text(defRange.second?.let { UnitConversionEngine.formatDecimal(it, def.decimalPrecision) } ?: "High") },
                                label = { Text("Ref H") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.weight(0.8f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(ValueQualifier.EXACT to "=", ValueQualifier.LESS_THAN to "<", ValueQualifier.GREATER_THAN to ">").forEach { (q, lbl) ->
                                FilterChip(
                                    selected = curQual == q,
                                    onClick = { draftQualifiers[bioId] = q },
                                    label = { Text(lbl) }
                                )
                            }
                        }

                        if (warning != null) {
                            Text(warning, style = MaterialTheme.typography.bodySmall, color = LocalClinicalColors.current.warning)
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = { showAddPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Add Another Biomarker to This Panel")
                }
            }
        }
    }

    if (showAddPicker) {
        val matches = remember(definitions, addPickerSearch) {
            definitions.filter {
                addPickerSearch.isBlank() || it.name.contains(addPickerSearch, ignoreCase = true) ||
                    it.aliasesJson.contains(addPickerSearch, ignoreCase = true)
            }.take(25)
        }
        AlertDialog(
            onDismissRequest = { showAddPicker = false },
            title = { Text("Add Biomarker to Panel") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = addPickerSearch,
                        onValueChange = { addPickerSearch = it },
                        placeholder = { Text("Search catalog…") },
                        singleLine = true
                    )
                    LazyColumn(modifier = Modifier.heightIn(max = 280.dp)) {
                        items(matches, key = { it.id }) { def ->
                            ListItem(
                                headlineContent = { Text(def.name) },
                                supportingContent = { Text(def.category) },
                                modifier = Modifier.clickable {
                                    extraBiomarkerIds = extraBiomarkerIds + def.id
                                    showAddPicker = false
                                    addPickerSearch = ""
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showAddPicker = false }) { Text("Close") } }
        )
    }
}
