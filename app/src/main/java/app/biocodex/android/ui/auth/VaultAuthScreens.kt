package app.biocodex.android.ui.auth

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.biocodex.android.core.crypto.VaultCryptoEngine
import app.biocodex.android.ui.BioCodexViewModel
import app.biocodex.android.ui.theme.LocalClinicalColors
import app.biocodex.android.ui.theme.MonoFontFamily

@Composable
fun VaultOnboardingScreen(
    viewModel: BioCodexViewModel,
    isBusy: Boolean,
    errorMessage: String?
) {
    var step by remember { mutableIntStateOf(0) } // 0=Welcome, 1=Passphrase, 2=RecoveryKey, 3=FirstProfile
    var disclaimerAccepted by remember { mutableStateOf(false) }

    var passphrase by remember { mutableStateOf("") }
    var confirmPassphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }

    val recoveryKey = remember { VaultCryptoEngine.generateRecoveryKey() }
    var recoveryConfirmed by remember { mutableStateOf(false) }
    var recoveryVerifyLast4 by remember { mutableStateOf("") }

    var profileName by remember { mutableStateOf("") }
    var referenceSex by remember { mutableStateOf("FEMALE") }
    var bloodType by remember { mutableStateOf("UNKNOWN") }
    var unitSystem by remember { mutableStateOf("US_CONVENTIONAL") }

    val clipboard = LocalClipboardManager.current
    val clinicalColors = LocalClinicalColors.current
    val scrollState = rememberScrollState()

    val strength = remember(passphrase) { VaultCryptoEngine.evaluatePassphraseStrength(passphrase) }
    val matches = passphrase == confirmPassphrase && confirmPassphrase.isNotEmpty()
    val expectedLast4 = remember(recoveryKey) { recoveryKey.takeLast(4) }
    val verifyMatches = remember(recoveryVerifyLast4, expectedLast4) {
        VaultCryptoEngine.normalizeRecoveryKey(recoveryVerifyLast4) ==
            VaultCryptoEngine.normalizeRecoveryKey(expectedLast4)
    }

    LaunchedEffect(step) {
        scrollState.scrollTo(0)
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f),
                        MaterialTheme.colorScheme.background
                    )
                )
            )
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.statusBars,
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLowest,
                    tonalElevation = 2.dp
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .imePadding()
                    ) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 24.dp, vertical = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(modifier = Modifier.widthIn(max = 560.dp).fillMaxWidth()) {
                                when (step) {
                                    0 -> Button(
                                        onClick = { step = 1 },
                                        enabled = disclaimerAccepted,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(52.dp)
                                            .testTag("onboarding_start_button")
                                    ) {
                                        Text("Initialize Sovereign Vault")
                                    }

                                    1 -> Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { step = 0 },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(50.dp)
                                        ) { Text("Back") }
                                        Button(
                                            onClick = { step = 2 },
                                            enabled = strength.meetsMinimum && matches,
                                            modifier = Modifier
                                                .weight(1.5f)
                                                .height(50.dp)
                                                .testTag("passphrase_next_button")
                                        ) { Text("Continue") }
                                    }

                                    2 -> Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { step = 1 },
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(50.dp)
                                        ) { Text("Back") }
                                        Button(
                                            onClick = { step = 3 },
                                            enabled = recoveryConfirmed && verifyMatches,
                                            modifier = Modifier
                                                .weight(1.5f)
                                                .height(50.dp)
                                                .testTag("recovery_next_button")
                                        ) { Text("Verified") }
                                    }

                                    else -> Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { step = 2 },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(52.dp)
                                        ) { Text("Back") }
                                        Button(
                                            onClick = {
                                                viewModel.completeOnboarding(
                                                    passphrase = passphrase,
                                                    recoveryKey = recoveryKey,
                                                    profileName = profileName.ifBlank { "Primary Profile" },
                                                    referenceSex = referenceSex,
                                                    bloodType = bloodType,
                                                    unitSystem = unitSystem
                                                )
                                            },
                                            enabled = !isBusy,
                                            modifier = Modifier
                                                .weight(1.6f)
                                                .height(52.dp)
                                                .testTag("finish_onboarding_button")
                                        ) {
                                            if (isBusy) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text("Encrypting Vault…")
                                            } else {
                                                Text("Create Encrypted Vault")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 560.dp)
                        .verticalScroll(scrollState)
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    // Top Header & Stepper
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.HealthAndSafety,
                                    contentDescription = "BioCodex Vault",
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Column {
                                Text("BioCodex", style = MaterialTheme.typography.titleLarge)
                                Text(
                                    "Air-Gapped Clinical Vault",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Text(
                                "Step ${step + 1} / 4",
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    LinearProgressIndicator(
                        progress = { (step + 1) / 4f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                    )

                    errorMessage?.let { err ->
                        Surface(
                            color = clinicalColors.criticalContainer,
                            shape = MaterialTheme.shapes.medium,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = clinicalColors.critical)
                                Text(err, style = MaterialTheme.typography.bodySmall, color = clinicalColors.critical)
                            }
                        }
                    }

                    AnimatedContent(targetState = step, label = "onboarding_step") { currentStep ->
                        when (currentStep) {
                            0 -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text(
                                    "Own your lifelong medical history.",
                                    style = MaterialTheme.typography.headlineMedium
                                )
                                Text(
                                    "BioCodex stores your lab biomarkers, prescriptions, allergies, and encrypted PDFs strictly on your device — with zero internet permissions, zero cloud servers, and zero telemetry.",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                SecurityGuaranteeRow(
                                    icon = Icons.Outlined.WifiOff,
                                    title = "Strict Air-Gapped Enforcement",
                                    subtitle = "INTERNET permission is removed from the Android manifest at build time."
                                )
                                SecurityGuaranteeRow(
                                    icon = Icons.Outlined.EnhancedEncryption,
                                    title = "AES-256 SQLCipher + Chunked AEAD Vault",
                                    subtitle = "Database and attachments encrypted at rest; PDFs decrypt strictly in RAM."
                                )
                                SecurityGuaranteeRow(
                                    icon = Icons.AutoMirrored.Outlined.ShowChart,
                                    title = "159+ Clinical Biomarkers & Doctor Briefs",
                                    subtitle = "Automatic US ↔ SI conversions, multi-year charts, and 1-page printable summaries."
                                )

                                Card(
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
                                    shape = MaterialTheme.shapes.medium
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        verticalAlignment = Alignment.Top
                                    ) {
                                        Checkbox(
                                            checked = disclaimerAccepted,
                                            onCheckedChange = { disclaimerAccepted = it },
                                            modifier = Modifier.testTag("disclaimer_checkbox")
                                        )
                                        Column(modifier = Modifier.padding(start = 6.dp, top = 4.dp)) {
                                            Text("Personal Health Record Notice", style = MaterialTheme.typography.titleSmall)
                                            Spacer(Modifier.height(2.dp))
                                            Text(
                                                "I understand BioCodex is a personal medical organization tool, not a diagnostic medical device. I will verify critical lab values against original laboratory reports.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            1 -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Create Master Passphrase", style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    "Your passphrase derives a memory-hard Argon2id key to unlock your 256-bit vault encryption key. Minimum 12 characters.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = passphrase,
                                    onValueChange = { passphrase = it },
                                    label = { Text("Master Passphrase (12+ chars)") },
                                    singleLine = true,
                                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                    trailingIcon = {
                                        IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                            Icon(
                                                if (showPassphrase) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                                contentDescription = "Toggle passphrase visibility"
                                            )
                                        }
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("passphrase_input")
                                )

                                // Local zxcvbn-style entropy meter
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Strength: ${strength.label}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = when (strength.score) {
                                                0, 1 -> clinicalColors.critical
                                                2 -> clinicalColors.warning
                                                else -> clinicalColors.optimal
                                            }
                                        )
                                        Text(
                                            "${strength.entropyBits.toInt()} bits",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { (strength.score / 4f).coerceIn(0.05f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(6.dp)
                                            .clip(RoundedCornerShape(3.dp)),
                                        color = when (strength.score) {
                                            0, 1 -> clinicalColors.critical
                                            2 -> clinicalColors.warning
                                            else -> clinicalColors.optimal
                                        }
                                    )
                                    Text(
                                        strength.feedback,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                OutlinedTextField(
                                    value = confirmPassphrase,
                                    onValueChange = { confirmPassphrase = it },
                                    label = { Text("Confirm Master Passphrase") },
                                    singleLine = true,
                                    isError = confirmPassphrase.isNotEmpty() && !matches,
                                    supportingText = {
                                        if (confirmPassphrase.isNotEmpty() && !matches) {
                                            Text("Passphrases do not match")
                                        }
                                    },
                                    visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("confirm_passphrase_input")
                                )
                            }

                            2 -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Save Your Recovery Key", style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    "Because BioCodex has no cloud server, nobody can reset a forgotten passphrase. Write down this 32-character Crockford Base32 Recovery Key and store it safely offline.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary),
                                    shape = MaterialTheme.shapes.medium,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Text(
                                            recoveryKey,
                                            fontFamily = MonoFontFamily,
                                            style = MaterialTheme.typography.titleMedium,
                                            textAlign = TextAlign.Center,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        OutlinedButton(
                                            onClick = { clipboard.setText(AnnotatedString(recoveryKey)) }
                                        ) {
                                            Icon(Icons.Outlined.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy to Store Offline")
                                        }
                                    }
                                }

                                OutlinedTextField(
                                    value = recoveryVerifyLast4,
                                    onValueChange = { recoveryVerifyLast4 = it.uppercase().take(4) },
                                    label = { Text("Confirm last 4 characters ($expectedLast4)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("recovery_confirm_input")
                                )

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(
                                        checked = recoveryConfirmed,
                                        onCheckedChange = { recoveryConfirmed = it },
                                        modifier = Modifier.testTag("recovery_saved_checkbox")
                                    )
                                    Text(
                                        "I have recorded my Recovery Key offline.",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                            }

                            else -> Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Create First Profile", style = MaterialTheme.typography.headlineSmall)
                                Text(
                                    "BioCodex supports isolated profiles for yourself and family members. Reference sex is strictly used to pre-fill clinical laboratory reference ranges.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                OutlinedTextField(
                                    value = profileName,
                                    onValueChange = { profileName = it },
                                    label = { Text("Full Name (Optional)") },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("profile_name_input")
                                )

                                Text("Reference Lab Range Defaults", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf("FEMALE" to "Female", "MALE" to "Male", "CUSTOM" to "Custom").forEach { (key, label) ->
                                        FilterChip(
                                            selected = referenceSex == key,
                                            onClick = { referenceSex = key },
                                            label = { Text(label) }
                                        )
                                    }
                                }

                                Text("Preferred Lab Unit System", style = MaterialTheme.typography.labelLarge)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(
                                        selected = unitSystem == "US_CONVENTIONAL",
                                        onClick = { unitSystem = "US_CONVENTIONAL" },
                                        label = { Text("US (mg/dL, ng/mL)") }
                                    )
                                    FilterChip(
                                        selected = unitSystem == "SI",
                                        onClick = { unitSystem = "SI" },
                                        label = { Text("SI (mmol/L, nmol/L)") }
                                    )
                                }

                                Text("Blood Type", style = MaterialTheme.typography.labelLarge)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf("UNKNOWN" to "Unknown", "O_POS" to "O+", "O_NEG" to "O-", "A_POS" to "A+", "B_POS" to "B+").forEach { (k, lbl) ->
                                        FilterChip(
                                            selected = bloodType == k,
                                            onClick = { bloodType = k },
                                            label = { Text(lbl) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))
                }
            }
        }
    }
}

@Composable
private fun SecurityGuaranteeRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            }
        }
        Column {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun VaultLockScreen(
    viewModel: BioCodexViewModel,
    biometricAvailable: Boolean,
    biometricInvalidatedNotice: Boolean,
    isBusy: Boolean,
    errorMessage: String?
) {
    val context = LocalContext.current
    val clinicalColors = LocalClinicalColors.current
    var passphrase by remember { mutableStateOf("") }
    var showPassphrase by remember { mutableStateOf(false) }
    var recoveryMode by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var newPassInput by remember { mutableStateOf("") }

    fun launchBiometricUnlock() {
        val activity = context as? FragmentActivity ?: return
        val cipher = viewModel.prepareBiometricUnlockCipher() ?: return
        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    val authedCipher = result.cryptoObject?.cipher ?: return
                    viewModel.unlockWithAuthenticatedBiometric(authedCipher)
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock BioCodex Vault")
            .setSubtitle("Authenticate with Class 3 Strong Biometrics")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
            .setNegativeButtonText("Use Master Passphrase")
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                        MaterialTheme.colorScheme.background
                    )
                )
            ),
        color = androidx.compose.ui.graphics.Color.Transparent
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 440.dp)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(72.dp),
                    tonalElevation = 4.dp
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Filled.Lock,
                            contentDescription = "Vault Locked",
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("BioCodex Vault Locked", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Air-Gapped • AES-256 SQLCipher Encrypted",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (biometricInvalidatedNotice) {
                    Surface(
                        color = clinicalColors.warningContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Device biometrics changed so the Keystore slot was cleared for safety. Unlock with your Master Passphrase — zero data was lost.",
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = clinicalColors.warning
                        )
                    }
                }

                errorMessage?.let { err ->
                    Surface(
                        color = clinicalColors.criticalContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            err,
                            modifier = Modifier.padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = clinicalColors.critical
                        )
                    }
                }

                if (!recoveryMode) {
                    OutlinedTextField(
                        value = passphrase,
                        onValueChange = {
                            passphrase = it
                            viewModel.clearAuthError()
                        },
                        label = { Text("Master Passphrase") },
                        singleLine = true,
                        visualTransformation = if (showPassphrase) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showPassphrase = !showPassphrase }) {
                                Icon(
                                    if (showPassphrase) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                    contentDescription = "Toggle visibility"
                                )
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("unlock_passphrase_input")
                    )

                    Button(
                        onClick = { viewModel.unlockWithPassphrase(passphrase) },
                        enabled = passphrase.isNotEmpty() && !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("unlock_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Deriving Argon2id Key…")
                        } else {
                            Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock Vault")
                        }
                    }

                    if (biometricAvailable) {
                        OutlinedButton(
                            onClick = { launchBiometricUnlock() },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("biometric_unlock_button")
                        ) {
                            Icon(Icons.Filled.Fingerprint, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Unlock with Biometrics")
                        }
                    }

                    TextButton(onClick = { recoveryMode = true; viewModel.clearAuthError() }) {
                        Text("Forgot Passphrase? Unlock with Recovery Key")
                    }
                } else {
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = { recoveryInput = it.uppercase() },
                        label = { Text("32-Char Recovery Key (XXXX-XXXX-...)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("recovery_key_input")
                    )

                    OutlinedTextField(
                        value = newPassInput,
                        onValueChange = { newPassInput = it },
                        label = { Text("Optional: Set New Passphrase (12+ chars)") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    Button(
                        onClick = {
                            viewModel.unlockWithRecoveryKey(
                                recoveryKey = recoveryInput,
                                newPassphrase = newPassInput.ifBlank { null }
                            )
                        },
                        enabled = recoveryInput.length >= 16 && !isBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("recovery_unlock_button")
                    ) {
                        Text(if (isBusy) "Recovering Vault…" else "Recover & Unlock Vault")
                    }

                    TextButton(onClick = { recoveryMode = false; viewModel.clearAuthError() }) {
                        Text("Back to Master Passphrase")
                    }
                }
            }
        }
    }
}
