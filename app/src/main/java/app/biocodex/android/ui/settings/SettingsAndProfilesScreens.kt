package app.biocodex.android.ui.settings

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Assignment
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.biocodex.android.core.crypto.BackupVerificationResult
import app.biocodex.android.core.crypto.VaultCryptoEngine
import app.biocodex.android.core.database.ProfileEntity
import app.biocodex.android.ui.BioCodexViewModel
import app.biocodex.android.ui.VaultSearchResults
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.ProfileAccentPalette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileSwitcherSheet(
    profiles: List<ProfileEntity>,
    activeProfile: ProfileEntity?,
    viewModel: BioCodexViewModel,
    onDismiss: () -> Unit
) {
    var editingProfile by remember { mutableStateOf<ProfileEntity?>(null) }
    var creatingNew by remember { mutableStateOf(false) }
    var deletingProfile by remember { mutableStateOf<ProfileEntity?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Family & Member Profiles", style = MaterialTheme.typography.titleLarge)
                FilledTonalButton(
                    onClick = { creatingNew = true },
                    modifier = Modifier.testTag("add_profile_button")
                ) {
                    Icon(Icons.Filled.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Profile")
                }
            }

            Text(
                "All labs, charts, encrypted documents, and PDF exports are strictly isolated per profile.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            profiles.forEach { p ->
                val isSelected = p.id == activeProfile?.id
                Card(
                    colors = CardDefaults.cardColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surface
                    ),
                    border = BorderStroke(
                        if (isSelected) 1.5.dp else 1.dp,
                        if (isSelected) Color(p.accentColor) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            viewModel.selectProfile(p.id)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(Color(p.accentColor)),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    p.displayName.take(1).uppercase(),
                                    color = Color.White,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            Column {
                                Text(p.displayName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${p.referenceSex.lowercase().replaceFirstChar { it.uppercase() }} • Blood: ${p.bloodType.replace("_POS", "+").replace("_NEG", "-")} • ${if (p.preferredUnitSystem == "SI") "SI" else "US"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row {
                            IconButton(onClick = { editingProfile = p }) {
                                Icon(Icons.Outlined.Edit, contentDescription = "Edit profile")
                            }
                            if (profiles.size > 1) {
                                IconButton(onClick = { deletingProfile = p }) {
                                    Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete profile")
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }

    if (creatingNew || editingProfile != null) {
        ProfileEditorDialog(
            initial = editingProfile,
            onDismiss = { creatingNew = false; editingProfile = null },
            onSave = { p ->
                viewModel.saveProfile(p)
                creatingNew = false
                editingProfile = null
            }
        )
    }

    deletingProfile?.let { target ->
        var passInput by remember { mutableStateOf("") }
        var delError by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { deletingProfile = null },
            title = { Text("Shred Profile: ${target.displayName}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Deleting this profile permanently cascades and shreds all associated lab results, clinical history, and encrypted vault attachments. Re-enter your Master Passphrase to confirm.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = passInput,
                        onValueChange = { passInput = it; delError = null },
                        label = { Text("Master Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                    delError?.let { Text(it, color = LocalClinicalColors.current.critical, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.deleteProfileWithVerification(target.id, passInput) { ok, msg ->
                            if (ok) {
                                deletingProfile = null
                                viewModel.showMessage(msg)
                            } else {
                                delError = msg
                            }
                        }
                    }
                ) { Text("Shred Profile") }
            },
            dismissButton = { TextButton(onClick = { deletingProfile = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun ProfileEditorDialog(
    initial: ProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (ProfileEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.displayName ?: "") }
    var sex by remember { mutableStateOf(initial?.referenceSex ?: "FEMALE") }
    var blood by remember { mutableStateOf(initial?.bloodType ?: "UNKNOWN") }
    var emergency by remember { mutableStateOf(initial?.emergencyContact ?: "") }
    var unitSys by remember { mutableStateOf(initial?.preferredUnitSystem ?: "US_CONVENTIONAL") }
    var accent by remember { mutableIntStateOf(initial?.accentColor ?: ProfileAccentPalette.first()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Member Profile" else "Edit Profile") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Full Name") }, singleLine = true)
                OutlinedTextField(value = emergency, onValueChange = { emergency = it }, label = { Text("Emergency Contact (Name & Phone)") }, singleLine = true)
                Text("Reference Sex (Lab Defaults)", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("FEMALE" to "Female", "MALE" to "Male", "CUSTOM" to "Custom").forEach { (k, lbl) ->
                        FilterChip(selected = sex == k, onClick = { sex = k }, label = { Text(lbl) })
                    }
                }
                Text("Unit System", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(selected = unitSys == "US_CONVENTIONAL", onClick = { unitSys = "US_CONVENTIONAL" }, label = { Text("US Units") })
                    FilterChip(selected = unitSys == "SI", onClick = { unitSys = "SI" }, label = { Text("SI Units") })
                }
                Text("Blood Type", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    listOf("UNKNOWN" to "?", "O_POS" to "O+", "O_NEG" to "O-", "A_POS" to "A+", "B_POS" to "B+").forEach { (k, lbl) ->
                        FilterChip(selected = blood == k, onClick = { blood = k }, label = { Text(lbl) })
                    }
                }
                Text("Profile Identity Color", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ProfileAccentPalette.forEach { argb ->
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(argb))
                                .clickable { accent = argb },
                            contentAlignment = Alignment.Center
                        ) {
                            if (accent == argb) {
                                Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entity = (initial ?: ProfileEntity(id = UUID.randomUUID().toString(), displayName = name.trim())).copy(
                        displayName = name.trim(),
                        referenceSex = sex,
                        bloodType = blood,
                        emergencyContact = emergency.trim(),
                        preferredUnitSystem = unitSys,
                        accentColor = accent
                    )
                    onSave(entity)
                },
                enabled = name.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalSearchScreen(
    viewModel: BioCodexViewModel,
    onBack: () -> Unit,
    onOpenBiomarker: (String) -> Unit,
    onOpenDocument: (String) -> Unit
) {
    BackHandler(onBack = onBack)

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf(VaultSearchResults()) }

    LaunchedEffect(query) {
        results = viewModel.searchActiveProfileVault(query)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("Search encrypted vault (labs, PDF text, meds)…") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                },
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(vertical = 12.dp)
        ) {
            if (query.isBlank()) {
                item {
                    Text(
                        "100% Offline Vault Search — queries biomarker aliases/LOINC, extracted PDF text, medications, diagnoses, and visit notes locally inside SQLCipher.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (results.biomarkers.isNotEmpty()) {
                item { Text("Biomarkers (${results.biomarkers.size})", style = MaterialTheme.typography.titleSmall) }
                items(results.biomarkers, key = { it.id }) { b ->
                    ListItem(
                        headlineContent = { Text(b.name) },
                        supportingContent = { Text("${b.category}${b.loincCode?.let { " • LOINC $it" } ?: ""}") },
                        leadingContent = { Icon(Icons.Outlined.Biotech, contentDescription = null) },
                        modifier = Modifier.clickable { onOpenBiomarker(b.id) }
                    )
                }
            }
            if (results.documents.isNotEmpty()) {
                item { Text("Encrypted Documents (${results.documents.size})", style = MaterialTheme.typography.titleSmall) }
                items(results.documents, key = { it.id }) { d ->
                    ListItem(
                        headlineContent = { Text(d.title) },
                        supportingContent = { Text("${d.docType.replace("_", " ")} • ${d.facilityOrDoctor}") },
                        leadingContent = { Icon(Icons.Outlined.Description, contentDescription = null) },
                        modifier = Modifier.clickable { onOpenDocument(d.id) }
                    )
                }
            }
            if (results.medications.isNotEmpty()) {
                item { Text("Medications (${results.medications.size})", style = MaterialTheme.typography.titleSmall) }
                items(results.medications, key = { it.id }) { m ->
                    ListItem(
                        headlineContent = { Text("${m.name} ${m.dosage} ${m.unit}") },
                        supportingContent = { Text("${m.frequency} • ${m.reason}") },
                        leadingContent = { Icon(Icons.Outlined.Medication, contentDescription = null) }
                    )
                }
            }
            if (results.conditions.isNotEmpty()) {
                item { Text("Conditions (${results.conditions.size})", style = MaterialTheme.typography.titleSmall) }
                items(results.conditions, key = { it.id }) { c ->
                    ListItem(
                        headlineContent = { Text(c.name) },
                        supportingContent = { Text("${c.status} ${c.icd10Code}") },
                        leadingContent = { Icon(Icons.AutoMirrored.Outlined.Assignment, contentDescription = null) }
                    )
                }
            }
            if (results.visits.isNotEmpty()) {
                item { Text("Doctor Visits (${results.visits.size})", style = MaterialTheme.typography.titleSmall) }
                items(results.visits, key = { it.id }) { v ->
                    ListItem(
                        headlineContent = { Text(v.clinicianName) },
                        supportingContent = { Text("${v.specialty} • ${v.chiefComplaint}") },
                        leadingContent = { Icon(Icons.Outlined.MedicalServices, contentDescription = null) }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: BioCodexViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    val clinicalColors = LocalClinicalColors.current
    val meta by viewModel.vaultMeta.collectAsState()
    val profile by viewModel.activeProfile.collectAsState()
    val darkOverride by viewModel.darkThemeOverride.collectAsState()

    var showChangePassDialog by remember { mutableStateOf(false) }
    var showFlagSecureWarning by remember { mutableStateOf(false) }

    // Backup / Verify / Restore SAF states
    var backupPassphraseDialogMode by remember { mutableStateOf<String?>(null) } // EXPORT, VERIFY, RESTORE
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var backupResultDialog by remember { mutableStateOf<BackupVerificationResult?>(null) }
    var showPlaintextExportWarning by remember { mutableStateOf<String?>(null) } // CSV, JSON

    val exportArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupPassphraseDialogMode = "EXPORT"
        }
    }

    val verifyArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupPassphraseDialogMode = "VERIFY"
        }
    }

    val restoreArchiveLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingBackupUri = uri
            backupPassphraseDialogMode = "RESTORE"
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri -> if (uri != null) viewModel.exportCsv(uri) }

    val exportJsonLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> if (uri != null) viewModel.exportJson(uri) }

    fun enrollStrongBiometrics() {
        val activity = context as? FragmentActivity ?: return
        val bm = BiometricManager.from(context)
        if (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
            viewModel.showMessage("Class 3 Strong Biometrics unavailable or not enrolled on this device.")
            return
        }
        try {
            val cipher = VaultCryptoEngine.getOrCreateBiometricEncryptCipher()
            val prompt = BiometricPrompt(
                activity,
                ContextCompat.getMainExecutor(context),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        val authed = result.cryptoObject?.cipher ?: return
                        viewModel.enrollBiometricWithCipher(authed)
                    }
                }
            )
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Enable Biometric Vault Unlock")
                .setSubtitle("Wraps Master DEK in Android Keystore (Strong Biometrics)")
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .setNegativeButtonText("Cancel")
                .build()
            prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
        } catch (e: Exception) {
            viewModel.showMessage("Biometric setup error: ${e.message}")
        }
    }

    val dateFmt = remember { SimpleDateFormat("MMM dd, yyyy HH:mm", Locale.US) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Security, Backups & Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Security & Cryptography Controls
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Vault Security & Screen Hygiene", style = MaterialTheme.typography.titleMedium)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Block Screenshots & Recents (FLAG_SECURE)", style = MaterialTheme.typography.titleSmall)
                            Text("Prevents OS screenshots, screen recordings, and app-switcher previews.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = meta?.flagSecureEnabled != false,
                            onCheckedChange = { enabled ->
                                if (!enabled) showFlagSecureWarning = true
                                else viewModel.updateSecuritySettings(flagSecureEnabled = true)
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Biometric Unlock (Class 3 Strong)", style = MaterialTheme.typography.titleSmall)
                            Text("Hardware Keystore slot; falls back to Master Passphrase if biometrics change.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = meta?.biometricEnabled == true,
                            onCheckedChange = { on ->
                                if (on) enrollStrongBiometrics() else viewModel.disableBiometrics()
                            }
                        )
                    }

                    Text("Auto-Lock Timeout on Background", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(0 to "Immediate", 1 to "1 min", 5 to "5 min", 15 to "15 min").forEach { (mins, lbl) ->
                            FilterChip(
                                selected = (meta?.autoLockMinutes ?: 5) == mins,
                                onClick = { viewModel.updateSecuritySettings(autoLockMinutes = mins) },
                                label = { Text(lbl) }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { showChangePassDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Outlined.Password, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Change Master Passphrase (Re-wraps DEK Slot 1)")
                    }
                }
            }

            // 2. Encrypted Portable Backup (.biocodex Archive)
            val backupMeta = meta?.takeIf { it.lastBackupTimestamp > 0L }
            Card(
                shape = MaterialTheme.shapes.large,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Encrypted Backup & Restore (.biocodex)", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (backupMeta == null) "No encrypted archive exported yet. Export to USB, local storage, or a Syncthing folder."
                        else "Last backup: ${dateFmt.format(Date(backupMeta.lastBackupTimestamp))} • ${backupMeta.recordsSinceLastBackup} new change(s)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = { exportArchiveLauncher.launch("BioCodex_Vault_Backup.biocodex") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("export_biocodex_backup_button")
                    ) {
                        Icon(Icons.Outlined.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Export Encrypted .biocodex Archive")
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { verifyArchiveLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Verify Backup") }
                        OutlinedButton(
                            onClick = { restoreArchiveLauncher.launch(arrayOf("*/*")) },
                            modifier = Modifier.weight(1f)
                        ) { Text("Restore Backup") }
                    }
                }
            }

            // 3. Unit System & Appearance
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Display Preferences (${profile?.displayName ?: "Profile"})", style = MaterialTheme.typography.titleMedium)
                    Text("Global Lab Unit System", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = profile?.preferredUnitSystem != "SI",
                            onClick = { viewModel.updateActiveProfileUnitSystem("US_CONVENTIONAL") },
                            label = { Text("US Conventional") }
                        )
                        FilterChip(
                            selected = profile?.preferredUnitSystem == "SI",
                            onClick = { viewModel.updateActiveProfileUnitSystem("SI") },
                            label = { Text("SI International") }
                        )
                    }

                    Text("Theme", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = darkOverride == null, onClick = { viewModel.setDarkThemeOverride(null) }, label = { Text("System") })
                        FilterChip(selected = darkOverride == false, onClick = { viewModel.setDarkThemeOverride(false) }, label = { Text("Light") })
                        FilterChip(selected = darkOverride == true, onClick = { viewModel.setDarkThemeOverride(true) }, label = { Text("OLED Dark") })
                    }
                }
            }

            // 4. Structured Portability Export (CSV / JSON)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Structured Biomarker Portability", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Export the active profile's longitudinal lab results to open CSV or JSON formats.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { showPlaintextExportWarning = "CSV" }, modifier = Modifier.weight(1f)) {
                            Text("Export CSV")
                        }
                        OutlinedButton(onClick = { showPlaintextExportWarning = "JSON" }, modifier = Modifier.weight(1f)) {
                            Text("Export JSON")
                        }
                    }
                }
            }

            // 5. Cryptographic & Air-Gap Posture Verification Card
            Surface(
                color = clinicalColors.optimalContainer.copy(alpha = 0.45f),
                shape = MaterialTheme.shapes.medium,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("BioCodex v1.0.0 — Sovereign FOSS Posture", style = MaterialTheme.typography.titleSmall, color = clinicalColors.optimal)
                    Text("• Network Permissions: NONE (INTERNET stripped from manifest)", style = MaterialTheme.typography.bodySmall)
                    Text("• Database: Room + SQLCipher AES-256-CBC (WAL mode)", style = MaterialTheme.typography.bodySmall)
                    Text("• Attachments: Chunked AES-256-GCM + ProxyFileDescriptor in-RAM PDF stream", style = MaterialTheme.typography.bodySmall)
                    Text("• Key Derivation: Argon2id + RFC 5869 HKDF-SHA256 + 3-Slot Envelope DEK", style = MaterialTheme.typography.bodySmall)
                    Text("• Offline PDF Lab Parsing: Apache 2.0 PdfBox-Android (zero cloud APIs)", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showFlagSecureWarning) {
        AlertDialog(
            onDismissRequest = { showFlagSecureWarning = false },
            title = { Text("Disable Screenshot Protection?") },
            text = {
                Text("Disabling FLAG_SECURE allows screenshots, screen recording, and exposes medical screens in Android Recents previews. Re-enable immediately after use.")
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    onClick = {
                        viewModel.updateSecuritySettings(flagSecureEnabled = false)
                        showFlagSecureWarning = false
                    }
                ) { Text("Disable Temporarily") }
            },
            dismissButton = { TextButton(onClick = { showFlagSecureWarning = false }) { Text("Keep Protected") } }
        )
    }

    if (showChangePassDialog) {
        var curPass by remember { mutableStateOf("") }
        var newPass by remember { mutableStateOf("") }
        var statusMsg by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showChangePassDialog = false },
            title = { Text("Change Master Passphrase") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = curPass, onValueChange = { curPass = it }, label = { Text("Current Passphrase") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    OutlinedTextField(value = newPass, onValueChange = { newPass = it }, label = { Text("New Passphrase (12+ chars)") }, visualTransformation = PasswordVisualTransformation(), singleLine = true)
                    statusMsg?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = clinicalColors.critical) }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.changeMasterPassphrase(curPass, newPass) { ok, msg ->
                            if (ok) {
                                showChangePassDialog = false
                                viewModel.showMessage(msg)
                            } else statusMsg = msg
                        }
                    },
                    enabled = curPass.isNotEmpty() && newPass.length >= VaultCryptoEngine.MIN_PASSPHRASE_LENGTH
                ) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { showChangePassDialog = false }) { Text("Cancel") } }
        )
    }

    backupPassphraseDialogMode?.let { mode ->
        var bPass by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { backupPassphraseDialogMode = null; pendingBackupUri = null },
            title = {
                Text(
                    when (mode) {
                        "EXPORT" -> "Encrypt .biocodex Backup"
                        "VERIFY" -> "Verify Backup Archive"
                        else -> "Restore Encrypted Backup"
                    }
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when (mode) {
                            "EXPORT" -> "Enter your Master Passphrase (or an independent backup passphrase, min 12 chars) to encrypt this portable archive with Argon2id + AES-256-GCM."
                            "VERIFY" -> "Enter the archive passphrase to validate authenticity and SHA-256 checksums without modifying active vault data."
                            else -> "Enter the archive passphrase to decrypt and import all profiles, labs, clinical history, and encrypted attachments into this vault."
                        },
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = bPass,
                        onValueChange = { bPass = it },
                        label = { Text("Archive Passphrase") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val uri = pendingBackupUri ?: return@Button
                        backupPassphraseDialogMode = null
                        when (mode) {
                            "EXPORT" -> viewModel.exportEncryptedBackup(uri, bPass) { backupResultDialog = it }
                            "VERIFY" -> viewModel.verifyBackupArchive(uri, bPass) { backupResultDialog = it }
                            "RESTORE" -> viewModel.restoreBackupArchive(uri, bPass) { backupResultDialog = it }
                        }
                    },
                    enabled = bPass.length >= 8
                ) { Text("Proceed") }
            },
            dismissButton = { TextButton(onClick = { backupPassphraseDialogMode = null; pendingBackupUri = null }) { Text("Cancel") } }
        )
    }

    backupResultDialog?.let { res ->
        AlertDialog(
            onDismissRequest = { backupResultDialog = null },
            title = { Text(if (res.valid) "Archive Verified Successfully" else "Archive Error") },
            text = {
                if (res.valid) {
                    Text("Authenticated SHA-256 integrity confirmed.\n• Profiles: ${res.profileCount}\n• Lab Results: ${res.labResultCount}\n• Encrypted Documents: ${res.documentCount}")
                } else {
                    Text(res.errorMessage ?: "Verification failed.")
                }
            },
            confirmButton = { Button(onClick = { backupResultDialog = null }) { Text("OK") } }
        )
    }

    showPlaintextExportWarning?.let { format ->
        AlertDialog(
            onDismissRequest = { showPlaintextExportWarning = null },
            title = { Text("Plaintext $format Export Notice") },
            text = {
                Text("Exported $format files leave the encrypted BioCodex vault in plaintext. Store the exported file securely.")
            },
            confirmButton = {
                Button(onClick = {
                    val fmt = format
                    showPlaintextExportWarning = null
                    val safeName = (profile?.displayName ?: "Patient").replace(Regex("[^A-Za-z0-9]"), "_")
                    if (fmt == "CSV") exportCsvLauncher.launch("BioCodex_Labs_$safeName.csv")
                    else exportJsonLauncher.launch("BioCodex_Labs_$safeName.json")
                }) { Text("Export $format") }
            },
            dismissButton = { TextButton(onClick = { showPlaintextExportWarning = null }) { Text("Cancel") } }
        )
    }
}
