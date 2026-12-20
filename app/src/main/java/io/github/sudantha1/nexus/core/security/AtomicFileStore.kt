package io.github.sudantha1.nexus.core.security

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets

/**
 * Crash-safe atomic file writer using temp-file write + fsync + atomic rename.
 * Guarantees target files are never truncated or partially written on crash or power loss.
 */
object AtomicFileStore {

    private val lockRegistry = HashMap<String, Any>()

    private fun lockFor(file: File): Any = synchronized(lockRegistry) {
        lockRegistry.getOrPut(file.canonicalPath) { Any() }
    }

    @Throws(IOException::class)
    fun writeBytesAtomically(targetFile: File, data: ByteArray) {
        synchronized(lockFor(targetFile)) {
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs() && !parent.exists()) {
                throw IOException("Unable to create parent directory: ${parent.absolutePath}")
            }

            val tempFile = File(
                parent ?: File("."),
                ".${targetFile.name}.${System.nanoTime()}.tmp",
            )
            val backupFile = File(
                parent ?: File("."),
                ".${targetFile.name}.bak",
            )

            try {
                FileOutputStream(tempFile).use { fos ->
                    fos.write(data)
                    fos.flush()
                    // Force kernel page cache flush to physical storage before rename
                    fos.fd.sync()
                }

                if (tempFile.length() != data.size.toLong()) {
                    throw IOException("Atomic write size verification failed for ${targetFile.name}")
                }

                // Attempt direct atomic POSIX rename first
                if (!tempFile.renameTo(targetFile)) {
                    // Fallback two-phase swap if filesystem rejects replacing an existing target
                    if (targetFile.exists()) {
                        if (backupFile.exists()) {
                            backupFile.delete()
                        }
                        if (!targetFile.renameTo(backupFile)) {
                            throw IOException("Failed to stage existing file backup for ${targetFile.name}")
                        }
                    }
                    if (!tempFile.renameTo(targetFile)) {
                        // Roll back backup if final rename failed
                        if (backupFile.exists()) {
                            backupFile.renameTo(targetFile)
                        }
                        throw IOException("Atomic rename failed for ${targetFile.name}")
                    }
                    if (backupFile.exists()) {
                        backupFile.delete()
                    }
                }
            } finally {
                if (tempFile.exists()) {
                    tempFile.delete()
                }
            }
        }
    }

    @Throws(IOException::class)
    fun writeTextAtomically(targetFile: File, text: String) {
        writeBytesAtomically(targetFile, text.toByteArray(StandardCharsets.UTF_8))
    }

    fun readTextOrNull(targetFile: File): String? {
        synchronized(lockFor(targetFile)) {
            if (!targetFile.exists() || !targetFile.isFile) return null
            return runCatching {
                targetFile.readBytes().toString(StandardCharsets.UTF_8)
            }.getOrNull()
        }
    }

    fun readBytesOrNull(targetFile: File): ByteArray? {
        synchronized(lockFor(targetFile)) {
            if (!targetFile.exists() || !targetFile.isFile) return null
            return runCatching { targetFile.readBytes() }.getOrNull()
        }
    }
}
