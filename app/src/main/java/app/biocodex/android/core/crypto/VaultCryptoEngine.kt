package app.biocodex.android.core.crypto

import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters
import org.bouncycastle.util.encoders.Base64
import org.json.JSONObject
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import java.util.Arrays
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.log2

data class PassphraseStrength(
    val score: Int, // 0..4
    val entropyBits: Double,
    val label: String,
    val feedback: String,
    val meetsMinimum: Boolean
)

data class WrappedSlot(
    val saltB64: String,
    val ivB64: String,
    val ciphertextB64: String,
    val argonMemKb: Int,
    val argonIterations: Int,
    val argonParallelism: Int
)

data class BiometricSlot(
    val ivB64: String,
    val ciphertextB64: String
)

data class VaultMeta(
    val version: Int = 1,
    val passphraseSlot: WrappedSlot,
    val recoverySlot: WrappedSlot,
    val biometricSlot: BiometricSlot? = null,
    val autoLockMinutes: Int = 5,
    val flagSecureEnabled: Boolean = true,
    val biometricEnabled: Boolean = false,
    val lastBackupTimestamp: Long = 0L,
    val recordsSinceLastBackup: Int = 0,
    val disclaimerAccepted: Boolean = true
)

/**
 * 3-Slot Envelope Encryption engine (KEK -> Master 256-bit DEK).
 * - Slot 1: Master Passphrase -> Argon2id -> AES-256-GCM
 * - Slot 2: Android Keystore StrongBox/TEE Biometric AES-256-GCM
 * - Slot 3: 32-char Crockford Base32 Recovery Key -> Argon2id -> AES-256-GCM
 *
 * Subkeys are derived via RFC 5869 HKDF-SHA256 for SQLCipher DB and per-file AEAD.
 */
object VaultCryptoEngine {
    private const val META_FILENAME = "vault_meta.json"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val BIOMETRIC_KEY_ALIAS = "biocodex_bio_kek_v1"
    private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
    private const val GCM_TAG_BITS = 128
    private const val GCM_IV_BYTES = 12
    private const val DEK_BYTES = 32
    private const val SALT_BYTES = 32

    // Tuned Argon2id parameters: memory-hard while remaining 250-450ms on mid-range mobile CPUs
    const val DEFAULT_ARGON_MEM_KB = 32768 // 32 MiB
    const val DEFAULT_ARGON_ITERATIONS = 3
    const val DEFAULT_ARGON_PARALLELISM = 1

    const val MIN_PASSPHRASE_LENGTH = 12

    private const val CROCKFORD_ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    private val secureRandom = SecureRandom()

    fun isVaultInitialized(context: Context): Boolean = metaFile(context).exists()

    fun loadVaultMeta(context: Context): VaultMeta? {
        val file = metaFile(context)
        if (!file.exists()) return null
        return try {
            parseVaultMeta(JSONObject(file.readText(StandardCharsets.UTF_8)))
        } catch (_: Exception) {
            null
        }
    }

    fun saveVaultMeta(context: Context, meta: VaultMeta) {
        val file = metaFile(context)
        val tmp = File(context.filesDir, "$META_FILENAME.tmp")
        tmp.writeText(serializeVaultMeta(meta).toString(2), StandardCharsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(serializeVaultMeta(meta).toString(2), StandardCharsets.UTF_8)
            tmp.delete()
        }
    }

    /**
     * Generates a fresh 32-character Crockford Base32 Recovery Key (160 bits of entropy),
     * formatted in 8 groups of 4 characters for human transcription.
     */
    fun generateRecoveryKey(): String {
        val sb = StringBuilder(39)
        for (i in 0 until 32) {
            if (i > 0 && i % 4 == 0) sb.append('-')
            sb.append(CROCKFORD_ALPHABET[secureRandom.nextInt(CROCKFORD_ALPHABET.length)])
        }
        return sb.toString()
    }

    fun normalizeRecoveryKey(raw: String): String {
        return raw.uppercase()
            .replace("-", "")
            .replace(" ", "")
            .replace('I', '1')
            .replace('L', '1')
            .replace('O', '0')
    }

