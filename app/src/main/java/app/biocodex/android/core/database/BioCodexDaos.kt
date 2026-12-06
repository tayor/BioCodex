package app.biocodex.android.core.database

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class LabResultWithSession(
    val resultId: String,
    val sessionId: String,
    val profileId: String,
    val biomarkerId: String,
    val rawValue: Double?,
    val rawUnit: String,
    val valueQualifier: String,
    val qualitativeText: String?,
    val canonicalValue: Double?,
    val labRefLowRaw: Double?,
    val labRefHighRaw: Double?,
    val labRefLowCanonical: Double?,
    val labRefHighCanonical: Double?,
    val flagStatus: String,
    val resultNotes: String,
    val collectedAt: Long,
    val labFacility: String,
    val orderingPhysician: String,
    val fastingStatus: String,
    val linkedDocumentId: String?
)

@Dao
interface ProfileDao {
    @Query("SELECT * FROM profiles ORDER BY created_at ASC")
    fun observeProfiles(): Flow<List<ProfileEntity>>

    @Query("SELECT * FROM profiles ORDER BY created_at ASC")
    suspend fun getAllProfiles(): List<ProfileEntity>

    @Query("SELECT * FROM profiles WHERE id = :id")
    suspend fun getProfileById(id: String): ProfileEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: ProfileEntity)

    @Query("DELETE FROM profiles WHERE id = :id")
    suspend fun deleteProfile(id: String)
}

@Dao
interface BiomarkerDao {
    @Query("SELECT * FROM biomarker_definitions ORDER BY category ASC, name ASC")
    fun observeAllDefinitions(): Flow<List<BiomarkerDefinitionEntity>>

    @Query("SELECT * FROM biomarker_definitions ORDER BY category ASC, name ASC")
    suspend fun getAllDefinitions(): List<BiomarkerDefinitionEntity>

    @Query("SELECT COUNT(*) FROM biomarker_definitions")
    suspend fun countDefinitions(): Int

