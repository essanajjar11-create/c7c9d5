package com.c7c9d5.engine

import java.io.File
import java.io.InputStream
import java.io.RandomAccessFile
import java.security.MessageDigest

/**
 * Computes fast partial fingerprints (`<size>:<sha256(first64KB + last64KB)>`) for instant
 * multi-destination deduplication, and full uncompressed SHA-256 digests for transfer verification.
 * Strictly read-only: opens all source files in `"r"` mode.
 */
class FastFingerprintEngine {

    fun computeFastFingerprint(file: File): String {
        val size = file.length()
        val md = MessageDigest.getInstance("SHA-256")
        md.update(size.toString().toByteArray(Charsets.UTF_8))

        RandomAccessFile(file, "r").use { raf ->
            val buf = ByteArray(SAMPLE_WINDOW_BYTES)
            if (size <= SAMPLE_WINDOW_BYTES * 2L) {
                var remaining = size
                while (remaining > 0) {
                    val read = raf.read(buf, 0, minOf(buf.size.toLong(), remaining).toInt())
                    if (read <= 0) break
                    md.update(buf, 0, read)
                    remaining -= read
                }
            } else {
                // First 64KB
                readFully(raf, buf, SAMPLE_WINDOW_BYTES)
                md.update(buf, 0, SAMPLE_WINDOW_BYTES)
                // Last 64KB
                raf.seek(size - SAMPLE_WINDOW_BYTES)
                readFully(raf, buf, SAMPLE_WINDOW_BYTES)
                md.update(buf, 0, SAMPLE_WINDOW_BYTES)
            }
        }
        return "$size:${md.digest().toHex()}"
    }

    fun computeFullSha256(file: File): String {
        file.inputStream().buffered(HASH_BUFFER_BYTES).use { input ->
            return computeFullSha256(input)
        }
    }

    fun computeFullSha256(input: InputStream): String {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(HASH_BUFFER_BYTES)
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            md.update(buf, 0, read)
        }
        return md.digest().toHex()
    }

    fun sha256Bytes(bytes: ByteArray): String {
        val md = MessageDigest.getInstance("SHA-256")
        return md.digest(bytes).toHex()
    }

    private fun readFully(raf: RandomAccessFile, buf: ByteArray, length: Int) {
        var offset = 0
        while (offset < length) {
            val read = raf.read(buf, offset, length - offset)
            if (read <= 0) break
            offset += read
        }
    }

    companion object {
        const val SAMPLE_WINDOW_BYTES = 64 * 1024
        private const val HASH_BUFFER_BYTES = 128 * 1024

        fun ByteArray.toHex(): String = joinToString(separator = "") { "%02x".format(it) }
    }
}