    /**
     * Initializes a new encrypted vault: creates a random 256-bit DEK and wraps it in Slot 1
     * (passphrase) and Slot 3 (recovery key). Returns (Master DEK, VaultMeta).
     */
    fun initializeVault(
        context: Context,
        passphrase: CharArray,
        recoveryKey: String
    ): Pair<ByteArray, VaultMeta> {
        require(passphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "Passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        val dek = ByteArray(DEK_BYTES).also { secureRandom.nextBytes(it) }
        val normalizedRecovery = normalizeRecoveryKey(recoveryKey).toCharArray()
        return try {
            val passSlot = wrapDekWithArgon2(dek, passphrase, "passphrase")
            val recSlot = wrapDekWithArgon2(dek, normalizedRecovery, "recovery")
            val meta = VaultMeta(
                version = 1,
                passphraseSlot = passSlot,
                recoverySlot = recSlot,
                biometricSlot = null,
                autoLockMinutes = 5,
                flagSecureEnabled = true,
                biometricEnabled = false,
                lastBackupTimestamp = 0L,
                recordsSinceLastBackup = 0,
                disclaimerAccepted = true
            )
            saveVaultMeta(context, meta)
            dek to meta
        } finally {
            Arrays.fill(normalizedRecovery, '\u0000')
        }
    }

    fun unlockWithPassphrase(context: Context, passphrase: CharArray): ByteArray {
        val meta = loadVaultMeta(context)
            ?: throw IllegalStateException("Vault has not been initialized")
        return unwrapDekWithArgon2(meta.passphraseSlot, passphrase, "passphrase")
    }

    fun unlockWithRecoveryKey(context: Context, recoveryKey: String): ByteArray {
        val meta = loadVaultMeta(context)
            ?: throw IllegalStateException("Vault has not been initialized")
        val normalized = normalizeRecoveryKey(recoveryKey).toCharArray()
        return try {
            unwrapDekWithArgon2(meta.recoverySlot, normalized, "recovery")
        } finally {
            Arrays.fill(normalized, '\u0000')
        }
    }

    /**
     * Rotates Slot 1 (Master Passphrase) by re-wrapping the existing Master DEK without
     * needing to re-encrypt the SQLCipher database or any encrypted vault blobs.
     */
    fun changeMasterPassphrase(
        context: Context,
        currentDek: ByteArray,
        newPassphrase: CharArray
    ): VaultMeta {
        require(newPassphrase.size >= MIN_PASSPHRASE_LENGTH) {
            "New passphrase must be at least $MIN_PASSPHRASE_LENGTH characters"
        }
        val meta = loadVaultMeta(context)
            ?: throw IllegalStateException("Vault has not been initialized")
        val newSlot = wrapDekWithArgon2(currentDek, newPassphrase, "passphrase")
        val updated = meta.copy(passphraseSlot = newSlot)
        saveVaultMeta(context, updated)
        return updated
    }

    fun updateSettingsMeta(context: Context, transform: (VaultMeta) -> VaultMeta): VaultMeta? {
        val current = loadVaultMeta(context) ?: return null
        val updated = transform(current)
        saveVaultMeta(context, updated)
        return updated
    }

    // --- Slot 2: Android Keystore Biometric Key Wrapping ---

    fun getOrCreateBiometricEncryptCipher(): Cipher {
        val secretKey = generateOrGetBiometricKey(recreate = true)
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        return cipher
    }

    /**
     * Returns a Cipher ready for BiometricPrompt decryption, or null if the key was
     * invalidated (e.g. new fingerprint enrolled) so the UI can gracefully fall back to Passphrase.
     */
    fun getBiometricDecryptCipher(context: Context): Cipher? {
        val meta = loadVaultMeta(context) ?: return null
        val slot = meta.biometricSlot ?: return null
        if (!meta.biometricEnabled) return null
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val key = keyStore.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey ?: return null
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            val iv = Base64.decode(slot.ivB64)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher
        } catch (_: KeyPermanentlyInvalidatedException) {
            // Biometric enrollment changed; disable slot cleanly — DEK remains safe in Slots 1 & 3
            disableBiometricSlot(context)
            null
        } catch (_: Exception) {
            null
        }
    }

