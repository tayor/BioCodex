package app.biocodex.android

import app.biocodex.android.core.crypto.VaultCryptoEngine
import app.biocodex.android.core.domain.BiomarkerCatalogSeed
import app.biocodex.android.core.domain.BiomarkerFlag
import app.biocodex.android.core.domain.ReferenceRangeEvaluator
import app.biocodex.android.core.domain.UnitConversionEngine
import app.biocodex.android.core.domain.ValueQualifier
import app.biocodex.android.feature.ocr.PdfLabTextParser
import org.junit.Assert.*
import org.junit.Test
import java.security.GeneralSecurityException

class BioCodexCoreUnitTest {

    @Test
    fun catalogHasOver150BiomarkersWithUniqueIds() {
        val defs = BiomarkerCatalogSeed.allDefinitions
        assertTrue("Expected 150+ biomarkers, got ${defs.size}", defs.size >= 150)
        assertEquals(defs.size, defs.map { it.id }.toSet().size)
    }

    @Test
    fun glucoseAndVitaminDConversionsMatchClinicalFactors() {
        val defs = BiomarkerCatalogSeed.allDefinitions.associateBy { it.id }

        val glucose = defs["glucose_fasting"]!!
        val gluSi = UnitConversionEngine.toCanonical(100.0, "mg/dL", glucose)
        assertEquals(5.55, gluSi, 0.01)
        val gluBackUs = UnitConversionEngine.fromCanonical(gluSi, "mg/dL", glucose)
        assertEquals(100.0, gluBackUs, 0.01)

        val vitD = defs["vitamin_d_25oh"]!!
        val vitDSi = UnitConversionEngine.toCanonical(40.0, "ng/mL", vitD)
        assertEquals(99.84, vitDSi, 0.05)
        val vitDBack = UnitConversionEngine.fromCanonical(vitDSi, "ng/mL", vitD)
        assertEquals(40.0, vitDBack, 0.05)
    }

    @Test
    fun hba1cNonLinearOffsetConversionIsAccurate() {
        val hba1c = BiomarkerCatalogSeed.allDefinitions.first { it.id == "hba1c" }
        // 5.7% NGSP == 10.929 * (5.7 - 2.15) = 38.79795 mmol/mol IFCC
        val ifcc = UnitConversionEngine.toCanonical(5.7, "%", hba1c)
        assertEquals(38.8, ifcc, 0.1)
        val backNgsp = UnitConversionEngine.fromCanonical(ifcc, "%", hba1c)
        assertEquals(5.7, backNgsp, 0.01)
    }

    @Test
    fun plausibilityCheckerCatchesDecimalShiftOutliers() {
        val potassium = BiomarkerCatalogSeed.allDefinitions.first { it.id == "potassium" }
        assertNull(UnitConversionEngine.checkPlausibilityWarning(4.2, "mEq/L", potassium))
        assertNotNull(UnitConversionEngine.checkPlausibilityWarning(42.0, "mEq/L", potassium))
    }

    @Test
    fun referenceRangeEvaluatorHandlesOptimalAbnormalAndInequalities() {
        assertEquals(
            BiomarkerFlag.OPTIMAL,
            ReferenceRangeEvaluator.evaluateFlag(1.8, ValueQualifier.EXACT, 0.45, 4.5, 0.5, 2.5)
        )
        assertEquals(
            BiomarkerFlag.NORMAL,
            ReferenceRangeEvaluator.evaluateFlag(3.8, ValueQualifier.EXACT, 0.45, 4.5, 0.5, 2.5)
        )
        assertEquals(
            BiomarkerFlag.HIGH,
            ReferenceRangeEvaluator.evaluateFlag(5.5, ValueQualifier.EXACT, 0.45, 4.5, 0.5, 2.5)
        )
        assertEquals(
            BiomarkerFlag.OPTIMAL,
            ReferenceRangeEvaluator.evaluateFlag(0.3, ValueQualifier.LESS_THAN, 0.0, 3.0, 0.0, 1.0)
        )
    }

    @Test
    fun argon2idSlotWrapUnwrapAndTamperRejection() {
        val dek = ByteArray(32) { (it * 7 + 3).toByte() }
        val pass = "correct-horse-battery-staple".toCharArray()
        val slot = VaultCryptoEngine.wrapDekWithArgon2(dek, pass, "passphrase", memKb = 1024, iterations = 1)
        val unwrapped = VaultCryptoEngine.unwrapDekWithArgon2(slot, pass, "passphrase")
        assertArrayEquals(dek, unwrapped)

        // Wrong passphrase must fail GCM authentication
        var failed = false
        try {
            VaultCryptoEngine.unwrapDekWithArgon2(slot, "wrong-passphrase-1234".toCharArray(), "passphrase")
        } catch (_: GeneralSecurityException) {
            failed = true
        }
        assertTrue("Expected wrong passphrase to throw GeneralSecurityException", failed)
    }

    @Test
    fun hkdfSubkeysAreDomainSeparated() {
        val dek = ByteArray(32) { 0x42.toByte() }
        val dbKey = VaultCryptoEngine.deriveDbKey(dek)
        val fileRoot = VaultCryptoEngine.deriveFileRootKey(dek)
        assertFalse(dbKey.contentEquals(fileRoot))
        val fileA = VaultCryptoEngine.derivePerFileKey(fileRoot, "prof1", "uuid-a")
        val fileB = VaultCryptoEngine.derivePerFileKey(fileRoot, "prof1", "uuid-b")
        assertFalse(fileA.contentEquals(fileB))
    }

    @Test
    fun offlineLabTextParserExtractsClinicalRows() {
        val sampleLabText = """
            Quest Diagnostics - Comprehensive Lab Report
            TSH 2.14 mIU/L 0.45 - 4.50
            25-OH Vitamin D 58.4 ng/mL 30.0 - 100.0
            Ferritin 64 ng/mL 15 - 150
            HbA1c 5.3 % 4.0 - 5.6
            hs-CRP < 0.3 mg/L 0.0 - 3.0
        """.trimIndent()

        val outcome = PdfLabTextParser.parseTextToCandidates(sampleLabText, 1, BiomarkerCatalogSeed.allDefinitions)
        assertEquals("Quest Diagnostics", outcome.detectedFacility)
        assertTrue("Expected at least 4 parsed analytes, got ${outcome.candidates.size}", outcome.candidates.size >= 4)
        val tsh = outcome.candidates.firstOrNull { it.matchedBiomarker.id == "tsh" }
        assertNotNull(tsh)
        assertEquals(2.14, tsh!!.parsedValue!!, 0.001)
    }
}
