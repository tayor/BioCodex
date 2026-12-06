package app.biocodex.android.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.biocodex.android.core.crypto.BackupVerificationResult
import app.biocodex.android.core.crypto.BioCodexBackupManager
import app.biocodex.android.core.crypto.EncryptedBlobStore
import app.biocodex.android.core.crypto.VaultCryptoEngine
import app.biocodex.android.core.crypto.VaultMeta
import app.biocodex.android.core.database.*
import app.biocodex.android.core.domain.BiomarkerCatalogSeed
import app.biocodex.android.core.domain.ReferenceRangeEvaluator
import app.biocodex.android.core.domain.UnitConversionEngine
import app.biocodex.android.core.domain.ValueQualifier
import app.biocodex.android.core.pdf.DoctorSummaryConfig
import app.biocodex.android.core.pdf.DoctorSummaryPdfGenerator
import app.biocodex.android.core.pdf.GeneratedSummaryPdf
import app.biocodex.android.feature.ocr.ExtractedLabCandidate
import app.biocodex.android.feature.ocr.PdfExtractionOutcome
import app.biocodex.android.feature.ocr.PdfLabTextParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.GeneralSecurityException
import java.util.UUID
import javax.crypto.Cipher

sealed interface VaultAuthState {
    data object NeedsOnboarding : VaultAuthState
    data class Locked(
        val biometricAvailable: Boolean,
        val biometricInvalidatedNotice: Boolean = false
    ) : VaultAuthState
    data object Unlocked : VaultAuthState
}

data class LabEntryItemDraft(
    val biomarkerId: String,
    val rawValueText: String,
    val unit: String,
    val qualifier: ValueQualifier = ValueQualifier.EXACT,
    val qualitativeText: String? = null,
    val labRefLowText: String = "",
    val labRefHighText: String = "",
    val notes: String = ""
)

data class VaultSearchResults(
    val biomarkers: List<BiomarkerDefinitionEntity> = emptyList(),
    val documents: List<MedicalDocumentEntity> = emptyList(),
    val medications: List<MedicationEntity> = emptyList(),
    val conditions: List<ConditionEntity> = emptyList(),
    val visits: List<DoctorVisitEntity> = emptyList()
)

