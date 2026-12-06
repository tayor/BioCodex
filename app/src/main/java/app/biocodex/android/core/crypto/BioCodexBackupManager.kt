package app.biocodex.android.core.crypto

import android.content.Context
import android.net.Uri
import app.biocodex.android.core.database.*
import app.biocodex.android.core.domain.UnitConversionEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Arrays
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class BackupVerificationResult(
    val valid: Boolean,
    val createdAt: Long = 0L,
    val profileCount: Int = 0,
    val labResultCount: Int = 0,
    val documentCount: Int = 0,
    val errorMessage: String? = null
)

/**
 * Authenticated, Passphrase-Encrypted Portable Backup Manager (.biocodex archive)
 * plus Plaintext CSV / JSON structured biomarker portability exporters.
 *
 * Binary container format:
 *   MAGIC ("BIOCODEX", 8B) || Version (2B) || ArgonMemKb (4B) || ArgonIter (4B) ||
 *   ArgonPar (4B) || Salt (32B) || IV (12B) || AES-256-GCM(ZIP[manifest.json, vault_snapshot.json, blobs])
 *   with the entire 66-byte header bound as GCM AAD for tamper detection.
 */
object BioCodexBackupManager {

    private val MAGIC = "BIOCODEX".toByteArray(StandardCharsets.US_ASCII)
    private const val FORMAT_VERSION: Short = 1
    private const val HEADER_BYTES = 8 + 2 + 4 + 4 + 4 + 32 + 12 // 66 bytes
    private const val AES_GCM = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private val secureRandom = SecureRandom()

    suspend fun exportEncryptedArchive(
        context: Context,
        targetUri: Uri,
        db: BioCodexDatabase,
        blobStore: EncryptedBlobStore,
        backupPassphrase: CharArray
    ): BackupVerificationResult {
        val snapshotJson = serializeDatabaseToJson(db)
        val snapshotBytes = snapshotJson.toString().toByteArray(StandardCharsets.UTF_8)
        val docs = db.documentDao().getAllDocuments()

        val checksums = JSONObject()
        checksums.put("vault_snapshot.json", sha256Hex(snapshotBytes))

        val zipBaos = ByteArrayOutputStream()
        ZipOutputStream(zipBaos).use { zos ->
            zos.putNextEntry(ZipEntry("vault_snapshot.json"))
            zos.write(snapshotBytes)
            zos.closeEntry()

            for (doc in docs) {
                try {
                    val plainBlob = blobStore.readFullPlaintext(doc.profileId, doc.blobUuid)
                    val entryName = "blobs/${doc.blobUuid}.bin"
                    checksums.put(entryName, sha256Hex(plainBlob))
                    zos.putNextEntry(ZipEntry(entryName))
                    zos.write(plainBlob)
                    zos.closeEntry()
                } catch (_: Exception) {
                    // Skip missing blob cleanly
                }
            }

            val manifest = JSONObject().apply {
                put("formatVersion", FORMAT_VERSION.toInt())
                put("appVersion", "1.0.0")
                put("createdAt", System.currentTimeMillis())
                put("profileCount", db.profileDao().getAllProfiles().size)
                put("labResultCount", db.labDao().getAllResults().size)
                put("documentCount", docs.size)
                put("checksums", checksums)
            }
            zos.putNextEntry(ZipEntry("manifest.json"))
            zos.write(manifest.toString(2).toByteArray(StandardCharsets.UTF_8))
            zos.closeEntry()
        }

        val zipBytes = zipBaos.toByteArray()
        val salt = ByteArray(32).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val memKb = VaultCryptoEngine.DEFAULT_ARGON_MEM_KB
        val iter = VaultCryptoEngine.DEFAULT_ARGON_ITERATIONS
        val par = VaultCryptoEngine.DEFAULT_ARGON_PARALLELISM

        val header = ByteBuffer.allocate(HEADER_BYTES).apply {
            put(MAGIC)
            putShort(FORMAT_VERSION)
            putInt(memKb)
            putInt(iter)
            putInt(par)
            put(salt)
            put(iv)
        }.array()

        val key = VaultCryptoEngine.deriveArgon2idKey(backupPassphrase, salt, memKb, iter, par)
        val encryptedPayload = try {
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(header)
            cipher.doFinal(zipBytes)
        } finally {
            Arrays.fill(key, 0)
            Arrays.fill(zipBytes, 0)
        }

        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            out.write(header)
            out.write(encryptedPayload)
            out.flush()
        } ?: throw IllegalStateException("Unable to open target output URI")

