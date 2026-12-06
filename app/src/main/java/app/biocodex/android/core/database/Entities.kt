package app.biocodex.android.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "display_name") val displayName: String,
    @ColumnInfo(name = "preferred_name") val preferredName: String = "",
    @ColumnInfo(name = "date_of_birth") val dateOfBirthEpochDay: Long? = null,
    @ColumnInfo(name = "reference_sex") val referenceSex: String = "FEMALE", // MALE, FEMALE, CUSTOM
    @ColumnInfo(name = "blood_type") val bloodType: String = "UNKNOWN",
    @ColumnInfo(name = "accent_color") val accentColor: Int = 0xFF0B6E6E.toInt(),
    @ColumnInfo(name = "emergency_contact") val emergencyContact: String = "",
    @ColumnInfo(name = "preferred_unit_system") val preferredUnitSystem: String = "US_CONVENTIONAL", // US_CONVENTIONAL, SI
    @ColumnInfo(name = "nkda_confirmed") val nkdaConfirmed: Boolean = false,
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "biomarker_definitions",
    indices = [Index(value = ["category"]), Index(value = ["name"])]
)
data class BiomarkerDefinitionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "aliases_json") val aliasesJson: String = "[]",
    @ColumnInfo(name = "loinc_code") val loincCode: String? = null,
    @ColumnInfo(name = "category") val category: String,
    @ColumnInfo(name = "canonical_unit") val canonicalUnit: String,
    @ColumnInfo(name = "us_unit") val usUnit: String,
    @ColumnInfo(name = "si_unit") val siUnit: String,
    @ColumnInfo(name = "us_to_si_factor") val usToSiFactor: Double = 1.0,
    @ColumnInfo(name = "conversion_offset") val conversionOffset: Double = 0.0,
    @ColumnInfo(name = "decimal_precision") val decimalPrecision: Int = 2,
    @ColumnInfo(name = "default_male_low_us") val defaultMaleLowUs: Double? = null,
    @ColumnInfo(name = "default_male_high_us") val defaultMaleHighUs: Double? = null,
    @ColumnInfo(name = "default_female_low_us") val defaultFemaleLowUs: Double? = null,
    @ColumnInfo(name = "default_female_high_us") val defaultFemaleHighUs: Double? = null,
    @ColumnInfo(name = "is_custom") val isCustom: Boolean = false
)

@Entity(
    tableName = "biomarker_profile_prefs",
    primaryKeys = ["profile_id", "biomarker_id"],
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BiomarkerDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["biomarker_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id"), Index("biomarker_id")]
)
data class BiomarkerProfilePrefEntity(
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "biomarker_id") val biomarkerId: String,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "optimal_low_canonical") val optimalLowCanonical: Double? = null,
    @ColumnInfo(name = "optimal_high_canonical") val optimalHighCanonical: Double? = null,
    @ColumnInfo(name = "override_display_unit") val overrideDisplayUnit: String? = null
)