@OptIn(ExperimentalCoroutinesApi::class)
class BioCodexViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext

    private val _authState = MutableStateFlow<VaultAuthState>(
        if (VaultCryptoEngine.isVaultInitialized(appContext)) {
            val meta = VaultCryptoEngine.loadVaultMeta(appContext)
            VaultAuthState.Locked(biometricAvailable = meta?.biometricEnabled == true && meta.biometricSlot != null)
        } else {
            VaultAuthState.NeedsOnboarding
        }
    )
    val authState: StateFlow<VaultAuthState> = _authState.asStateFlow()

    private val _vaultMeta = MutableStateFlow<VaultMeta?>(VaultCryptoEngine.loadVaultMeta(appContext))
    val vaultMeta: StateFlow<VaultMeta?> = _vaultMeta.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    private val _darkThemeOverride = MutableStateFlow<Boolean?>(null)
    val darkThemeOverride: StateFlow<Boolean?> = _darkThemeOverride.asStateFlow()

    // In-memory cryptographic session — strictly cleared on lock
    private var activeDek: ByteArray? = null
    private val _dbFlow = MutableStateFlow<BioCodexDatabase?>(null)
    private var activeBlobStore: EncryptedBlobStore? = null
    private var backgroundedAtMillis: Long = 0L

    private val _activeProfileId = MutableStateFlow<String?>(null)

    val profiles: StateFlow<List<ProfileEntity>> = _dbFlow
        .flatMapLatest { db -> db?.profileDao()?.observeProfiles() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val activeProfile: StateFlow<ProfileEntity?> = combine(profiles, _activeProfileId) { list, selId ->
        list.firstOrNull { it.id == selId } ?: list.firstOrNull()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val biomarkerDefinitions: StateFlow<List<BiomarkerDefinitionEntity>> = _dbFlow
        .flatMapLatest { db -> db?.biomarkerDao()?.observeAllDefinitions() ?: flowOf(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val biomarkerPrefs: StateFlow<List<BiomarkerProfilePrefEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.biomarkerDao().observeProfilePrefs(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val labResults: StateFlow<List<LabResultWithSession>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.labDao().observeResultsForProfile(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val labSessions: StateFlow<List<LabSessionEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.labDao().observeSessions(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val documents: StateFlow<List<MedicalDocumentEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.documentDao().observeDocuments(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val medications: StateFlow<List<MedicationEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.clinicalHistoryDao().observeMedications(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allergies: StateFlow<List<AllergyEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.clinicalHistoryDao().observeAllergies(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val conditions: StateFlow<List<ConditionEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.clinicalHistoryDao().observeConditions(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaccinations: StateFlow<List<VaccinationEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.clinicalHistoryDao().observeVaccinations(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val visits: StateFlow<List<DoctorVisitEntity>> = combine(_dbFlow, activeProfile) { db, profile ->
        db to profile
    }.flatMapLatest { (db, profile) ->
        if (db != null && profile != null) db.clinicalHistoryDao().observeVisits(profile.id) else flowOf(emptyList())
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Assisted PDF Lab Extraction Review State
    private val _pendingExtraction = MutableStateFlow<PdfExtractionOutcome?>(null)
    val pendingExtraction: StateFlow<PdfExtractionOutcome?> = _pendingExtraction.asStateFlow()

    private val _pendingExtractionDocumentId = MutableStateFlow<String?>(null)
    val pendingExtractionDocumentId: StateFlow<String?> = _pendingExtractionDocumentId.asStateFlow()

    fun consumeSnackbar() {
        _snackbarMessage.value = null
    }

    fun showMessage(msg: String) {
        _snackbarMessage.value = msg
    }

    fun clearAuthError() {
        _authError.value = null
    }

    fun setDarkThemeOverride(dark: Boolean?) {
        _darkThemeOverride.value = dark
    }

    // --- Vault Lifecycle & Authentication ---

    fun completeOnboarding(
        passphrase: String,
        recoveryKey: String,
        profileName: String,
        referenceSex: String,
        bloodType: String,
        unitSystem: String
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            try {
                val chars = passphrase.toCharArray()
                val (dek, meta) = withContext(Dispatchers.Default) {
                    try {
                        VaultCryptoEngine.initializeVault(appContext, chars, recoveryKey)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                _vaultMeta.value = meta
                openVaultSession(dek)

                val db = _dbFlow.value ?: return@launch
                val firstProfileId = UUID.randomUUID().toString()
                val firstProfile = ProfileEntity(
                    id = firstProfileId,
                    displayName = profileName.trim().ifBlank { "Primary Profile" },
                    referenceSex = referenceSex,
                    bloodType = bloodType,
                    preferredUnitSystem = unitSystem,
                    accentColor = 0xFF0B6E6E.toInt()
                )
                db.profileDao().upsertProfile(firstProfile)
                _activeProfileId.value = firstProfileId

                _authState.value = VaultAuthState.Unlocked
            } catch (e: Exception) {
                _authError.value = e.message ?: "Failed to initialize encrypted vault."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun unlockWithPassphrase(passphrase: String) {
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            try {
                val chars = passphrase.toCharArray()
                val dek = withContext(Dispatchers.Default) {
                    try {
                        VaultCryptoEngine.unlockWithPassphrase(appContext, chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                openVaultSession(dek)
                _authState.value = VaultAuthState.Unlocked
            } catch (_: GeneralSecurityException) {
                _authError.value = "Incorrect passphrase. Please try again or use your Recovery Key."
            } catch (e: Exception) {
                _authError.value = e.message ?: "Unable to unlock vault."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun unlockWithRecoveryKey(recoveryKey: String, newPassphrase: String?) {
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            try {
                val dek = withContext(Dispatchers.Default) {
                    VaultCryptoEngine.unlockWithRecoveryKey(appContext, recoveryKey)
                }
                if (!newPassphrase.isNullOrBlank() && newPassphrase.length >= VaultCryptoEngine.MIN_PASSPHRASE_LENGTH) {
                    val npChars = newPassphrase.toCharArray()
                    try {
                        val updated = withContext(Dispatchers.Default) {
                            VaultCryptoEngine.changeMasterPassphrase(appContext, dek, npChars)
                        }
                        _vaultMeta.value = updated
                    } finally {
                        npChars.fill('\u0000')
                    }
                }
                openVaultSession(dek)
                _authState.value = VaultAuthState.Unlocked
                showMessage("Vault unlocked via Recovery Key.")
            } catch (_: GeneralSecurityException) {
                _authError.value = "Invalid Recovery Key. Check every 4-character group."
            } catch (e: Exception) {
                _authError.value = e.message ?: "Recovery unlock failed."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun prepareBiometricUnlockCipher(): Cipher? {
        val cipher = VaultCryptoEngine.getBiometricDecryptCipher(appContext)
        if (cipher == null) {
            _vaultMeta.value = VaultCryptoEngine.loadVaultMeta(appContext)
            _authState.value = VaultAuthState.Locked(
                biometricAvailable = false,
                biometricInvalidatedNotice = true
            )
        }
        return cipher
    }

    fun unlockWithAuthenticatedBiometric(cipher: Cipher) {
        viewModelScope.launch {
            _isBusy.value = true
            _authError.value = null
            try {
                val dek = withContext(Dispatchers.Default) {
                    VaultCryptoEngine.unlockWithBiometricCipher(appContext, cipher)
                }
                openVaultSession(dek)
                _authState.value = VaultAuthState.Unlocked
            } catch (_: Exception) {
                _authError.value = "Biometric decryption failed. Unlock with Master Passphrase."
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun enrollBiometricWithCipher(authenticatedEncryptCipher: Cipher) {
        val dek = activeDek ?: return
        viewModelScope.launch {
            try {
                val updated = withContext(Dispatchers.Default) {
                    VaultCryptoEngine.enrollBiometricSlot(appContext, dek, authenticatedEncryptCipher)
                }
                _vaultMeta.value = updated
                showMessage("Strong Biometric Unlock enabled.")
            } catch (e: Exception) {
                showMessage("Biometric enrollment failed: ${e.message}")
            }
        }
    }

    fun disableBiometrics() {
        VaultCryptoEngine.disableBiometricSlot(appContext)
        _vaultMeta.value = VaultCryptoEngine.loadVaultMeta(appContext)
        showMessage("Biometric Unlock disabled.")
    }

    fun changeMasterPassphrase(currentPassphrase: String, newPassphrase: String, onResult: (Boolean, String) -> Unit) {
        val dek = activeDek ?: return onResult(false, "Vault is locked")
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val curChars = currentPassphrase.toCharArray()
                val newChars = newPassphrase.toCharArray()
                val verified = withContext(Dispatchers.Default) {
                    try {
                        val testDek = VaultCryptoEngine.unlockWithPassphrase(appContext, curChars)
                        val match = testDek.contentEquals(dek)
                        VaultCryptoEngine.zeroize(testDek)
                        match
                    } catch (_: Exception) {
                        false
                    } finally {
                        curChars.fill('\u0000')
                    }
                }
                if (!verified) {
                    newChars.fill('\u0000')
                    onResult(false, "Current passphrase is incorrect.")
                    return@launch
                }
                val updated = withContext(Dispatchers.Default) {
                    try {
                        VaultCryptoEngine.changeMasterPassphrase(appContext, dek, newChars)
                    } finally {
                        newChars.fill('\u0000')
                    }
                }
                _vaultMeta.value = updated
                onResult(true, "Master passphrase updated cleanly.")
            } catch (e: Exception) {
                onResult(false, e.message ?: "Failed to update passphrase")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun updateSecuritySettings(autoLockMinutes: Int? = null, flagSecureEnabled: Boolean? = null) {
        val updated = VaultCryptoEngine.updateSettingsMeta(appContext) { meta ->
            meta.copy(
                autoLockMinutes = autoLockMinutes ?: meta.autoLockMinutes,
                flagSecureEnabled = flagSecureEnabled ?: meta.flagSecureEnabled
            )
        }
        _vaultMeta.value = updated
    }

    fun onAppBackgrounded() {
        if (_authState.value is VaultAuthState.Unlocked) {
            backgroundedAtMillis = System.currentTimeMillis()
            val timeoutMin = _vaultMeta.value?.autoLockMinutes ?: 5
            if (timeoutMin == 0) {
                lockVault()
            }
        }
    }

    fun onAppForegrounded() {
        if (_authState.value is VaultAuthState.Unlocked && backgroundedAtMillis > 0L) {
            val timeoutMin = _vaultMeta.value?.autoLockMinutes ?: 5
            val elapsedMs = System.currentTimeMillis() - backgroundedAtMillis
            if (timeoutMin == 0 || elapsedMs >= timeoutMin * 60_000L) {
                lockVault()
            }
            backgroundedAtMillis = 0L
        }
    }

    /**
     * Immediately purges in-memory DEK, closes SQLCipher connections, closes proxy FD threads,
     * and returns to the Lock Screen.
     */
    fun lockVault() {
        VaultCryptoEngine.zeroize(activeDek)
        activeDek = null
        activeBlobStore?.close()
        activeBlobStore = null
        _dbFlow.value?.close()
        _dbFlow.value = null
        _pendingExtraction.value = null
        _pendingExtractionDocumentId.value = null
        // Purge any transient export share files from cacheDir
        File(appContext.cacheDir, "exports").deleteRecursively()

        val meta = VaultCryptoEngine.loadVaultMeta(appContext)
        _vaultMeta.value = meta
        _authState.value = if (meta != null) {
            VaultAuthState.Locked(biometricAvailable = meta.biometricEnabled && meta.biometricSlot != null)
        } else {
            VaultAuthState.NeedsOnboarding
        }
    }

    private suspend fun openVaultSession(dek: ByteArray) {
        val dbKey = VaultCryptoEngine.deriveDbKey(dek)
        val fileRootKey = VaultCryptoEngine.deriveFileRootKey(dek)
        val db = withContext(Dispatchers.IO) {
            val database = BioCodexDatabase.openEncrypted(appContext, dbKey)
            // Pre-seed 159 clinical biomarkers if empty
            if (database.biomarkerDao().countDefinitions() == 0) {
                database.biomarkerDao().upsertDefinitions(BiomarkerCatalogSeed.allDefinitions)
            }
            database
        }
        VaultCryptoEngine.zeroize(dbKey)

        val blobStore = EncryptedBlobStore(appContext, fileRootKey)
        // Crash-safe orphan blob GC
        withContext(Dispatchers.IO) {
            val activeBlobs = db.documentDao().getAllBlobUuids().toSet()
            blobStore.sweepOrphanBlobs(activeBlobs)
        }

        activeDek = dek
        activeBlobStore = blobStore
        _dbFlow.value = db

        val existingProfiles = withContext(Dispatchers.IO) { db.profileDao().getAllProfiles() }
        if (_activeProfileId.value == null || existingProfiles.none { it.id == _activeProfileId.value }) {
            _activeProfileId.value = existingProfiles.firstOrNull()?.id
        }
    }

    private fun incrementBackupCounter() {
        val updated = VaultCryptoEngine.updateSettingsMeta(appContext) {
            it.copy(recordsSinceLastBackup = it.recordsSinceLastBackup + 1)
        }
        _vaultMeta.value = updated
    }

    // --- Profile CRUD ---

    fun selectProfile(profileId: String) {
        _activeProfileId.value = profileId
    }

    fun saveProfile(profile: ProfileEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.profileDao().upsertProfile(profile)
            if (_activeProfileId.value == null) {
                _activeProfileId.value = profile.id
            }
            incrementBackupCounter()
            showMessage("Profile saved: ${profile.displayName}")
        }
    }

    fun updateActiveProfileUnitSystem(unitSystem: String) {
        val profile = activeProfile.value ?: return
        saveProfile(profile.copy(preferredUnitSystem = unitSystem))
    }

    fun toggleNkdaConfirmed(confirmed: Boolean) {
        val profile = activeProfile.value ?: return
        saveProfile(profile.copy(nkdaConfirmed = confirmed))
    }

    fun deleteProfileWithVerification(profileId: String, passphrase: String, onResult: (Boolean, String) -> Unit) {
        val db = _dbFlow.value ?: return onResult(false, "Vault locked")
        val dek = activeDek ?: return onResult(false, "Vault locked")
        viewModelScope.launch {
            val verified = withContext(Dispatchers.Default) {
                val chars = passphrase.toCharArray()
                try {
                    val check = VaultCryptoEngine.unlockWithPassphrase(appContext, chars)
                    val ok = check.contentEquals(dek)
                    VaultCryptoEngine.zeroize(check)
                    ok
                } catch (_: Exception) {
                    false
                } finally {
                    chars.fill('\u0000')
                }
            }
            if (!verified) {
                onResult(false, "Incorrect passphrase.")
                return@launch
            }
            withContext(Dispatchers.IO) {
                val blobsToShred = db.documentDao().getBlobUuidsForProfile(profileId)
                db.profileDao().deleteProfile(profileId)
                blobsToShred.forEach { activeBlobStore?.shredBlob(it) }
                val remaining = db.profileDao().getAllProfiles()
                if (_activeProfileId.value == profileId) {
                    _activeProfileId.value = remaining.firstOrNull()?.id
                }
            }
            incrementBackupCounter()
            onResult(true, "Profile and encrypted attachments securely shredded.")
        }
    }

    // --- Biomarker & Lab Logging ---

    fun createCustomBiomarker(
        name: String,
        category: String,
        usUnit: String,
        siUnit: String,
        factor: Double,
        lowUs: Double?,
        highUs: Double?
    ) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val def = BiomarkerDefinitionEntity(
                id = "custom_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                aliasesJson = "[]",
                category = category,
                canonicalUnit = siUnit.ifBlank { usUnit },
                usUnit = usUnit.trim(),
                siUnit = siUnit.trim().ifBlank { usUnit.trim() },
                usToSiFactor = if (factor > 0) factor else 1.0,
                decimalPrecision = 2,
                defaultMaleLowUs = lowUs,
                defaultMaleHighUs = highUs,
                defaultFemaleLowUs = lowUs,
                defaultFemaleHighUs = highUs,
                isCustom = true
            )
            db.biomarkerDao().upsertDefinition(def)
            incrementBackupCounter()
            showMessage("Added custom biomarker: ${def.name}")
        }
    }

    fun toggleBiomarkerPin(biomarkerId: String) {
        val db = _dbFlow.value ?: return
        val profile = activeProfile.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.biomarkerDao().getPref(profile.id, biomarkerId)
            val updated = existing?.copy(isPinned = !existing.isPinned)
                ?: BiomarkerProfilePrefEntity(profileId = profile.id, biomarkerId = biomarkerId, isPinned = true)
            db.biomarkerDao().upsertPref(updated)
        }
    }

    fun updateBiomarkerOptimalRange(
        biomarkerId: String,
        optLowInDisplayUnit: Double?,
        optHighInDisplayUnit: Double?,
        displayUnit: String,
        overrideUnit: String? = null
    ) {
        val db = _dbFlow.value ?: return
        val profile = activeProfile.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val def = db.biomarkerDao().getDefinitionById(biomarkerId) ?: return@launch
            val existing = db.biomarkerDao().getPref(profile.id, biomarkerId)
            val lowCan = optLowInDisplayUnit?.let { UnitConversionEngine.toCanonical(it, displayUnit, def) }
            val highCan = optHighInDisplayUnit?.let { UnitConversionEngine.toCanonical(it, displayUnit, def) }
            val updated = (existing ?: BiomarkerProfilePrefEntity(profile.id, biomarkerId)).copy(
                optimalLowCanonical = lowCan,
                optimalHighCanonical = highCan,
                overrideDisplayUnit = overrideUnit ?: existing?.overrideDisplayUnit
            )
            db.biomarkerDao().upsertPref(updated)

            // Re-evaluate flags for existing results of this biomarker
            val results = db.labDao().getResultsForProfileOnce(profile.id).filter { it.biomarkerId == biomarkerId }
            val updatedRows = results.map { r ->
                val flag = ReferenceRangeEvaluator.evaluateFlag(
                    canonicalValue = r.canonicalValue,
                    qualifier = ValueQualifier.fromString(r.valueQualifier),
                    labLowCanonical = r.labRefLowCanonical,
                    labHighCanonical = r.labRefHighCanonical,
                    optimalLowCanonical = lowCan,
                    optimalHighCanonical = highCan
                )
                LabResultEntity(
                    id = r.resultId, sessionId = r.sessionId, profileId = r.profileId,
                    biomarkerId = r.biomarkerId, rawValue = r.rawValue, rawUnit = r.rawUnit,
                    valueQualifier = r.valueQualifier, qualitativeText = r.qualitativeText,
                    canonicalValue = r.canonicalValue, labRefLowRaw = r.labRefLowRaw,
                    labRefHighRaw = r.labRefHighRaw, labRefLowCanonical = r.labRefLowCanonical,
                    labRefHighCanonical = r.labRefHighCanonical, flagStatus = flag.name, notes = r.resultNotes
                )
            }
            if (updatedRows.isNotEmpty()) db.labDao().upsertResults(updatedRows)
            showMessage("Updated optimal target range for ${def.name}")
        }
    }

    fun setBiomarkerDisplayUnitOverride(biomarkerId: String, unit: String?) {
        val db = _dbFlow.value ?: return
        val profile = activeProfile.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val existing = db.biomarkerDao().getPref(profile.id, biomarkerId)
            val updated = (existing ?: BiomarkerProfilePrefEntity(profile.id, biomarkerId)).copy(
                overrideDisplayUnit = unit
            )
            db.biomarkerDao().upsertPref(updated)
        }
    }

    fun saveLabSessionBatch(
        collectedAt: Long,
        labFacility: String,
        orderingPhysician: String,
        fastingStatus: String,
        notes: String,
        linkedDocumentId: String? = null,
        entries: List<LabEntryItemDraft>,
        onComplete: () -> Unit = {}
    ) {
        val db = _dbFlow.value ?: return
        val profile = activeProfile.value ?: return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                val defsById = db.biomarkerDao().getAllDefinitions().associateBy { it.id }
                val prefsById = db.biomarkerDao().getAllPrefs()
                    .filter { it.profileId == profile.id }
                    .associateBy { it.biomarkerId }

                val sessionId = UUID.randomUUID().toString()
                val session = LabSessionEntity(
                    id = sessionId,
                    profileId = profile.id,
                    collectedAt = collectedAt,
                    labFacility = labFacility.trim(),
                    orderingPhysician = orderingPhysician.trim(),
                    fastingStatus = fastingStatus,
                    linkedDocumentId = linkedDocumentId,
                    notes = notes.trim()
                )

                val resultEntities = entries.mapNotNull { draft ->
                    val def = defsById[draft.biomarkerId] ?: return@mapNotNull null
                    val pref = prefsById[draft.biomarkerId]
                    val parsedVal = if (draft.qualifier == ValueQualifier.QUALITATIVE) null
                    else UnitConversionEngine.parseLocaleDouble(draft.rawValueText)
                    if (draft.qualifier != ValueQualifier.QUALITATIVE && parsedVal == null) return@mapNotNull null

                    val canonicalVal = parsedVal?.let { UnitConversionEngine.toCanonical(it, draft.unit, def) }
                    val lowRaw = UnitConversionEngine.parseLocaleDouble(draft.labRefLowText)
                        ?: UnitConversionEngine.defaultRefRangeInUnit(def, profile.referenceSex, draft.unit).first
                    val highRaw = UnitConversionEngine.parseLocaleDouble(draft.labRefHighText)
                        ?: UnitConversionEngine.defaultRefRangeInUnit(def, profile.referenceSex, draft.unit).second
                    val lowCan = lowRaw?.let { UnitConversionEngine.toCanonical(it, draft.unit, def) }
                    val highCan = highRaw?.let { UnitConversionEngine.toCanonical(it, draft.unit, def) }

                    val flag = ReferenceRangeEvaluator.evaluateFlag(
                        canonicalValue = canonicalVal,
                        qualifier = draft.qualifier,
                        labLowCanonical = lowCan,
                        labHighCanonical = highCan,
                        optimalLowCanonical = pref?.optimalLowCanonical,
                        optimalHighCanonical = pref?.optimalHighCanonical
                    )

                    LabResultEntity(
                        id = UUID.randomUUID().toString(),
                        sessionId = sessionId,
                        profileId = profile.id,
                        biomarkerId = def.id,
                        rawValue = parsedVal,
                        rawUnit = draft.unit,
                        valueQualifier = draft.qualifier.name,
                        qualitativeText = draft.qualitativeText,
                        canonicalValue = canonicalVal,
                        labRefLowRaw = lowRaw,
                        labRefHighRaw = highRaw,
                        labRefLowCanonical = lowCan,
                        labRefHighCanonical = highCan,
                        flagStatus = flag.name,
                        notes = draft.notes.trim()
                    )
                }

                if (resultEntities.isNotEmpty()) {
                    db.labDao().insertSessionWithResults(session, resultEntities)
                    if (linkedDocumentId != null) {
                        db.documentDao().upsertLink(DocumentLinkEntity(linkedDocumentId, "LAB_SESSION", sessionId))
                    }
                    incrementBackupCounter()
                }
            }
            showMessage("Logged ${entries.size} biomarker result(s) to encrypted vault.")
            onComplete()
        }
    }

    fun deleteLabResult(resultId: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.labDao().deleteResult(resultId)
            showMessage("Lab result removed.")
        }
    }

    // --- Encrypted Document Vault & Assisted PDF Lab Extraction ---

    fun importDocumentFromSaf(
        uri: Uri,
        title: String,
        docType: String,
        facilityOrDoctor: String,
        documentDate: Long,
        tags: List<String>,
        notes: String,
        compressImages: Boolean,
        runLabTextExtraction: Boolean,
        onExtractionReady: (Boolean) -> Unit = {}
    ) {
        val db = _dbFlow.value ?: return
        val blobStore = activeBlobStore ?: return
        val profile = activeProfile.value ?: return

        viewModelScope.launch {
            _isBusy.value = true
            try {
                val mimeType = appContext.contentResolver.getType(uri) ?: "application/pdf"
                val rawBytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Cannot read selected file")
                }

                if (rawBytes.size > 100 * 1024 * 1024) {
                    showMessage("File exceeds 100 MB vault safety limit.")
                    return@launch
                }

                val isPdf = mimeType.contains("pdf", ignoreCase = true) ||
                    (rawBytes.size >= 5 && String(rawBytes, 0, 5) == "%PDF-")

                val processedBytes = withContext(Dispatchers.Default) {
                    if (isPdf) {
                        if (rawBytes.size < 5 || String(rawBytes, 0, 5) != "%PDF-") {
                            throw IllegalArgumentException("Invalid or corrupted PDF file header.")
                        }
                        rawBytes
                    } else {
                        // Strip EXIF/GPS metadata in RAM before encrypting
                        blobStore.stripExifAndNormalizeImage(rawBytes, compress = compressImages)
                    }
                }

                val extraction = if (isPdf) {
                    withContext(Dispatchers.Default) {
                        val defs = db.biomarkerDao().getAllDefinitions()
                        PdfLabTextParser.extractPdfTextAndParseLabs(appContext, processedBytes, defs)
                    }
                } else {
                    null
                }

                val stored = withContext(Dispatchers.IO) {
                    blobStore.writeEncryptedBlob(profile.id, processedBytes)
                }

                val docId = UUID.randomUUID().toString()
                val tagsJson = tags.filter { it.isNotBlank() }
                    .joinToString(prefix = "[", postfix = "]") { "\"${it.trim().replace("\"", "\\\"")}\"" }

                val docEntity = MedicalDocumentEntity(
                    id = docId,
                    profileId = profile.id,
                    title = title.trim().ifBlank { if (isPdf) "Lab Report PDF" else "Medical Image" },
                    docType = docType,
                    documentDate = documentDate,
                    facilityOrDoctor = facilityOrDoctor.trim().ifBlank { extraction?.detectedFacility.orEmpty() },
                    mimeType = if (isPdf) "application/pdf" else "image/jpeg",
                    blobUuid = stored.blobUuid,
                    fileSizeBytes = stored.plaintextSize,
                    sha256Plaintext = stored.sha256Hex,
                    pageCount = extraction?.pageCount ?: 1,
                    extractedText = extraction?.fullText.orEmpty(),
                    tagsJson = tagsJson,
                    notes = notes.trim()
                )

                withContext(Dispatchers.IO) {
                    db.documentDao().upsertDocument(docEntity)
                }
                incrementBackupCounter()

                if (runLabTextExtraction && extraction != null && extraction.candidates.isNotEmpty()) {
                    _pendingExtraction.value = extraction
                    _pendingExtractionDocumentId.value = docId
                    onExtractionReady(true)
                } else {
                    showMessage("Encrypted & stored in Vault (${docEntity.title}).")
                    onExtractionReady(false)
                }
            } catch (e: Exception) {
                showMessage("Import failed: ${e.message}")
                onExtractionReady(false)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun saveSecureCameraCapture(
        rawJpegBytes: ByteArray,
        title: String,
        docType: String,
        facilityOrDoctor: String,
        compress: Boolean = true,
        onSaved: () -> Unit
    ) {
        val db = _dbFlow.value ?: return
        val blobStore = activeBlobStore ?: return
        val profile = activeProfile.value ?: return

        viewModelScope.launch {
            _isBusy.value = true
            try {
                val cleanBytes = withContext(Dispatchers.Default) {
                    blobStore.stripExifAndNormalizeImage(rawJpegBytes, compress = compress)
                }
                val stored = withContext(Dispatchers.IO) {
                    blobStore.writeEncryptedBlob(profile.id, cleanBytes)
                }
                val doc = MedicalDocumentEntity(
                    id = UUID.randomUUID().toString(),
                    profileId = profile.id,
                    title = title.trim().ifBlank { "Secure Capture" },
                    docType = docType,
                    documentDate = System.currentTimeMillis(),
                    facilityOrDoctor = facilityOrDoctor.trim(),
                    mimeType = "image/jpeg",
                    blobUuid = stored.blobUuid,
                    fileSizeBytes = stored.plaintextSize,
                    sha256Plaintext = stored.sha256Hex,
                    pageCount = 1
                )
                withContext(Dispatchers.IO) {
                    db.documentDao().upsertDocument(doc)
                }
                incrementBackupCounter()
                showMessage("Photo stripped of EXIF & encrypted directly in Vault.")
                onSaved()
            } catch (e: Exception) {
                showMessage("Capture encryption failed: ${e.message}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun commitVerifiedLabExtraction(
        candidates: List<ExtractedLabCandidate>,
        collectedAt: Long,
        labFacility: String,
        fastingStatus: String,
        onDone: () -> Unit
    ) {
        val selected = candidates.filter { it.isSelected && it.parsedValue != null }
        val drafts = selected.map { c ->
            LabEntryItemDraft(
                biomarkerId = c.matchedBiomarker.id,
                rawValueText = c.rawValueText,
                unit = c.detectedUnit,
                qualifier = c.qualifier,
                labRefLowText = c.refLowText,
                labRefHighText = c.refHighText
            )
        }
        val docId = _pendingExtractionDocumentId.value
        saveLabSessionBatch(
            collectedAt = collectedAt,
            labFacility = labFacility,
            orderingPhysician = "",
            fastingStatus = fastingStatus,
            notes = "Verified from offline PDF text extraction",
            linkedDocumentId = docId,
            entries = drafts
        ) {
            _pendingExtraction.value = null
            _pendingExtractionDocumentId.value = null
            onDone()
        }
    }

    fun clearPendingExtraction() {
        _pendingExtraction.value = null
        _pendingExtractionDocumentId.value = null
    }

    fun parseExistingDocumentForLabs(doc: MedicalDocumentEntity, onReady: (Boolean) -> Unit) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val defs = withContext(Dispatchers.IO) { db.biomarkerDao().getAllDefinitions() }
                val outcome = withContext(Dispatchers.Default) {
                    if (doc.extractedText.isNotBlank()) {
                        PdfLabTextParser.parseTextToCandidates(doc.extractedText, doc.pageCount, defs)
                    } else {
                        val bytes = activeBlobStore?.readFullPlaintext(doc.profileId, doc.blobUuid)
                            ?: ByteArray(0)
                        PdfLabTextParser.extractPdfTextAndParseLabs(appContext, bytes, defs)
                    }
                }
                if (outcome.candidates.isNotEmpty()) {
                    _pendingExtraction.value = outcome
                    _pendingExtractionDocumentId.value = doc.id
                    onReady(true)
                } else {
                    showMessage("No structured lab table rows detected in this PDF.")
                    onReady(false)
                }
            } catch (e: Exception) {
                showMessage("PDF extraction error: ${e.message}")
                onReady(false)
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun openEncryptedPdfDescriptor(doc: MedicalDocumentEntity): ParcelFileDescriptor? {
        val store = activeBlobStore ?: return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            store.openEncryptedPdfDescriptor(doc.profileId, doc.blobUuid)
        } else {
            null
        }
    }

    suspend fun readDecryptedBlobInMemory(doc: MedicalDocumentEntity): ByteArray? = withContext(Dispatchers.IO) {
        try {
            activeBlobStore?.readFullPlaintext(doc.profileId, doc.blobUuid)
        } catch (_: Exception) {
            null
        }
    }

    fun deleteDocument(doc: MedicalDocumentEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.documentDao().deleteDocument(doc.id)
            activeBlobStore?.shredBlob(doc.blobUuid)
            showMessage("Document shredded from Vault.")
        }
    }

    // --- Clinical History CRUD ---

    fun saveMedication(med: MedicationEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().upsertMedication(med)
            incrementBackupCounter()
            showMessage("Medication saved: ${med.name}")
        }
    }

    fun deleteMedication(id: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().deleteMedication(id)
        }
    }

    fun saveAllergy(allergy: AllergyEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().upsertAllergy(allergy)
            incrementBackupCounter()
            showMessage("Allergy saved: ${allergy.allergen}")
        }
    }

    fun deleteAllergy(id: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().deleteAllergy(id)
        }
    }

    fun saveCondition(condition: ConditionEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().upsertCondition(condition)
            incrementBackupCounter()
            showMessage("Saved: ${condition.name}")
        }
    }

    fun deleteCondition(id: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().deleteCondition(id)
        }
    }

    fun saveVaccination(v: VaccinationEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().upsertVaccination(v)
            incrementBackupCounter()
            showMessage("Vaccination saved: ${v.vaccineName}")
        }
    }

    fun deleteVaccination(id: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().deleteVaccination(id)
        }
    }

    fun saveVisit(visit: DoctorVisitEntity) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().upsertVisit(visit)
            incrementBackupCounter()
            showMessage("Visit saved: ${visit.clinicianName}")
        }
    }

    fun deleteVisit(id: String) {
        val db = _dbFlow.value ?: return
        viewModelScope.launch(Dispatchers.IO) {
            db.clinicalHistoryDao().deleteVisit(id)
        }
    }

    // --- Offline Global Search ---

    suspend fun searchActiveProfileVault(query: String): VaultSearchResults = withContext(Dispatchers.IO) {
        val db = _dbFlow.value ?: return@withContext VaultSearchResults()
        val profile = activeProfile.value ?: return@withContext VaultSearchResults()
        val q = query.trim()
        if (q.isBlank()) return@withContext VaultSearchResults()

        val defs = biomarkerDefinitions.value.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.aliasesJson.contains(q, ignoreCase = true) ||
                it.category.contains(q, ignoreCase = true) ||
                (it.loincCode?.contains(q, ignoreCase = true) == true)
        }.take(15)
        val docs = db.documentDao().searchDocuments(profile.id, q).take(15)
        val meds = medications.value.filter {
            it.name.contains(q, ignoreCase = true) || it.reason.contains(q, ignoreCase = true) || it.notes.contains(q, ignoreCase = true)
        }
        val conds = conditions.value.filter {
            it.name.contains(q, ignoreCase = true) || it.icd10Code.contains(q, ignoreCase = true) || it.notes.contains(q, ignoreCase = true)
        }
        val vis = visits.value.filter {
            it.clinicianName.contains(q, ignoreCase = true) || it.specialty.contains(q, ignoreCase = true) ||
                it.chiefComplaint.contains(q, ignoreCase = true) || it.notes.contains(q, ignoreCase = true)
        }
        VaultSearchResults(defs, docs, meds, conds, vis)
    }

    // --- Doctor Visit Summary PDF Generation ---

    suspend fun generateDoctorSummaryPdf(config: DoctorSummaryConfig): GeneratedSummaryPdf? = withContext(Dispatchers.Default) {
        val profile = activeProfile.value ?: return@withContext null
        DoctorSummaryPdfGenerator.generate(
            profile = profile,
            allergies = allergies.value,
            conditions = conditions.value,
            medications = medications.value,
            labResults = labResults.value,
            definitionsById = biomarkerDefinitions.value.associateBy { it.id },
            prefsById = biomarkerPrefs.value.associateBy { it.biomarkerId },
            visits = visits.value,
            config = config
        )
    }

    fun writeTransientSharePdf(pdfBytes: ByteArray, fileName: String): File {
        val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
        // Clean older transient files first
        exportDir.listFiles()?.forEach { it.delete() }
        val file = File(exportDir, fileName)
        FileOutputStream(file).use { it.write(pdfBytes) }
        return file
    }

    // --- Encrypted Backups (.biocodex) & CSV/JSON Exports ---

    fun exportEncryptedBackup(uri: Uri, passphrase: String, onDone: (BackupVerificationResult) -> Unit) {
        val db = _dbFlow.value ?: return
        val store = activeBlobStore ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val chars = passphrase.toCharArray()
                val res = withContext(Dispatchers.IO) {
                    try {
                        BioCodexBackupManager.exportEncryptedArchive(appContext, uri, db, store, chars)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                _vaultMeta.value = VaultCryptoEngine.loadVaultMeta(appContext)
                onDone(res)
            } catch (e: Exception) {
                onDone(BackupVerificationResult(false, errorMessage = e.message))
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun verifyBackupArchive(uri: Uri, passphrase: String, onDone: (BackupVerificationResult) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val chars = passphrase.toCharArray()
            val res = withContext(Dispatchers.IO) {
                try {
                    BioCodexBackupManager.verifyEncryptedArchive(appContext, uri, chars)
                } finally {
                    chars.fill('\u0000')
                }
            }
            _isBusy.value = false
            onDone(res)
        }
    }

    fun restoreBackupArchive(uri: Uri, passphrase: String, onDone: (BackupVerificationResult) -> Unit) {
        val db = _dbFlow.value ?: return
        val store = activeBlobStore ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                val chars = passphrase.toCharArray()
                val res = withContext(Dispatchers.IO) {
                    try {
                        BioCodexBackupManager.restoreEncryptedArchive(appContext, uri, chars, db, store)
                    } finally {
                        chars.fill('\u0000')
                    }
                }
                val allProfiles = withContext(Dispatchers.IO) { db.profileDao().getAllProfiles() }
                _activeProfileId.value = allProfiles.firstOrNull()?.id
                onDone(res)
            } catch (e: Exception) {
                onDone(BackupVerificationResult(false, errorMessage = e.message ?: "Restore failed"))
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportCsv(uri: Uri) {
        val profile = activeProfile.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                withContext(Dispatchers.IO) {
                    BioCodexBackupManager.exportProfileLabsCsv(
                        appContext, uri, profile, labResults.value,
                        biomarkerDefinitions.value.associateBy { it.id }
                    )
                }
                showMessage("Exported biomarker history to CSV.")
            } catch (e: Exception) {
                showMessage("CSV export failed: ${e.message}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    fun exportJson(uri: Uri) {
        val profile = activeProfile.value ?: return
        viewModelScope.launch {
            _isBusy.value = true
            try {
                withContext(Dispatchers.IO) {
                    BioCodexBackupManager.exportProfileLabsJson(
                        appContext, uri, profile, labResults.value,
                        biomarkerDefinitions.value.associateBy { it.id }
                    )
                }
                showMessage("Exported biomarker history to JSON.")
            } catch (e: Exception) {
                showMessage("JSON export failed: ${e.message}")
            } finally {
                _isBusy.value = false
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        VaultCryptoEngine.zeroize(activeDek)
        activeBlobStore?.close()
        _dbFlow.value?.close()
    }
}