    fun enrollBiometricSlot(context: Context, dek: ByteArray, authenticatedEncryptCipher: Cipher): VaultMeta {
        authenticatedEncryptCipher.updateAAD("biocodex-dek-slot-v1:biometric".toByteArray(StandardCharsets.UTF_8))
        val ciphertext = authenticatedEncryptCipher.doFinal(dek)
        val iv = authenticatedEncryptCipher.iv
        val slot = BiometricSlot(
            ivB64 = Base64.toBase64String(iv),
            ciphertextB64 = Base64.toBase64String(ciphertext)
        )
        val meta = loadVaultMeta(context) ?: throw IllegalStateException("Vault not initialized")
        val updated = meta.copy(biometricSlot = slot, biometricEnabled = true)
        saveVaultMeta(context, updated)
        return updated
    }

    fun unlockWithBiometricCipher(context: Context, authenticatedDecryptCipher: Cipher): ByteArray {
        val meta = loadVaultMeta(context) ?: throw IllegalStateException("Vault not initialized")
        val slot = meta.biometricSlot ?: throw GeneralSecurityException("Biometric slot not configured")
        authenticatedDecryptCipher.updateAAD("biocodex-dek-slot-v1:biometric".toByteArray(StandardCharsets.UTF_8))
        val ciphertext = Base64.decode(slot.ciphertextB64)
        return authenticatedDecryptCipher.doFinal(ciphertext)
    }