@Entity(
    tableName = "lab_sessions",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "collected_at")]
)
data class LabSessionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "collected_at") val collectedAt: Long,
    @ColumnInfo(name = "lab_facility") val labFacility: String = "",
    @ColumnInfo(name = "ordering_physician") val orderingPhysician: String = "",
    @ColumnInfo(name = "fasting_status") val fastingStatus: String = "UNKNOWN", // FASTING, NON_FASTING, UNKNOWN
    @ColumnInfo(name = "linked_visit_id") val linkedVisitId: String? = null,
    @ColumnInfo(name = "linked_document_id") val linkedDocumentId: String? = null,
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "lab_results",
    foreignKeys = [
        ForeignKey(
            entity = LabSessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = BiomarkerDefinitionEntity::class,
            parentColumns = ["id"],
            childColumns = ["biomarker_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("session_id"),
        Index("profile_id", "biomarker_id"),
        Index("biomarker_id")
    ]
)
data class LabResultEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "biomarker_id") val biomarkerId: String,
    @ColumnInfo(name = "raw_value") val rawValue: Double? = null,
    @ColumnInfo(name = "raw_unit") val rawUnit: String = "",
    @ColumnInfo(name = "value_qualifier") val valueQualifier: String = "EXACT", // EXACT, LESS_THAN, GREATER_THAN, QUALITATIVE
    @ColumnInfo(name = "qualitative_text") val qualitativeText: String? = null,
    @ColumnInfo(name = "canonical_value") val canonicalValue: Double? = null,
    @ColumnInfo(name = "lab_ref_low_raw") val labRefLowRaw: Double? = null,
    @ColumnInfo(name = "lab_ref_high_raw") val labRefHighRaw: Double? = null,
    @ColumnInfo(name = "lab_ref_low_canonical") val labRefLowCanonical: Double? = null,
    @ColumnInfo(name = "lab_ref_high_canonical") val labRefHighCanonical: Double? = null,
    @ColumnInfo(name = "flag_status") val flagStatus: String = "UNKNOWN", // CRITICAL_LOW, LOW, NORMAL, OPTIMAL, HIGH, CRITICAL_HIGH, UNKNOWN
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "medical_documents",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "document_date")]
)
data class MedicalDocumentEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "title") val title: String,
    @ColumnInfo(name = "doc_type") val docType: String, // LAB_REPORT, IMAGING, PRESCRIPTION, DISCHARGE_SUMMARY, VACCINATION_CARD, INSURANCE_REFERRAL, SPECIALIST_LETTER, OTHER
    @ColumnInfo(name = "document_date") val documentDate: Long,
    @ColumnInfo(name = "facility_or_doctor") val facilityOrDoctor: String = "",
    @ColumnInfo(name = "mime_type") val mimeType: String,
    @ColumnInfo(name = "blob_uuid") val blobUuid: String,
    @ColumnInfo(name = "file_size_bytes") val fileSizeBytes: Long,
    @ColumnInfo(name = "sha256_plaintext") val sha256Plaintext: String,
    @ColumnInfo(name = "page_count") val pageCount: Int = 1,
    @ColumnInfo(name = "extracted_text") val extractedText: String = "",
    @ColumnInfo(name = "tags_json") val tagsJson: String = "[]",
    @ColumnInfo(name = "notes") val notes: String = "",
    @ColumnInfo(name = "created_at") val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "document_links",
    primaryKeys = ["document_id", "target_type", "target_id"],
    foreignKeys = [
        ForeignKey(
            entity = MedicalDocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["document_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("document_id"), Index("target_type", "target_id")]
)
data class DocumentLinkEntity(
    @ColumnInfo(name = "document_id") val documentId: String,
    @ColumnInfo(name = "target_type") val targetType: String, // LAB_SESSION, DOCTOR_VISIT, CONDITION, MEDICATION, VACCINATION
    @ColumnInfo(name = "target_id") val targetId: String
)

@Entity(
    tableName = "medications",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "start_date")]
)
data class MedicationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "dosage") val dosage: String,
    @ColumnInfo(name = "unit") val unit: String = "mg",
    @ColumnInfo(name = "frequency") val frequency: String = "Once daily",
    @ColumnInfo(name = "route") val route: String = "Oral",
    @ColumnInfo(name = "category") val category: String = "PRESCRIPTION", // PRESCRIPTION, OTC, SUPPLEMENT
    @ColumnInfo(name = "start_date") val startDate: Long,
    @ColumnInfo(name = "end_date") val endDate: Long? = null,
    @ColumnInfo(name = "is_active") val isActive: Boolean = true,
    @ColumnInfo(name = "prescribing_doctor") val prescribingDoctor: String = "",
    @ColumnInfo(name = "reason") val reason: String = "",
    @ColumnInfo(name = "show_on_charts") val showOnCharts: Boolean = true,
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "allergies",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id")]
)
data class AllergyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "allergen") val allergen: String,
    @ColumnInfo(name = "category") val category: String = "DRUG", // DRUG, FOOD, ENVIRONMENTAL
    @ColumnInfo(name = "reaction") val reaction: String = "",
    @ColumnInfo(name = "severity") val severity: String = "MODERATE", // MILD, MODERATE, SEVERE
    @ColumnInfo(name = "onset_date") val onsetDate: Long? = null,
    @ColumnInfo(name = "verification_status") val verificationStatus: String = "CONFIRMED", // CONFIRMED, SUSPECTED
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "conditions",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "status")]
)
data class ConditionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "name") val name: String,
    @ColumnInfo(name = "icd10_code") val icd10Code: String = "",
    @ColumnInfo(name = "status") val status: String = "ACTIVE", // ACTIVE, IN_REMISSION, RESOLVED
    @ColumnInfo(name = "is_procedure") val isProcedure: Boolean = false,
    @ColumnInfo(name = "onset_date") val onsetDate: Long? = null,
    @ColumnInfo(name = "diagnosing_physician") val diagnosingPhysician: String = "",
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "vaccinations",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "administered_date")]
)
data class VaccinationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "vaccine_name") val vaccineName: String,
    @ColumnInfo(name = "dose_number") val doseNumber: String = "",
    @ColumnInfo(name = "administered_date") val administeredDate: Long,
    @ColumnInfo(name = "lot_number") val lotNumber: String = "",
    @ColumnInfo(name = "manufacturer") val manufacturer: String = "",
    @ColumnInfo(name = "facility") val facility: String = "",
    @ColumnInfo(name = "next_due_date") val nextDueDate: Long? = null,
    @ColumnInfo(name = "notes") val notes: String = ""
)

@Entity(
    tableName = "doctor_visits",
    foreignKeys = [
        ForeignKey(
            entity = ProfileEntity::class,
            parentColumns = ["id"],
            childColumns = ["profile_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("profile_id", "visit_date")]
)
data class DoctorVisitEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "profile_id") val profileId: String,
    @ColumnInfo(name = "visit_date") val visitDate: Long,
    @ColumnInfo(name = "clinician_name") val clinicianName: String,
    @ColumnInfo(name = "specialty") val specialty: String = "",
    @ColumnInfo(name = "clinic") val clinic: String = "",
    @ColumnInfo(name = "chief_complaint") val chiefComplaint: String = "",
    @ColumnInfo(name = "notes") val notes: String = "",
    @ColumnInfo(name = "follow_up_date") val followUpDate: Long? = null
)
