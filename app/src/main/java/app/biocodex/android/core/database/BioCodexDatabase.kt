package app.biocodex.android.core.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import java.util.Arrays

@Database(
    entities = [
        ProfileEntity::class,
        BiomarkerDefinitionEntity::class,
        BiomarkerProfilePrefEntity::class,
        LabSessionEntity::class,
        LabResultEntity::class,
        MedicalDocumentEntity::class,
        DocumentLinkEntity::class,
        MedicationEntity::class,
        AllergyEntity::class,
        ConditionEntity::class,
        VaccinationEntity::class,
        DoctorVisitEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class BioCodexDatabase : RoomDatabase() {
    abstract fun profileDao(): ProfileDao
    abstract fun biomarkerDao(): BiomarkerDao
    abstract fun labDao(): LabDao
    abstract fun documentDao(): DocumentDao
    abstract fun clinicalHistoryDao(): ClinicalHistoryDao

    companion object {
        const val DB_NAME = "biocodex_vault.db"

        @Volatile
        private var sqlCipherLoaded = false

        private fun ensureSqlCipherLoaded() {
            if (!sqlCipherLoaded) {
                synchronized(this) {
                    if (!sqlCipherLoaded) {
                        System.loadLibrary("sqlcipher")
                        sqlCipherLoaded = true
                    }
                }
            }
        }

        /**
         * Opens the AES-256-CBC SQLCipher-encrypted Room database using the HKDF-derived DB key.
         * The passphrase byte array copy is zeroed once handed off to SQLCipher.
         */
        fun openEncrypted(context: Context, dbKey: ByteArray): BioCodexDatabase {
            ensureSqlCipherLoaded()
            val keyCopy = dbKey.copyOf()
            return try {
                val factory = SupportOpenHelperFactory(keyCopy)
                Room.databaseBuilder(
                    context.applicationContext,
                    BioCodexDatabase::class.java,
                    DB_NAME
                )
                    .openHelperFactory(factory)
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .build()
            } finally {
                Arrays.fill(keyCopy, 0)
            }
        }
    }
}