    fun disableBiometricSlot(context: Context) {
        try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            if (keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)) {
                keyStore.deleteEntry(BIOMETRIC_KEY_ALIAS)
            }
        } catch (_: Exception) {
            // Best-effort cleanup
        }
        updateSettingsMeta(context) { it.copy(biometricSlot = null, biometricEnabled = false) }
    }

    private fun generateOrGetBiometricKey(recreate: Boolean): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (recreate && keyStore.containsAlias(BIOMETRIC_KEY_ALIAS)) {
            keyStore.deleteEntry(BIOMETRIC_KEY_ALIAS)
        }
        val existing = keyStore.getKey(BIOMETRIC_KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

        val builder = KeyGenParameterSpec.Builder(
            BIOMETRIC_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setKeySize(256)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setUserAuthenticationRequired(true)
            .setInvalidatedByBiometricEnrollment(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                builder.setIsStrongBoxBacked(true)
            }
            keyGenerator.init(builder.build())
            keyGenerator.generateKey()
        } catch (_: Exception) {
            // Fallback to TEE Keystore on devices/emulators without dedicated StrongBox HSM
            val teeBuilder = KeyGenParameterSpec.Builder(
                BIOMETRIC_KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                teeBuilder.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            }
            keyGenerator.init(teeBuilder.build())
            keyGenerator.generateKey()
        }
    }

    // --- HKDF-SHA256 Subkey Derivation (RFC 5869) ---

    fun deriveDbKey(dek: ByteArray): ByteArray =
        hkdfSha256(ikm = dek, salt = "BioCodex-Salt-v1".toByteArray(), info = "biocodex-sqlcipher-db-v1".toByteArray(), length = 32)

    fun deriveFileRootKey(dek: ByteArray): ByteArray =
        hkdfSha256(ikm = dek, salt = "BioCodex-Salt-v1".toByteArray(), info = "biocodex-file-vault-v1".toByteArray(), length = 32)

    fun derivePerFileKey(fileRootKey: ByteArray, profileId: String, blobUuid: String): ByteArray =
        hkdfSha256(
            ikm = fileRootKey,
            salt = "BioCodex-File-v1".toByteArray(),
            info = "$profileId:$blobUuid".toByteArray(StandardCharsets.UTF_8),
            length = 32
        )

    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)

        val result = ByteArray(length)
        var t = ByteArray(0)
        var offset = 0
        var counter = 1
        while (offset < length) {
            mac.init(SecretKeySpec(prk, "HmacSHA256"))
            mac.update(t)
            mac.update(info)
            mac.update(counter.toByte())
            t = mac.doFinal()
            val copyLen = minOf(t.size, length - offset)
            System.arraycopy(t, 0, result, offset, copyLen)
            offset += copyLen
            counter++
        }
        Arrays.fill(prk, 0)
        Arrays.fill(t, 0)
        return result
    }

    // --- Argon2id + AES-256-GCM Slot Helpers ---

    fun deriveArgon2idKey(
        secret: CharArray,
        salt: ByteArray,
        memKb: Int = DEFAULT_ARGON_MEM_KB,
        iterations: Int = DEFAULT_ARGON_ITERATIONS,
        parallelism: Int = DEFAULT_ARGON_PARALLELISM
    ): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withMemoryAsKB(memKb)
            .withIterations(iterations)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build()
        val generator = Argon2BytesGenerator()
        generator.init(params)
        val out = ByteArray(32)
        generator.generateBytes(secret, out, 0, out.size)
        return out
    }

    fun wrapDekWithArgon2(
        dek: ByteArray,
        secret: CharArray,
        slotName: String,
        memKb: Int = DEFAULT_ARGON_MEM_KB,
        iterations: Int = DEFAULT_ARGON_ITERATIONS,
        parallelism: Int = DEFAULT_ARGON_PARALLELISM
    ): WrappedSlot {
        val salt = ByteArray(SALT_BYTES).also { secureRandom.nextBytes(it) }
        val iv = ByteArray(GCM_IV_BYTES).also { secureRandom.nextBytes(it) }
        val kek = deriveArgon2idKey(secret, salt, memKb, iterations, parallelism)
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD("biocodex-dek-slot-v1:$slotName".toByteArray(StandardCharsets.UTF_8))
            val ciphertext = cipher.doFinal(dek)
            WrappedSlot(
                saltB64 = Base64.toBase64String(salt),
                ivB64 = Base64.toBase64String(iv),
                ciphertextB64 = Base64.toBase64String(ciphertext),
                argonMemKb = memKb,
                argonIterations = iterations,
                argonParallelism = parallelism
            )
        } finally {
            Arrays.fill(kek, 0)
        }
    }

    fun unwrapDekWithArgon2(slot: WrappedSlot, secret: CharArray, slotName: String): ByteArray {
        val salt = Base64.decode(slot.saltB64)
        val iv = Base64.decode(slot.ivB64)
        val ciphertext = Base64.decode(slot.ciphertextB64)
        val kek = deriveArgon2idKey(
            secret = secret,
            salt = salt,
            memKb = slot.argonMemKb,
            iterations = slot.argonIterations,
            parallelism = slot.argonParallelism
        )
        return try {
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(kek, "AES"), GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD("biocodex-dek-slot-v1:$slotName".toByteArray(StandardCharsets.UTF_8))
            cipher.doFinal(ciphertext)
        } finally {
            Arrays.fill(kek, 0)
        }
    }

    fun evaluatePassphraseStrength(passphrase: String): PassphraseStrength {
        if (passphrase.isEmpty()) {
            return PassphraseStrength(0, 0.0, "Empty", "Minimum $MIN_PASSPHRASE_LENGTH characters required", false)
        }
        var pool = 0
        if (passphrase.any { it.isLowerCase() }) pool += 26
        if (passphrase.any { it.isUpperCase() }) pool += 26
        if (passphrase.any { it.isDigit() }) pool += 10
        if (passphrase.any { !it.isLetterOrDigit() }) pool += 33
        if (pool == 0) pool = 26

        val uniqueChars = passphrase.toSet().size
        val repeatPenalty = if (uniqueChars < passphrase.length / 2) 0.65 else 1.0
        val commonPenalty = if (
            passphrase.lowercase().contains("password") ||
            passphrase.lowercase().contains("123456") ||
            passphrase.lowercase().contains("qwerty") ||
            passphrase.lowercase().contains("biocodex")
        ) 0.55 else 1.0

        val entropy = passphrase.length * log2(pool.toDouble()) * repeatPenalty * commonPenalty
        val meetsMin = passphrase.length >= MIN_PASSPHRASE_LENGTH

        return when {
            !meetsMin -> PassphraseStrength(
                score = if (passphrase.length >= 8) 1 else 0,
                entropyBits = entropy,
                label = "Too Short",
                feedback = "Add ${MIN_PASSPHRASE_LENGTH - passphrase.length} more characters (4+ random words work great)",
                meetsMinimum = false
            )
            entropy < 55.0 -> PassphraseStrength(
                score = 2,
                entropyBits = entropy,
                label = "Fair",
                feedback = "Add another word, symbol, or number for stronger protection",
                meetsMinimum = true
            )
            entropy < 75.0 -> PassphraseStrength(
                score = 3,
                entropyBits = entropy,
                label = "Strong",
                feedback = "Solid clinical vault passphrase",
                meetsMinimum = true
            )
            else -> PassphraseStrength(
                score = 4,
                entropyBits = entropy,
                label = "Sovereign",
                feedback = "High-entropy passphrase resistant to offline brute force",
                meetsMinimum = true
            )
        }
    }

    fun zeroize(bytes: ByteArray?) {
        if (bytes != null) Arrays.fill(bytes, 0)
    }

    private fun metaFile(context: Context): File = File(context.filesDir, META_FILENAME)

    private fun serializeVaultMeta(meta: VaultMeta): JSONObject = JSONObject().apply {
        put("version", meta.version)
        put("passphraseSlot", serializeSlot(meta.passphraseSlot))
        put("recoverySlot", serializeSlot(meta.recoverySlot))
        meta.biometricSlot?.let { bio ->
            put("biometricSlot", JSONObject().apply {
                put("ivB64", bio.ivB64)
                put("ciphertextB64", bio.ciphertextB64)
            })
        }
        put("autoLockMinutes", meta.autoLockMinutes)
        put("flagSecureEnabled", meta.flagSecureEnabled)
        put("biometricEnabled", meta.biometricEnabled)
        put("lastBackupTimestamp", meta.lastBackupTimestamp)
        put("recordsSinceLastBackup", meta.recordsSinceLastBackup)
        put("disclaimerAccepted", meta.disclaimerAccepted)
    }

    private fun serializeSlot(slot: WrappedSlot): JSONObject = JSONObject().apply {
        put("saltB64", slot.saltB64)
        put("ivB64", slot.ivB64)
        put("ciphertextB64", slot.ciphertextB64)
        put("argonMemKb", slot.argonMemKb)
        put("argonIterations", slot.argonIterations)
        put("argonParallelism", slot.argonParallelism)
    }

    private fun parseVaultMeta(json: JSONObject): VaultMeta {
        val bioObj = json.optJSONObject("biometricSlot")
        return VaultMeta(
            version = json.optInt("version", 1),
            passphraseSlot = parseSlot(json.getJSONObject("passphraseSlot")),
            recoverySlot = parseSlot(json.getJSONObject("recoverySlot")),
            biometricSlot = bioObj?.let {
                BiometricSlot(it.getString("ivB64"), it.getString("ciphertextB64"))
            },
            autoLockMinutes = json.optInt("autoLockMinutes", 5),
            flagSecureEnabled = json.optBoolean("flagSecureEnabled", true),
            biometricEnabled = json.optBoolean("biometricEnabled", false),
            lastBackupTimestamp = json.optLong("lastBackupTimestamp", 0L),
            recordsSinceLastBackup = json.optInt("recordsSinceLastBackup", 0),
            disclaimerAccepted = json.optBoolean("disclaimerAccepted", true)
        )
    }

    private fun parseSlot(json: JSONObject): WrappedSlot = WrappedSlot(
        saltB64 = json.getString("saltB64"),
        ivB64 = json.getString("ivB64"),
        ciphertextB64 = json.getString("ciphertextB64"),
        argonMemKb = json.optInt("argonMemKb", DEFAULT_ARGON_MEM_KB),
        argonIterations = json.optInt("argonIterations", DEFAULT_ARGON_ITERATIONS),
        argonParallelism = json.optInt("argonParallelism", DEFAULT_ARGON_PARALLELISM)
    )
}