        VaultCryptoEngine.updateSettingsMeta(context) {
            it.copy(lastBackupTimestamp = System.currentTimeMillis(), recordsSinceLastBackup = 0)
        }

        return BackupVerificationResult(
            valid = true,
            createdAt = System.currentTimeMillis(),
            profileCount = db.profileDao().getAllProfiles().size,
            labResultCount = db.labDao().getAllResults().size,
            documentCount = docs.size
        )
    }

    fun verifyEncryptedArchive(
        context: Context,
        sourceUri: Uri,
        passphrase: CharArray
    ): BackupVerificationResult {
        return try {
            val entries = decryptAndUnzipArchive(context, sourceUri, passphrase)
            val manifestBytes = entries["manifest.json"]
                ?: return BackupVerificationResult(false, errorMessage = "Missing manifest.json in archive")
            val manifest = JSONObject(String(manifestBytes, StandardCharsets.UTF_8))
            val checksums = manifest.getJSONObject("checksums")
            val keys = checksums.keys()
            while (keys.hasNext()) {
                val name = keys.next()
                val expectedHash = checksums.getString(name)
                val actualBytes = entries[name]
                    ?: return BackupVerificationResult(false, errorMessage = "Missing file $name in archive")
                if (sha256Hex(actualBytes) != expectedHash) {
                    return BackupVerificationResult(false, errorMessage = "Checksum mismatch on $name")
                }
            }
            BackupVerificationResult(
                valid = true,
                createdAt = manifest.optLong("createdAt", 0L),
                profileCount = manifest.optInt("profileCount", 0),
                labResultCount = manifest.optInt("labResultCount", 0),
                documentCount = manifest.optInt("documentCount", 0)
            )
        } catch (e: GeneralSecurityException) {
            BackupVerificationResult(false, errorMessage = "Wrong passphrase or corrupted/tampered archive.")
        } catch (e: Exception) {
            BackupVerificationResult(false, errorMessage = e.message ?: "Invalid .biocodex backup archive.")
        }
    }

    suspend fun restoreEncryptedArchive(
        context: Context,
        sourceUri: Uri,
        passphrase: CharArray,
        db: BioCodexDatabase,
        blobStore: EncryptedBlobStore
    ): BackupVerificationResult {
        val entries = decryptAndUnzipArchive(context, sourceUri, passphrase)
        val manifestBytes = entries["manifest.json"]
            ?: throw GeneralSecurityException("Archive missing manifest.json")
        val manifest = JSONObject(String(manifestBytes, StandardCharsets.UTF_8))
        val checksums = manifest.getJSONObject("checksums")
        val keys = checksums.keys()
        while (keys.hasNext()) {
            val name = keys.next()
            val expected = checksums.getString(name)
            val data = entries[name] ?: throw GeneralSecurityException("Missing $name")
            if (sha256Hex(data) != expected) {
                throw GeneralSecurityException("Archive integrity verification failed on $name")
            }
        }

        val snapshotBytes = entries["vault_snapshot.json"]
            ?: throw GeneralSecurityException("Archive missing vault_snapshot.json")
        val root = JSONObject(String(snapshotBytes, StandardCharsets.UTF_8))

        // Restore database records cleanly
        restoreJsonIntoDatabase(db, root)

        // Re-encrypt every restored blob under the active vault's DEK
        val docs = db.documentDao().getAllDocuments()
        for (doc in docs) {
            val rawBlob = entries["blobs/${doc.blobUuid}.bin"] ?: continue
            blobStore.writeEncryptedBlob(doc.profileId, rawBlob, forcedUuid = doc.blobUuid)
        }

        return BackupVerificationResult(
            valid = true,
            createdAt = manifest.optLong("createdAt", 0L),
            profileCount = manifest.optInt("profileCount", 0),
            labResultCount = manifest.optInt("labResultCount", 0),
            documentCount = manifest.optInt("documentCount", 0)
        )
    }

    /**
     * Exports profile biomarker history to standard CSV (plaintext — UI displays explicit warning).
     */
    suspend fun exportProfileLabsCsv(
        context: Context,
        targetUri: Uri,
        profile: ProfileEntity,
        results: List<LabResultWithSession>,
        defsById: Map<String, BiomarkerDefinitionEntity>
    ) {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val sb = StringBuilder()
        sb.appendLine("Date,Biomarker,LOINC,Category,Qualifier,RawValue,RawUnit,DisplayValue,DisplayUnit,LabRefLow,LabRefHigh,Status,Fasting,Facility,Notes")
        for (r in results) {
            val def = defsById[r.biomarkerId] ?: continue
            val targetUnit = UnitConversionEngine.resolveDisplayUnit(def, profile.preferredUnitSystem)
            val disp = UnitConversionEngine.formatResultForDisplay(r, def, targetUnit)
            fun esc(s: String?) = "\"${(s ?: "").replace("\"", "\"\"")}\""
            sb.appendLine(
                listOf(
                    dateFmt.format(Date(r.collectedAt)),
                    esc(def.name),
                    esc(def.loincCode),
                    esc(def.category),
                    r.valueQualifier,
                    r.rawValue?.toString() ?: "",
                    esc(r.rawUnit),
                    esc(disp.formattedValue),
                    esc(disp.displayUnit),
                    r.labRefLowRaw?.toString() ?: "",
                    r.labRefHighRaw?.toString() ?: "",
                    r.flagStatus,
                    r.fastingStatus,
                    esc(r.labFacility),
                    esc(r.resultNotes)
                ).joinToString(",")
            )
        }
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        }
    }

    /**
     * Exports profile biomarker history to standard JSON (plaintext — UI displays explicit warning).
     */
    suspend fun exportProfileLabsJson(
        context: Context,
        targetUri: Uri,
        profile: ProfileEntity,
        results: List<LabResultWithSession>,
        defsById: Map<String, BiomarkerDefinitionEntity>
    ) {
        val root = JSONObject().apply {
            put("exportedAt", System.currentTimeMillis())
            put("app", "BioCodex 1.0.0")
            put("profileName", profile.displayName)
            put("preferredUnitSystem", profile.preferredUnitSystem)
            val arr = JSONArray()
            for (r in results) {
                val def = defsById[r.biomarkerId] ?: continue
                arr.put(JSONObject().apply {
                    put("collectedAt", r.collectedAt)
                    put("biomarkerId", def.id)
                    put("biomarkerName", def.name)
                    put("loincCode", def.loincCode ?: "")
                    put("category", def.category)
                    put("rawValue", r.rawValue)
                    put("rawUnit", r.rawUnit)
                    put("qualifier", r.valueQualifier)
                    put("qualitativeText", r.qualitativeText ?: "")
                    put("canonicalValue", r.canonicalValue)
                    put("labRefLowRaw", r.labRefLowRaw)
                    put("labRefHighRaw", r.labRefHighRaw)
                    put("flagStatus", r.flagStatus)
                    put("fastingStatus", r.fastingStatus)
                    put("labFacility", r.labFacility)
                    put("notes", r.resultNotes)
                })
            }
            put("results", arr)
        }
        context.contentResolver.openOutputStream(targetUri)?.use { out ->
            out.write(root.toString(2).toByteArray(StandardCharsets.UTF_8))
        }
    }

    private fun decryptAndUnzipArchive(
        context: Context,
        sourceUri: Uri,
        passphrase: CharArray
    ): Map<String, ByteArray> {
        val raw = context.contentResolver.openInputStream(sourceUri)?.use { it.readBytes() }
            ?: throw IllegalStateException("Unable to read backup file")
        if (raw.size <= HEADER_BYTES + 16) {
            throw GeneralSecurityException("File is too small to be a valid .biocodex archive")
        }
        val header = raw.copyOfRange(0, HEADER_BYTES)
        val buf = ByteBuffer.wrap(header)
        val magic = ByteArray(8).also { buf.get(it) }
        if (!magic.contentEquals(MAGIC)) {
            throw GeneralSecurityException("Invalid .biocodex archive signature")
        }
        val version = buf.short
        if (version != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported archive version $version")
        }
        val memKb = buf.int
        val iter = buf.int
        val par = buf.int
        if (memKb !in 8192..262144 || iter !in 1..20 || par !in 1..8) {
            throw GeneralSecurityException("Invalid archive KDF parameters")
        }
        val salt = ByteArray(32).also { buf.get(it) }
        val iv = ByteArray(12).also { buf.get(it) }

        val key = VaultCryptoEngine.deriveArgon2idKey(passphrase, salt, memKb, iter, par)
        val zipBytes = try {
            val cipher = Cipher.getInstance(AES_GCM)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(header)
            cipher.doFinal(raw, HEADER_BYTES, raw.size - HEADER_BYTES)
        } finally {
            Arrays.fill(key, 0)
        }

        val entries = mutableMapOf<String, ByteArray>()
        var totalUncompressedBytes = 0L
        val maxTotalBytes = 256L * 1024L * 1024L
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name
                val isSafeEntry = !entry.isDirectory &&
                    !name.contains("..") &&
                    !name.startsWith("/") &&
                    !name.contains("\\")
                if (isSafeEntry) {
                    val out = ByteArrayOutputStream()
                    val chunk = ByteArray(8192)
                    while (true) {
                        val read = zis.read(chunk)
                        if (read <= 0) break
                        totalUncompressedBytes += read
                        if (totalUncompressedBytes > maxTotalBytes) {
                            throw GeneralSecurityException("Archive exceeds safe uncompressed size limit")
                        }
                        out.write(chunk, 0, read)
                    }
                    entries[name] = out.toByteArray()
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        Arrays.fill(zipBytes, 0)
        return entries
    }

    private suspend fun serializeDatabaseToJson(db: BioCodexDatabase): JSONObject {
        val root = JSONObject()
        root.put("profiles", JSONArray().apply {
            db.profileDao().getAllProfiles().forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("displayName", p.displayName); put("preferredName", p.preferredName)
                    if (p.dateOfBirthEpochDay != null) put("dob", p.dateOfBirthEpochDay)
                    put("referenceSex", p.referenceSex); put("bloodType", p.bloodType)
                    put("accentColor", p.accentColor); put("emergencyContact", p.emergencyContact)
                    put("preferredUnitSystem", p.preferredUnitSystem); put("nkdaConfirmed", p.nkdaConfirmed)
                    put("createdAt", p.createdAt)
                })
            }
        })
        root.put("customBiomarkers", JSONArray().apply {
            db.biomarkerDao().getAllDefinitions().filter { it.isCustom }.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id); put("name", b.name); put("aliasesJson", b.aliasesJson)
                    put("loincCode", b.loincCode ?: ""); put("category", b.category)
                    put("canonicalUnit", b.canonicalUnit); put("usUnit", b.usUnit); put("siUnit", b.siUnit)
                    put("usToSiFactor", b.usToSiFactor); put("conversionOffset", b.conversionOffset)
                    put("decimalPrecision", b.decimalPrecision)
                    if (b.defaultMaleLowUs != null) put("mLow", b.defaultMaleLowUs)
                    if (b.defaultMaleHighUs != null) put("mHigh", b.defaultMaleHighUs)
                    if (b.defaultFemaleLowUs != null) put("fLow", b.defaultFemaleLowUs)
                    if (b.defaultFemaleHighUs != null) put("fHigh", b.defaultFemaleHighUs)
                })
            }
        })
        root.put("prefs", JSONArray().apply {
            db.biomarkerDao().getAllPrefs().forEach { p ->
                put(JSONObject().apply {
                    put("profileId", p.profileId); put("biomarkerId", p.biomarkerId)
                    put("isPinned", p.isPinned)
                    if (p.optimalLowCanonical != null) put("optLow", p.optimalLowCanonical)
                    if (p.optimalHighCanonical != null) put("optHigh", p.optimalHighCanonical)
                    if (p.overrideDisplayUnit != null) put("unit", p.overrideDisplayUnit)
                })
            }
        })
        root.put("labSessions", JSONArray().apply {
            db.labDao().getAllSessions().forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("profileId", s.profileId); put("collectedAt", s.collectedAt)
                    put("labFacility", s.labFacility); put("orderingPhysician", s.orderingPhysician)
                    put("fastingStatus", s.fastingStatus)
                    if (s.linkedVisitId != null) put("linkedVisitId", s.linkedVisitId)
                    if (s.linkedDocumentId != null) put("linkedDocumentId", s.linkedDocumentId)
                    put("notes", s.notes)
                })
            }
        })
        root.put("labResults", JSONArray().apply {
            db.labDao().getAllResults().forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id); put("sessionId", r.sessionId); put("profileId", r.profileId)
                    put("biomarkerId", r.biomarkerId)
                    if (r.rawValue != null) put("rawValue", r.rawValue)
                    put("rawUnit", r.rawUnit); put("valueQualifier", r.valueQualifier)
                    if (r.qualitativeText != null) put("qualitativeText", r.qualitativeText)
                    if (r.canonicalValue != null) put("canonicalValue", r.canonicalValue)
                    if (r.labRefLowRaw != null) put("labRefLowRaw", r.labRefLowRaw)
                    if (r.labRefHighRaw != null) put("labRefHighRaw", r.labRefHighRaw)
                    if (r.labRefLowCanonical != null) put("labRefLowCanonical", r.labRefLowCanonical)
                    if (r.labRefHighCanonical != null) put("labRefHighCanonical", r.labRefHighCanonical)
                    put("flagStatus", r.flagStatus); put("notes", r.notes)
                })
            }
        })
        root.put("documents", JSONArray().apply {
            db.documentDao().getAllDocuments().forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id); put("profileId", d.profileId); put("title", d.title)
                    put("docType", d.docType); put("documentDate", d.documentDate)
                    put("facilityOrDoctor", d.facilityOrDoctor); put("mimeType", d.mimeType)
                    put("blobUuid", d.blobUuid); put("fileSizeBytes", d.fileSizeBytes)
                    put("sha256Plaintext", d.sha256Plaintext); put("pageCount", d.pageCount)
                    put("extractedText", d.extractedText); put("tagsJson", d.tagsJson)
                    put("notes", d.notes); put("createdAt", d.createdAt)
                })
            }
        })
        root.put("documentLinks", JSONArray().apply {
            db.documentDao().getAllLinks().forEach { l ->
                put(JSONObject().apply {
                    put("documentId", l.documentId); put("targetType", l.targetType); put("targetId", l.targetId)
                })
            }
        })
        root.put("medications", JSONArray().apply {
            db.clinicalHistoryDao().getAllMedications().forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id); put("profileId", m.profileId); put("name", m.name)
                    put("dosage", m.dosage); put("unit", m.unit); put("frequency", m.frequency)
                    put("route", m.route); put("category", m.category); put("startDate", m.startDate)
                    if (m.endDate != null) put("endDate", m.endDate)
                    put("isActive", m.isActive); put("prescribingDoctor", m.prescribingDoctor)
                    put("reason", m.reason); put("showOnCharts", m.showOnCharts); put("notes", m.notes)
                })
            }
        })
        root.put("allergies", JSONArray().apply {
            db.clinicalHistoryDao().getAllAllergies().forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id); put("profileId", a.profileId); put("allergen", a.allergen)
                    put("category", a.category); put("reaction", a.reaction); put("severity", a.severity)
                    if (a.onsetDate != null) put("onsetDate", a.onsetDate)
                    put("verificationStatus", a.verificationStatus); put("notes", a.notes)
                })
            }
        })
        root.put("conditions", JSONArray().apply {
            db.clinicalHistoryDao().getAllConditions().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("profileId", c.profileId); put("name", c.name)
                    put("icd10Code", c.icd10Code); put("status", c.status); put("isProcedure", c.isProcedure)
                    if (c.onsetDate != null) put("onsetDate", c.onsetDate)
                    put("diagnosingPhysician", c.diagnosingPhysician); put("notes", c.notes)
                })
            }
        })
        root.put("vaccinations", JSONArray().apply {
            db.clinicalHistoryDao().getAllVaccinations().forEach { v ->
                put(JSONObject().apply {
                    put("id", v.id); put("profileId", v.profileId); put("vaccineName", v.vaccineName)
                    put("doseNumber", v.doseNumber); put("administeredDate", v.administeredDate)
                    put("lotNumber", v.lotNumber); put("manufacturer", v.manufacturer)
                    put("facility", v.facility)
                    if (v.nextDueDate != null) put("nextDueDate", v.nextDueDate)
                    put("notes", v.notes)
                })
            }
        })
        root.put("visits", JSONArray().apply {
            db.clinicalHistoryDao().getAllVisits().forEach { v ->
                put(JSONObject().apply {
                    put("id", v.id); put("profileId", v.profileId); put("visitDate", v.visitDate)
                    put("clinicianName", v.clinicianName); put("specialty", v.specialty)
                    put("clinic", v.clinic); put("chiefComplaint", v.chiefComplaint)
                    put("notes", v.notes)
                    if (v.followUpDate != null) put("followUpDate", v.followUpDate)
                })
            }
        })
        return root
    }

    private suspend fun restoreJsonIntoDatabase(db: BioCodexDatabase, root: JSONObject) {
        fun JSONObject.optDoubleOrNull(key: String): Double? = if (has(key) && !isNull(key)) getDouble(key) else null
        fun JSONObject.optLongOrNull(key: String): Long? = if (has(key) && !isNull(key)) getLong(key) else null

        root.optJSONArray("profiles")?.let { arr ->
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                db.profileDao().upsertProfile(
                    ProfileEntity(
                        id = o.getString("id"),
                        displayName = o.getString("displayName"),
                        preferredName = o.optString("preferredName"),
                        dateOfBirthEpochDay = o.optLongOrNull("dob"),
                        referenceSex = o.optString("referenceSex", "FEMALE"),
                        bloodType = o.optString("bloodType", "UNKNOWN"),
                        accentColor = o.optInt("accentColor", 0xFF0B6E6E.toInt()),
                        emergencyContact = o.optString("emergencyContact"),
                        preferredUnitSystem = o.optString("preferredUnitSystem", "US_CONVENTIONAL"),
                        nkdaConfirmed = o.optBoolean("nkdaConfirmed", false),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
        }
        root.optJSONArray("customBiomarkers")?.let { arr ->
            val list = mutableListOf<BiomarkerDefinitionEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    BiomarkerDefinitionEntity(
                        id = o.getString("id"), name = o.getString("name"),
                        aliasesJson = o.optString("aliasesJson", "[]"),
                        loincCode = o.optString("loincCode").ifBlank { null },
                        category = o.getString("category"), canonicalUnit = o.getString("canonicalUnit"),
                        usUnit = o.getString("usUnit"), siUnit = o.getString("siUnit"),
                        usToSiFactor = o.optDouble("usToSiFactor", 1.0),
                        conversionOffset = o.optDouble("conversionOffset", 0.0),
                        decimalPrecision = o.optInt("decimalPrecision", 2),
                        defaultMaleLowUs = o.optDoubleOrNull("mLow"),
                        defaultMaleHighUs = o.optDoubleOrNull("mHigh"),
                        defaultFemaleLowUs = o.optDoubleOrNull("fLow"),
                        defaultFemaleHighUs = o.optDoubleOrNull("fHigh"),
                        isCustom = true
                    )
                )
            }
            if (list.isNotEmpty()) db.biomarkerDao().upsertDefinitions(list)
        }
        root.optJSONArray("prefs")?.let { arr ->
            val list = mutableListOf<BiomarkerProfilePrefEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    BiomarkerProfilePrefEntity(
                        profileId = o.getString("profileId"),
                        biomarkerId = o.getString("biomarkerId"),
                        isPinned = o.optBoolean("isPinned", false),
                        optimalLowCanonical = o.optDoubleOrNull("optLow"),
                        optimalHighCanonical = o.optDoubleOrNull("optHigh"),
                        overrideDisplayUnit = o.optString("unit").ifBlank { null }
                    )
                )
            }
            if (list.isNotEmpty()) db.biomarkerDao().upsertPrefs(list)
        }
        root.optJSONArray("labSessions")?.let { arr ->
            val list = mutableListOf<LabSessionEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    LabSessionEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        collectedAt = o.getLong("collectedAt"), labFacility = o.optString("labFacility"),
                        orderingPhysician = o.optString("orderingPhysician"),
                        fastingStatus = o.optString("fastingStatus", "UNKNOWN"),
                        linkedVisitId = o.optString("linkedVisitId").ifBlank { null },
                        linkedDocumentId = o.optString("linkedDocumentId").ifBlank { null },
                        notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.labDao().upsertSessions(list)
        }
        root.optJSONArray("labResults")?.let { arr ->
            val list = mutableListOf<LabResultEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    LabResultEntity(
                        id = o.getString("id"), sessionId = o.getString("sessionId"),
                        profileId = o.getString("profileId"), biomarkerId = o.getString("biomarkerId"),
                        rawValue = o.optDoubleOrNull("rawValue"), rawUnit = o.optString("rawUnit"),
                        valueQualifier = o.optString("valueQualifier", "EXACT"),
                        qualitativeText = o.optString("qualitativeText").ifBlank { null },
                        canonicalValue = o.optDoubleOrNull("canonicalValue"),
                        labRefLowRaw = o.optDoubleOrNull("labRefLowRaw"),
                        labRefHighRaw = o.optDoubleOrNull("labRefHighRaw"),
                        labRefLowCanonical = o.optDoubleOrNull("labRefLowCanonical"),
                        labRefHighCanonical = o.optDoubleOrNull("labRefHighCanonical"),
                        flagStatus = o.optString("flagStatus", "UNKNOWN"),
                        notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.labDao().upsertResults(list)
        }
        root.optJSONArray("documents")?.let { arr ->
            val list = mutableListOf<MedicalDocumentEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    MedicalDocumentEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        title = o.getString("title"), docType = o.getString("docType"),
                        documentDate = o.getLong("documentDate"),
                        facilityOrDoctor = o.optString("facilityOrDoctor"),
                        mimeType = o.getString("mimeType"), blobUuid = o.getString("blobUuid"),
                        fileSizeBytes = o.getLong("fileSizeBytes"),
                        sha256Plaintext = o.optString("sha256Plaintext"),
                        pageCount = o.optInt("pageCount", 1),
                        extractedText = o.optString("extractedText"),
                        tagsJson = o.optString("tagsJson", "[]"),
                        notes = o.optString("notes"),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            if (list.isNotEmpty()) db.documentDao().upsertDocuments(list)
        }
        root.optJSONArray("documentLinks")?.let { arr ->
            val list = mutableListOf<DocumentLinkEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(DocumentLinkEntity(o.getString("documentId"), o.getString("targetType"), o.getString("targetId")))
            }
            if (list.isNotEmpty()) db.documentDao().upsertLinks(list)
        }
        root.optJSONArray("medications")?.let { arr ->
            val list = mutableListOf<MedicationEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    MedicationEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        name = o.getString("name"), dosage = o.getString("dosage"),
                        unit = o.optString("unit", "mg"), frequency = o.optString("frequency"),
                        route = o.optString("route", "Oral"), category = o.optString("category", "PRESCRIPTION"),
                        startDate = o.getLong("startDate"), endDate = o.optLongOrNull("endDate"),
                        isActive = o.optBoolean("isActive", true),
                        prescribingDoctor = o.optString("prescribingDoctor"),
                        reason = o.optString("reason"), showOnCharts = o.optBoolean("showOnCharts", true),
                        notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.clinicalHistoryDao().upsertMedications(list)
        }
        root.optJSONArray("allergies")?.let { arr ->
            val list = mutableListOf<AllergyEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    AllergyEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        allergen = o.getString("allergen"), category = o.optString("category", "DRUG"),
                        reaction = o.optString("reaction"), severity = o.optString("severity", "MODERATE"),
                        onsetDate = o.optLongOrNull("onsetDate"),
                        verificationStatus = o.optString("verificationStatus", "CONFIRMED"),
                        notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.clinicalHistoryDao().upsertAllergies(list)
        }
        root.optJSONArray("conditions")?.let { arr ->
            val list = mutableListOf<ConditionEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    ConditionEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        name = o.getString("name"), icd10Code = o.optString("icd10Code"),
                        status = o.optString("status", "ACTIVE"), isProcedure = o.optBoolean("isProcedure", false),
                        onsetDate = o.optLongOrNull("onsetDate"),
                        diagnosingPhysician = o.optString("diagnosingPhysician"),
                        notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.clinicalHistoryDao().upsertConditions(list)
        }
        root.optJSONArray("vaccinations")?.let { arr ->
            val list = mutableListOf<VaccinationEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    VaccinationEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        vaccineName = o.getString("vaccineName"), doseNumber = o.optString("doseNumber"),
                        administeredDate = o.getLong("administeredDate"), lotNumber = o.optString("lotNumber"),
                        manufacturer = o.optString("manufacturer"), facility = o.optString("facility"),
                        nextDueDate = o.optLongOrNull("nextDueDate"), notes = o.optString("notes")
                    )
                )
            }
            if (list.isNotEmpty()) db.clinicalHistoryDao().upsertVaccinations(list)
        }
        root.optJSONArray("visits")?.let { arr ->
            val list = mutableListOf<DoctorVisitEntity>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    DoctorVisitEntity(
                        id = o.getString("id"), profileId = o.getString("profileId"),
                        visitDate = o.getLong("visitDate"), clinicianName = o.getString("clinicianName"),
                        specialty = o.optString("specialty"), clinic = o.optString("clinic"),
                        chiefComplaint = o.optString("chiefComplaint"), notes = o.optString("notes"),
                        followUpDate = o.optLongOrNull("followUpDate")
                    )
                )
            }
            if (list.isNotEmpty()) db.clinicalHistoryDao().upsertVisits(list)
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
