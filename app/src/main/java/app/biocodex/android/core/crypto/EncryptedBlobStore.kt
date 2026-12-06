package app.biocodex.android.core.crypto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.RequiresApi
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Arrays
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

data class StoredBlobResult(
    val blobUuid: String,
    val plaintextSize: Long,
    val sha256Hex: String
)

/**
 * Chunked Random-Access AES-256-GCM Encrypted Blob Store.
 * - Each attachment lives at filesDir/vault_blobs/<uuid>.enc.
 * - Chunks are 64 KiB plaintext + 16-byte GCM auth tag, authenticated with AAD binding
 *   (profileId | blobUuid | chunkIndex | isLast).
 * - Supports O(1) random-access byte range decryption directly into RAM via ProxyFileDescriptor
 *   so PdfRenderer NEVER writes a single plaintext byte to disk or cacheDir.
 */
class EncryptedBlobStore(
    private val context: Context,
    private val fileRootKey: ByteArray
) {
    companion object {
        private val MAGIC = byteArrayOf('B'.code.toByte(), 'C'.code.toByte(), 'X'.code.toByte(), 'B'.code.toByte())
        private const val FORMAT_VERSION: Short = 1
        private const val HEADER_SIZE = 36
        private const val CHUNK_PLAINTEXT_SIZE = 65536 // 64 KiB
        private const val GCM_TAG_BYTES = 16
        private const val GCM_TAG_BITS = 128
        private const val BASE_NONCE_BYTES = 8
        private const val AES_GCM = "AES/GCM/NoPadding"
        private val UUID_REGEX = Regex("^[a-fA-F0-9\\-]{8,64}$")
        private val secureRandom = SecureRandom()
    }

    private val blobDir: File = File(context.filesDir, "vault_blobs").apply { mkdirs() }
    private val proxyThread = HandlerThread("BioCodexProxyFD").apply { start() }
    private val proxyHandler = Handler(proxyThread.looper)

    fun resolveBlobFile(blobUuid: String): File {
        require(UUID_REGEX.matches(blobUuid)) { "Invalid blob UUID" }
        val candidate = File(blobDir, "$blobUuid.enc").canonicalFile
        val basePath = blobDir.canonicalPath + File.separator
        if (!candidate.path.startsWith(basePath)) {
            throw SecurityException("Blob path escapes vault directory")
        }
        return candidate
    }

    fun writeEncryptedBlob(
        profileId: String,
        plaintextBytes: ByteArray,
        forcedUuid: String? = null
    ): StoredBlobResult {
        val blobUuid = forcedUuid ?: UUID.randomUUID().toString()
        val fileKey = VaultCryptoEngine.derivePerFileKey(fileRootKey, profileId, blobUuid)
        val sha256 = MessageDigest.getInstance("SHA-256").digest(plaintextBytes).toHexString()
        val baseNonce = ByteArray(BASE_NONCE_BYTES).also { secureRandom.nextBytes(it) }
        val outFile = resolveBlobFile(blobUuid)

        try {
            val header = ByteBuffer.allocate(HEADER_SIZE).apply {
                put(MAGIC)
                putShort(FORMAT_VERSION)
                putInt(CHUNK_PLAINTEXT_SIZE)
                putLong(plaintextBytes.size.toLong())
                put(baseNonce)
                put(ByteArray(10)) // reserved
            }.array()

            FileOutputStream(outFile).use { fos ->
                fos.write(header)
                val keySpec = SecretKeySpec(fileKey, "AES")
                if (plaintextBytes.isEmpty()) {
                    val iv = buildChunkIv(baseNonce, 0)
                    val cipher = Cipher.getInstance(AES_GCM)
                    cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
                    cipher.updateAAD(buildChunkAad(profileId, blobUuid, 0, true))
                    fos.write(cipher.doFinal(ByteArray(0)))
                } else {
                    var offset = 0
                    var chunkIndex = 0
                    while (offset < plaintextBytes.size) {
                        val len = minOf(CHUNK_PLAINTEXT_SIZE, plaintextBytes.size - offset)
                        val isLast = (offset + len) >= plaintextBytes.size
                        val iv = buildChunkIv(baseNonce, chunkIndex)
                        val cipher = Cipher.getInstance(AES_GCM)
                        cipher.init(Cipher.ENCRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
                        cipher.updateAAD(buildChunkAad(profileId, blobUuid, chunkIndex, isLast))
                        val encryptedChunk = cipher.doFinal(plaintextBytes, offset, len)
                        fos.write(encryptedChunk)
                        offset += len
                        chunkIndex++
                    }
                }
                fos.fd.sync()
            }
            return StoredBlobResult(blobUuid, plaintextBytes.size.toLong(), sha256)
        } finally {
            Arrays.fill(fileKey, 0)
        }
    }

    fun readFullPlaintext(profileId: String, blobUuid: String): ByteArray {
        val file = resolveBlobFile(blobUuid)
        val header = readHeader(file)
        if (header.plaintextSize == 0L) return ByteArray(0)
        val out = ByteArray(header.plaintextSize.toInt())
        val read = readPlaintextRange(profileId, blobUuid, 0L, out, 0, out.size)
        if (read != out.size) {
            throw GeneralSecurityException("Truncated encrypted blob")
        }
        return out
    }

    fun readPlaintextRange(
        profileId: String,
        blobUuid: String,
        offset: Long,
        dest: ByteArray,
        destOffset: Int,
        length: Int
    ): Int {
        val file = resolveBlobFile(blobUuid)
        val header = readHeader(file)
        if (offset >= header.plaintextSize || length <= 0) return 0

        val bytesToRead = minOf(length.toLong(), header.plaintextSize - offset).toInt()
        val fileKey = VaultCryptoEngine.derivePerFileKey(fileRootKey, profileId, blobUuid)
        val keySpec = SecretKeySpec(fileKey, "AES")
        val chunkPlainSize = header.chunkSize
        val totalChunks = ((header.plaintextSize + chunkPlainSize - 1) / chunkPlainSize).toInt().coerceAtLeast(1)

        try {
            RandomAccessFile(file, "r").use { raf ->
                var remaining = bytesToRead
                var curPlainOffset = offset
                var curDestOffset = destOffset

                while (remaining > 0) {
                    val chunkIndex = (curPlainOffset / chunkPlainSize).toInt()
                    val offsetInChunk = (curPlainOffset % chunkPlainSize).toInt()
                    val isLast = chunkIndex == totalChunks - 1
                    val expectedPlainLen = if (isLast) {
                        val rem = (header.plaintextSize - chunkIndex.toLong() * chunkPlainSize).toInt()
                        if (rem == 0 && header.plaintextSize > 0) chunkPlainSize else rem
                    } else {
                        chunkPlainSize
                    }
                    val encryptedChunkOffset = HEADER_SIZE.toLong() +
                        chunkIndex.toLong() * (chunkPlainSize + GCM_TAG_BYTES)
                    val encryptedChunkLen = expectedPlainLen + GCM_TAG_BYTES
                    val encBuf = ByteArray(encryptedChunkLen)
                    raf.seek(encryptedChunkOffset)
                    raf.readFully(encBuf)

                    val iv = buildChunkIv(header.baseNonce, chunkIndex)
                    val cipher = Cipher.getInstance(AES_GCM)
                    cipher.init(Cipher.DECRYPT_MODE, keySpec, GCMParameterSpec(GCM_TAG_BITS, iv))
                    cipher.updateAAD(buildChunkAad(profileId, blobUuid, chunkIndex, isLast))
                    val plainChunk = cipher.doFinal(encBuf)

                    val copyLen = minOf(remaining, plainChunk.size - offsetInChunk)
                    System.arraycopy(plainChunk, offsetInChunk, dest, curDestOffset, copyLen)
                    Arrays.fill(plainChunk, 0)

                    remaining -= copyLen
                    curPlainOffset += copyLen
                    curDestOffset += copyLen
                }
            }
            return bytesToRead
        } finally {
            Arrays.fill(fileKey, 0)
        }
    }

    /**
     * Opens a zero-disk-leakage seekable ParcelFileDescriptor for Android PdfRenderer
     * using StorageManager.openProxyFileDescriptor (API 26+).
     */
    @RequiresApi(Build.VERSION_CODES.O)
    fun openEncryptedPdfDescriptor(profileId: String, blobUuid: String): ParcelFileDescriptor {
        val file = resolveBlobFile(blobUuid)
        val header = readHeader(file)
        val storageManager = context.getSystemService(Context.STORAGE_SERVICE) as StorageManager
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = header.plaintextSize

            override fun onRead(offset: Long, size: Int, data: ByteArray): Int {
                return try {
                    readPlaintextRange(profileId, blobUuid, offset, data, 0, size)
                } catch (_: Exception) {
                    throw ErrnoException("onRead", OsConstants.EIO)
                }
            }

            override fun onRelease() {
                // No plaintext files to clean up — all decryption happened strictly in RAM
            }
        }
        return storageManager.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            callback,
            proxyHandler
        )
    }

    fun shredBlob(blobUuid: String) {
        try {
            val file = resolveBlobFile(blobUuid)
            if (file.exists()) {
                val len = file.length().coerceAtMost(4L * 1024 * 1024).toInt()
                if (len > 0) {
                    RandomAccessFile(file, "rw").use { raf ->
                        val noise = ByteArray(minOf(len, 65536))
                        var written = 0
                        while (written < len) {
                            secureRandom.nextBytes(noise)
                            val chunk = minOf(noise.size, len - written)
                            raf.write(noise, 0, chunk)
                            written += chunk
                        }
                        raf.fd.sync()
                    }
                }
                file.delete()
            }
        } catch (_: Exception) {
            // Best-effort shred
        }
    }

    /**
     * Garbage collects orphan encrypted blobs not referenced by any database document row.
     */
    fun sweepOrphanBlobs(activeBlobUuids: Set<String>) {
        blobDir.listFiles()?.forEach { file ->
            if (file.isFile && file.name.endsWith(".enc")) {
                val uuid = file.name.removeSuffix(".enc")
                if (uuid !in activeBlobUuids) {
                    shredBlob(uuid)
                }
            }
        }
    }

    /**
     * Strips all EXIF/GPS/camera metadata from an image strictly in RAM, applies correct
     * orientation, and optionally resizes large 12MP captures to max 2000px for crisp readability.
     */
    fun stripExifAndNormalizeImage(rawImageBytes: ByteArray, compress: Boolean = true): ByteArray {
        val orientation = try {
            ExifInterface(ByteArrayInputStream(rawImageBytes)).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val bitmap = BitmapFactory.decodeByteArray(rawImageBytes, 0, rawImageBytes.size)
            ?: throw IllegalArgumentException("Unable to decode image bytes")

        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        }

        val maxDim = if (compress) 2000 else 4096
        val largestSide = maxOf(bitmap.width, bitmap.height)
        if (largestSide > maxDim) {
            val scale = maxDim.toFloat() / largestSide.toFloat()
            matrix.postScale(scale, scale)
        }

        val normalized = if (!matrix.isIdentity) {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                .also { if (it !== bitmap) bitmap.recycle() }
        } else {
            bitmap
        }

        val baos = ByteArrayOutputStream()
        normalized.compress(Bitmap.CompressFormat.JPEG, if (compress) 86 else 95, baos)
        normalized.recycle()
        return baos.toByteArray()
    }

    fun close() {
        Arrays.fill(fileRootKey, 0)
        proxyThread.quitSafely()
    }

    private data class BlobHeader(
        val chunkSize: Int,
        val plaintextSize: Long,
        val baseNonce: ByteArray
    )

    private fun readHeader(file: File): BlobHeader {
        if (!file.exists() || file.length() < HEADER_SIZE) {
            throw GeneralSecurityException("Encrypted blob missing or corrupted")
        }
        val bytes = ByteArray(HEADER_SIZE)
        RandomAccessFile(file, "r").use { it.readFully(bytes) }
        val buf = ByteBuffer.wrap(bytes)
        val magic = ByteArray(4).also { buf.get(it) }
        if (!magic.contentEquals(MAGIC)) {
            throw GeneralSecurityException("Invalid encrypted blob header")
        }
        val version = buf.short
        if (version != FORMAT_VERSION) {
            throw GeneralSecurityException("Unsupported encrypted blob version: $version")
        }
        val chunkSize = buf.int
        val plaintextSize = buf.long
        val baseNonce = ByteArray(BASE_NONCE_BYTES).also { buf.get(it) }
        return BlobHeader(chunkSize, plaintextSize, baseNonce)
    }

    private fun buildChunkIv(baseNonce: ByteArray, chunkIndex: Int): ByteArray {
        return ByteBuffer.allocate(12).apply {
            put(baseNonce)
            putInt(chunkIndex)
        }.array()
    }

    private fun buildChunkAad(profileId: String, blobUuid: String, chunkIndex: Int, isLast: Boolean): ByteArray {
        return "$profileId|$blobUuid|$chunkIndex|${if (isLast) 1 else 0}".toByteArray(StandardCharsets.UTF_8)
    }

    private fun ByteArray.toHexString(): String = joinToString("") { "%02x".format(it) }
}