    @Query("SELECT * FROM biomarker_definitions WHERE id = :id")
    suspend fun getDefinitionById(id: String): BiomarkerDefinitionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDefinitions(defs: List<BiomarkerDefinitionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDefinition(def: BiomarkerDefinitionEntity)

    @Query("SELECT * FROM biomarker_profile_prefs WHERE profile_id = :profileId")
    fun observeProfilePrefs(profileId: String): Flow<List<BiomarkerProfilePrefEntity>>

    @Query("SELECT * FROM biomarker_profile_prefs")
    suspend fun getAllPrefs(): List<BiomarkerProfilePrefEntity>

    @Query("SELECT * FROM biomarker_profile_prefs WHERE profile_id = :profileId AND biomarker_id = :biomarkerId")
    suspend fun getPref(profileId: String, biomarkerId: String): BiomarkerProfilePrefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPref(pref: BiomarkerProfilePrefEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPrefs(prefs: List<BiomarkerProfilePrefEntity>)
}

@Dao
interface LabDao {
    @Query("SELECT * FROM lab_sessions WHERE profile_id = :profileId ORDER BY collected_at DESC")
    fun observeSessions(profileId: String): Flow<List<LabSessionEntity>>

    @Query("SELECT * FROM lab_sessions")
    suspend fun getAllSessions(): List<LabSessionEntity>

    @Query("SELECT * FROM lab_results")
    suspend fun getAllResults(): List<LabResultEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSession(session: LabSessionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSessions(sessions: List<LabSessionEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResult(result: LabResultEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertResults(results: List<LabResultEntity>)

    @Transaction
    suspend fun insertSessionWithResults(session: LabSessionEntity, results: List<LabResultEntity>) {
        upsertSession(session)
        upsertResults(results)
    }

    @Query("DELETE FROM lab_results WHERE id = :resultId")
    suspend fun deleteResult(resultId: String)

    @Query("DELETE FROM lab_sessions WHERE id = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query(
        """
        SELECT r.id AS resultId, r.session_id AS sessionId, r.profile_id AS profileId,
               r.biomarker_id AS biomarkerId, r.raw_value AS rawValue, r.raw_unit AS rawUnit,
               r.value_qualifier AS valueQualifier, r.qualitative_text AS qualitativeText,
               r.canonical_value AS canonicalValue,
               r.lab_ref_low_raw AS labRefLowRaw, r.lab_ref_high_raw AS labRefHighRaw,
               r.lab_ref_low_canonical AS labRefLowCanonical, r.lab_ref_high_canonical AS labRefHighCanonical,
               r.flag_status AS flagStatus, r.notes AS resultNotes,
               s.collected_at AS collectedAt, s.lab_facility AS labFacility,
               s.ordering_physician AS orderingPhysician, s.fasting_status AS fastingStatus,
               s.linked_document_id AS linkedDocumentId
        FROM lab_results r
        INNER JOIN lab_sessions s ON r.session_id = s.id
        WHERE r.profile_id = :profileId
        ORDER BY s.collected_at DESC
        """
    )
    fun observeResultsForProfile(profileId: String): Flow<List<LabResultWithSession>>

    @Query(
        """
        SELECT r.id AS resultId, r.session_id AS sessionId, r.profile_id AS profileId,
               r.biomarker_id AS biomarkerId, r.raw_value AS rawValue, r.raw_unit AS rawUnit,
               r.value_qualifier AS valueQualifier, r.qualitative_text AS qualitativeText,
               r.canonical_value AS canonicalValue,
               r.lab_ref_low_raw AS labRefLowRaw, r.lab_ref_high_raw AS labRefHighRaw,
               r.lab_ref_low_canonical AS labRefLowCanonical, r.lab_ref_high_canonical AS labRefHighCanonical,
               r.flag_status AS flagStatus, r.notes AS resultNotes,
               s.collected_at AS collectedAt, s.lab_facility AS labFacility,
               s.ordering_physician AS orderingPhysician, s.fasting_status AS fastingStatus,
               s.linked_document_id AS linkedDocumentId
        FROM lab_results r
        INNER JOIN lab_sessions s ON r.session_id = s.id
        WHERE r.profile_id = :profileId AND r.biomarker_id = :biomarkerId
        ORDER BY s.collected_at ASC
        """
    )
    fun observeBiomarkerHistory(profileId: String, biomarkerId: String): Flow<List<LabResultWithSession>>

    @Query(
        """
        SELECT r.id AS resultId, r.session_id AS sessionId, r.profile_id AS profileId,
               r.biomarker_id AS biomarkerId, r.raw_value AS rawValue, r.raw_unit AS rawUnit,
               r.value_qualifier AS valueQualifier, r.qualitative_text AS qualitativeText,
               r.canonical_value AS canonicalValue,
               r.lab_ref_low_raw AS labRefLowRaw, r.lab_ref_high_raw AS labRefHighRaw,
               r.lab_ref_low_canonical AS labRefLowCanonical, r.lab_ref_high_canonical AS labRefHighCanonical,
               r.flag_status AS flagStatus, r.notes AS resultNotes,
               s.collected_at AS collectedAt, s.lab_facility AS labFacility,
               s.ordering_physician AS orderingPhysician, s.fasting_status AS fastingStatus,
               s.linked_document_id AS linkedDocumentId
        FROM lab_results r
        INNER JOIN lab_sessions s ON r.session_id = s.id
        WHERE r.profile_id = :profileId
        ORDER BY s.collected_at DESC
        """
    )
    suspend fun getResultsForProfileOnce(profileId: String): List<LabResultWithSession>
}

@Dao
interface DocumentDao {
    @Query("SELECT * FROM medical_documents WHERE profile_id = :profileId ORDER BY document_date DESC")
    fun observeDocuments(profileId: String): Flow<List<MedicalDocumentEntity>>

    @Query("SELECT * FROM medical_documents")
    suspend fun getAllDocuments(): List<MedicalDocumentEntity>

    @Query("SELECT blob_uuid FROM medical_documents WHERE profile_id = :profileId")
    suspend fun getBlobUuidsForProfile(profileId: String): List<String>

    @Query("SELECT blob_uuid FROM medical_documents")
    suspend fun getAllBlobUuids(): List<String>

    @Query("SELECT * FROM medical_documents WHERE id = :id")
    suspend fun getDocumentById(id: String): MedicalDocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocument(doc: MedicalDocumentEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDocuments(docs: List<MedicalDocumentEntity>)

    @Query("DELETE FROM medical_documents WHERE id = :id")
    suspend fun deleteDocument(id: String)

    @Query("SELECT * FROM document_links")
    suspend fun getAllLinks(): List<DocumentLinkEntity>

    @Query("SELECT * FROM document_links WHERE document_id = :documentId")
    fun observeLinksForDocument(documentId: String): Flow<List<DocumentLinkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLink(link: DocumentLinkEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLinks(links: List<DocumentLinkEntity>)

    @Query("DELETE FROM document_links WHERE document_id = :documentId AND target_type = :targetType AND target_id = :targetId")
    suspend fun deleteLink(documentId: String, targetType: String, targetId: String)

    @Query(
        """
        SELECT * FROM medical_documents
        WHERE profile_id = :profileId
          AND (title LIKE '%' || :query || '%'
               OR notes LIKE '%' || :query || '%'
               OR tags_json LIKE '%' || :query || '%'
               OR facility_or_doctor LIKE '%' || :query || '%'
               OR extracted_text LIKE '%' || :query || '%')
        ORDER BY document_date DESC
        """
    )
    suspend fun searchDocuments(profileId: String, query: String): List<MedicalDocumentEntity>
}

@Dao
interface ClinicalHistoryDao {
    // Medications
    @Query("SELECT * FROM medications WHERE profile_id = :profileId ORDER BY is_active DESC, start_date DESC")
    fun observeMedications(profileId: String): Flow<List<MedicationEntity>>

    @Query("SELECT * FROM medications")
    suspend fun getAllMedications(): List<MedicationEntity>

    @Query("SELECT * FROM medications WHERE profile_id = :profileId ORDER BY is_active DESC, start_date DESC")
    suspend fun getMedicationsForProfile(profileId: String): List<MedicationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedication(med: MedicationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMedications(meds: List<MedicationEntity>)

    @Query("DELETE FROM medications WHERE id = :id")
    suspend fun deleteMedication(id: String)

    // Allergies
    @Query("SELECT * FROM allergies WHERE profile_id = :profileId ORDER BY CASE severity WHEN 'SEVERE' THEN 0 WHEN 'MODERATE' THEN 1 ELSE 2 END, allergen ASC")
    fun observeAllergies(profileId: String): Flow<List<AllergyEntity>>

    @Query("SELECT * FROM allergies")
    suspend fun getAllAllergies(): List<AllergyEntity>

    @Query("SELECT * FROM allergies WHERE profile_id = :profileId ORDER BY CASE severity WHEN 'SEVERE' THEN 0 WHEN 'MODERATE' THEN 1 ELSE 2 END")
    suspend fun getAllergiesForProfile(profileId: String): List<AllergyEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllergy(allergy: AllergyEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAllergies(allergies: List<AllergyEntity>)

    @Query("DELETE FROM allergies WHERE id = :id")
    suspend fun deleteAllergy(id: String)

    // Conditions & Procedures
    @Query("SELECT * FROM conditions WHERE profile_id = :profileId ORDER BY CASE status WHEN 'ACTIVE' THEN 0 WHEN 'IN_REMISSION' THEN 1 ELSE 2 END, onset_date DESC")
    fun observeConditions(profileId: String): Flow<List<ConditionEntity>>

    @Query("SELECT * FROM conditions")
    suspend fun getAllConditions(): List<ConditionEntity>

    @Query("SELECT * FROM conditions WHERE profile_id = :profileId")
    suspend fun getConditionsForProfile(profileId: String): List<ConditionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCondition(condition: ConditionEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConditions(conditions: List<ConditionEntity>)

    @Query("DELETE FROM conditions WHERE id = :id")
    suspend fun deleteCondition(id: String)

    // Vaccinations
    @Query("SELECT * FROM vaccinations WHERE profile_id = :profileId ORDER BY administered_date DESC")
    fun observeVaccinations(profileId: String): Flow<List<VaccinationEntity>>

    @Query("SELECT * FROM vaccinations")
    suspend fun getAllVaccinations(): List<VaccinationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaccination(vaccination: VaccinationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVaccinations(vaccinations: List<VaccinationEntity>)

    @Query("DELETE FROM vaccinations WHERE id = :id")
    suspend fun deleteVaccination(id: String)

    // Doctor Visits
    @Query("SELECT * FROM doctor_visits WHERE profile_id = :profileId ORDER BY visit_date DESC")
    fun observeVisits(profileId: String): Flow<List<DoctorVisitEntity>>

    @Query("SELECT * FROM doctor_visits")
    suspend fun getAllVisits(): List<DoctorVisitEntity>

    @Query("SELECT * FROM doctor_visits WHERE profile_id = :profileId ORDER BY visit_date DESC")
    suspend fun getVisitsForProfile(profileId: String): List<DoctorVisitEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisit(visit: DoctorVisitEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVisits(visits: List<DoctorVisitEntity>)

    @Query("DELETE FROM doctor_visits WHERE id = :id")
    suspend fun deleteVisit(id: String)
}
