package io.github.sudantha1.nexus.core.download

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.URLUtil
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import io.github.sudantha1.nexus.R
import io.github.sudantha1.nexus.core.model.DownloadStatus
import io.github.sudantha1.nexus.core.model.DownloadTask
import io.github.sudantha1.nexus.core.security.AtomicFileStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Built-in pause/resume HTTP download manager with Scoped Storage (MediaStore.Downloads on API 29+,
 * Environment.DIRECTORY_DOWNLOADS fallback on API 24-28) and AtomicFileStore queue persistence.
 */
class NexusDownloadManager(
    private val appContext: Context,
    private val scope: CoroutineScope,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val queueFile = File(appContext.filesDir, "downloads_queue.json")
    private val stagingDir = File(appContext.filesDir, "downloads").apply { mkdirs() }

    private val _tasks = MutableStateFlow<List<DownloadTask>>(emptyList())
    val tasks: StateFlow<List<DownloadTask>> = _tasks.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()

    init {
        ensureNotificationChannel()
        scope.launch(Dispatchers.IO) {
            val saved = AtomicFileStore.readTextOrNull(queueFile)
            val parsed = saved?.let {
                runCatching { json.decodeFromString<List<DownloadTask>>(it) }.getOrNull()
            }.orEmpty()
            // Any task that was RUNNING before process exit is transitioned cleanly to PAUSED
            val normalized = parsed.map { task ->
                if (task.status == DownloadStatus.RUNNING || task.status == DownloadStatus.QUEUED) {
                    task.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
                } else {
                    task
                }
            }
            _tasks.value = normalized
        }
    }

    fun enqueueDownload(
        url: String,
        userAgent: String = "",
        contentDisposition: String = "",
        mimeType: String = "",
        contentLength: Long = -1L,
        referer: String = "",
    ): DownloadTask {
        val guessedName = sanitizeFileName(
            URLUtil.guessFileName(url, contentDisposition.ifBlank { null }, mimeType.ifBlank { null }),
        )
        val id = UUID.randomUUID().toString()
        val tempFile = File(stagingDir, "${id}_$guessedName")
        val cookies = runCatching { CookieManager.getInstance().getCookie(url).orEmpty() }.getOrDefault("")

        val task = DownloadTask(
            id = id,
            url = url,
            fileName = guessedName,
            mimeType = mimeType.ifBlank { "application/octet-stream" },
            totalBytes = contentLength,
            downloadedBytes = 0L,
            status = DownloadStatus.QUEUED,
            tempFilePath = tempFile.absolutePath,
            userAgent = userAgent,
            referer = referer,
            cookies = cookies,
            createdAtEpochMs = System.currentTimeMillis(),
        )

        _tasks.value = listOf(task) + _tasks.value
        persistQueueAsync()
        startWorker(task.id)
        return task
    }

    fun pauseDownload(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        updateTask(taskId) {
            if (it.status == DownloadStatus.RUNNING || it.status == DownloadStatus.QUEUED) {
                it.copy(status = DownloadStatus.PAUSED, speedBytesPerSec = 0L)
            } else {
                it
            }
        }
        persistQueueAsync()
    }

    fun resumeDownload(taskId: String) {
        val current = _tasks.value.firstOrNull { it.id == taskId } ?: return
        if (current.status == DownloadStatus.COMPLETED || activeJobs.containsKey(taskId)) return
        updateTask(taskId) {
            it.copy(status = DownloadStatus.QUEUED, errorMessage = null, speedBytesPerSec = 0L)
        }
        persistQueueAsync()
        startWorker(taskId)
    }

    fun cancelAndRemoveDownload(taskId: String) {
        activeJobs.remove(taskId)?.cancel()
        val target = _tasks.value.firstOrNull { it.id == taskId }
        _tasks.value = _tasks.value.filterNot { it.id == taskId }
        if (target != null && target.tempFilePath.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                runCatching { File(target.tempFilePath).delete() }
            }
        }
        persistQueueAsync()
    }

    fun clearCompleted() {
        _tasks.value = _tasks.value.filterNot {
            it.status == DownloadStatus.COMPLETED || it.status == DownloadStatus.CANCELED
        }
        persistQueueAsync()
    }

    fun buildOpenCompletedIntent(task: DownloadTask): Intent? {
        val uriString = task.publishedUri ?: return null
        val uri = runCatching {
            if (uriString.startsWith("content://")) {
                Uri.parse(uriString)
            } else {
                FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    File(uriString),
                )
            }
        }.getOrNull() ?: return null

        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, task.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun startWorker(taskId: String) {
        if (activeJobs.containsKey(taskId)) return
        val job = scope.launch(Dispatchers.IO) {
            var connection: HttpURLConnection? = null
            try {
                val snapshot = _tasks.value.firstOrNull { it.id == taskId } ?: return@launch
                val tempFile = File(snapshot.tempFilePath)
                tempFile.parentFile?.mkdirs()

                var existingBytes = if (tempFile.exists()) tempFile.length() else 0L
                connection = (URL(snapshot.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                    if (snapshot.userAgent.isNotBlank()) {
                        setRequestProperty("User-Agent", snapshot.userAgent)
                    }
                    if (snapshot.referer.isNotBlank()) {
                        setRequestProperty("Referer", snapshot.referer)
                    }
                    if (snapshot.cookies.isNotBlank()) {
                        setRequestProperty("Cookie", snapshot.cookies)
                    }
                    if (existingBytes > 0L) {
                        setRequestProperty("Range", "bytes=$existingBytes-")
                    }
                }

                val code = connection.responseCode
                val isPartial = code == HttpURLConnection.HTTP_PARTIAL
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code")
                }

                // If server ignored Range and returned 200 OK from byte 0, restart file cleanly
                if (existingBytes > 0L && !isPartial) {
                    existingBytes = 0L
                    if (tempFile.exists()) tempFile.delete()
                }

                val acceptRanges = connection.getHeaderField("Accept-Ranges")
                    ?.contains("bytes", ignoreCase = true) == true || isPartial
                val contentLenHeader = connection.contentLengthLong
                val totalLength = when {
                    isPartial && contentLenHeader > 0L -> existingBytes + contentLenHeader
                    contentLenHeader > 0L -> contentLenHeader
                    else -> snapshot.totalBytes
                }

                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.RUNNING,
                        totalBytes = totalLength,
                        downloadedBytes = existingBytes,
                        supportsRange = acceptRanges,
                        errorMessage = null,
                    )
                }

                RandomAccessFile(tempFile, "rw").use { raf ->
                    raf.seek(existingBytes)
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(32 * 1024)
                        var currentDownloaded = existingBytes
                        var windowBytes = 0L
                        var lastTickMs = System.currentTimeMillis()

                        while (isActive) {
                            val read = input.read(buffer)
                            if (read == -1) break
                            raf.write(buffer, 0, read)
                            currentDownloaded += read
                            windowBytes += read

                            val now = System.currentTimeMillis()
                            val elapsed = now - lastTickMs
                            if (elapsed >= 400L) {
                                val speed = (windowBytes * 1000L) / elapsed.coerceAtLeast(1L)
                                windowBytes = 0L
                                lastTickMs = now
                                updateTask(taskId) {
                                    it.copy(
                                        downloadedBytes = currentDownloaded,
                                        speedBytesPerSec = speed,
                                    )
                                }
                            }
                        }
                        raf.fd.sync()
                    }
                }

                if (!isActive) return@launch

                val finalTask = _tasks.value.firstOrNull { it.id == taskId } ?: return@launch
                val publishedLocation = publishToScopedDownloads(tempFile, finalTask.fileName, finalTask.mimeType)
                if (tempFile.exists() && publishedLocation.startsWith("content://")) {
                    tempFile.delete()
                }

                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.COMPLETED,
                        downloadedBytes = if (it.totalBytes > 0) it.totalBytes else it.downloadedBytes,
                        speedBytesPerSec = 0L,
                        publishedUri = publishedLocation,
                    )
                }
                persistQueueAsync()
                postCompletionNotification(finalTask.fileName)
            } catch (_: CancellationException) {
                // Handled by pause/cancel caller
            } catch (e: Exception) {
                updateTask(taskId) {
                    it.copy(
                        status = DownloadStatus.FAILED,
                        speedBytesPerSec = 0L,
                        errorMessage = e.message ?: "Network error",
                    )
                }
                persistQueueAsync()
            } finally {
                connection?.disconnect()
                activeJobs.remove(taskId)
            }
        }
        activeJobs[taskId] = job
    }

    private fun publishToScopedDownloads(
        sourceFile: File,
        fileName: String,
        mimeType: String,
    ): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val resolver = appContext.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, mimeType.ifBlank { "application/octet-stream" })
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/Nexus")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val collection = MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val itemUri = resolver.insert(collection, values)
            if (itemUri != null) {
                resolver.openOutputStream(itemUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out, 32 * 1024)
                    }
                    out.flush()
                }
                val doneValues = ContentValues().apply {
                    put(MediaStore.Downloads.IS_PENDING, 0)
                }
                resolver.update(itemUri, doneValues, null, null)
                return itemUri.toString()
            }
        }

        // Fallback for API 24-28 (or if MediaStore insert returned null)
        val hasLegacyPerm = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED

        val targetDir = if (hasLegacyPerm) {
            @Suppress("DEPRECATION")
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS), "Nexus")
        } else {
            appContext.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: stagingDir
        }
        targetDir.mkdirs()

        val destFile = uniqueDestinationFile(targetDir, fileName)
        if (sourceFile.canonicalPath != destFile.canonicalPath) {
            FileInputStream(sourceFile).use { input ->
                FileOutputStream(destFile).use { fos ->
                    input.copyTo(fos, 32 * 1024)
                    fos.flush()
                    fos.fd.sync()
                }
            }
            sourceFile.delete()
        }
        return destFile.absolutePath
    }

    private fun uniqueDestinationFile(dir: File, fileName: String): File {
        var candidate = File(dir, fileName)
        if (!candidate.exists()) return candidate
        val base = fileName.substringBeforeLast('.', fileName)
        val ext = fileName.substringAfterLast('.', "")
        var index = 1
        while (candidate.exists()) {
            val nextName = if (ext.isNotEmpty()) "$base ($index).$ext" else "$base ($index)"
            candidate = File(dir, nextName)
            index++
        }
        return candidate
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw
            .replace(Regex("[\\\\/:*?\"<>|\\u0000-\\u001F]"), "_")
            .trim()
            .trimStart('.')
        return cleaned.ifBlank { "download_${System.currentTimeMillis()}.bin" }.take(140)
    }

    private fun updateTask(taskId: String, transform: (DownloadTask) -> DownloadTask) {
        _tasks.value = _tasks.value.map { if (it.id == taskId) transform(it) else it }
    }

    private fun persistQueueAsync() {
        val snapshot = _tasks.value
        scope.launch {
            withContext(Dispatchers.IO) {
                runCatching {
                    AtomicFileStore.writeTextAtomically(queueFile, json.encodeToString(snapshot))
                }
            }
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (nm.getNotificationChannel(DOWNLOAD_CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    DOWNLOAD_CHANNEL_ID,
                    appContext.getString(R.string.download_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = appContext.getString(R.string.download_channel_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }
    }

    private fun postCompletionNotification(fileName: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val nm = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notification = NotificationCompat.Builder(appContext, DOWNLOAD_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_download_notification)
            .setContentTitle("Download complete")
            .setContentText(fileName)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() and 0x7FFF).toInt() + 5000, notification)
    }

    companion object {
        const val DOWNLOAD_CHANNEL_ID = "nexus_downloads"
    }
}
