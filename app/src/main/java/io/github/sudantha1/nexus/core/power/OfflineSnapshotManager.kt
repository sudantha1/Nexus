package io.github.sudantha1.nexus.core.power

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.sudantha1.nexus.core.model.OfflineSnapshot
import java.io.File
import java.util.UUID

/**
 * Manages offline MHTML page snapshots saved via WebView.saveWebArchive.
 */
object OfflineSnapshotManager {

    fun snapshotsDir(context: Context): File =
        File(context.filesDir, "snapshots").apply { mkdirs() }

    fun prepareSnapshotTargetFile(context: Context, pageTitle: String): File {
        val safeSlug = pageTitle
            .replace(Regex("[^\\p{L}\\p{N}_-]+"), "_")
            .trim('_')
            .take(48)
            .ifBlank { "page" }
        val fileName = "${safeSlug}_${System.currentTimeMillis()}.mht"
        return File(snapshotsDir(context), fileName)
    }

    fun buildSnapshotRecord(
        title: String,
        sourceUrl: String,
        savedFilePath: String,
    ): OfflineSnapshot? {
        val file = File(savedFilePath)
        if (!file.exists() || file.length() <= 0L) return null
        return OfflineSnapshot(
            id = UUID.randomUUID().toString(),
            title = title.ifBlank { sourceUrl },
            sourceUrl = sourceUrl,
            filePath = file.absolutePath,
            sizeBytes = file.length(),
            savedAtEpochMs = System.currentTimeMillis(),
        )
    }

    fun toWebViewFileUrl(snapshot: OfflineSnapshot): String =
        "file://${snapshot.filePath}"

    fun buildShareSnapshotIntent(context: Context, snapshot: OfflineSnapshot): Intent? {
        val file = File(snapshot.filePath)
        if (!file.exists()) return null
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        return Intent.createChooser(
            Intent(Intent.ACTION_SEND).apply {
                type = "multipart/related"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, snapshot.title)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            "Share offline snapshot",
        )
    }
}
