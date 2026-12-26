package com.example.data.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.example.data.logging.LocalErrorLogger
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class BackupFileEntry(
    val documentId: String,
    val displayName: String,
    val lastModifiedMs: Long
)

/**
 * Writes timestamped Dhadak JSON backups into a user-picked SAF tree folder and
 * prunes older backups so only the newest [MAX_BACKUPS_TO_KEEP] remain.
 */
object SafBackupWriter {
    private const val TAG = "SafBackupWriter"
    const val MAX_BACKUPS_TO_KEEP = 5
    const val BACKUP_FILE_PREFIX = "dhadak_backup_"
    const val BACKUP_FILE_SUFFIX = ".json"

    fun buildBackupFileName(timestampMs: Long): String {
        val sdf = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "$BACKUP_FILE_PREFIX${sdf.format(Date(timestampMs))}$BACKUP_FILE_SUFFIX"
    }

    private val managedBackupRegex = Regex(
        """^${Regex.escape(BACKUP_FILE_PREFIX)}\d{8}_\d{6}(?: \(\d+\))?${Regex.escape(BACKUP_FILE_SUFFIX)}(?: \(\d+\))?$"""
    )

    fun isManagedBackupFile(displayName: String): Boolean =
        managedBackupRegex.matches(displayName)

    /**
     * Pure pruning selector: keeps the newest [maxKeep] managed backup files (by timestamp,
     * breaking ties by filename descending) and returns older entries for deletion.
     */
    fun selectBackupsToDelete(
        files: List<BackupFileEntry>,
        maxKeep: Int = MAX_BACKUPS_TO_KEEP
    ): List<BackupFileEntry> {
        val keep = maxKeep.coerceAtLeast(1)
        val sorted = files
            .filter { isManagedBackupFile(it.displayName) }
            .sortedWith(
                compareByDescending<BackupFileEntry> { it.lastModifiedMs }
                    .thenByDescending { it.displayName }
            )
        return if (sorted.size <= keep) emptyList() else sorted.drop(keep)
    }

    fun hasPersistedWritePermission(context: Context, treeUri: Uri): Boolean = runCatching {
        context.contentResolver.persistedUriPermissions.any { perm ->
            perm.uri == treeUri && perm.isReadPermission && perm.isWritePermission
        }
    }.getOrDefault(false)

    fun extractFolderLabel(treeUri: Uri): String = runCatching {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val afterColon = docId.substringAfter(':', docId)
        afterColon.trim('/').substringAfterLast('/').ifBlank { docId }
    }.getOrDefault("Selected folder")

    fun writeAndPrune(
        context: Context,
        treeUri: Uri,
        jsonContent: String,
        timestampMs: Long = System.currentTimeMillis(),
        maxKeep: Int = MAX_BACKUPS_TO_KEEP
    ): Result<String> {
        if (!hasPersistedWritePermission(context, treeUri)) {
            return Result.failure(
                SecurityException("Backup folder permission was revoked. Pick a folder again.")
            )
        }

        val resolver = context.contentResolver
        val treeDocId = runCatching { DocumentsContract.getTreeDocumentId(treeUri) }
            .getOrElse { return Result.failure(IllegalArgumentException("Invalid backup folder.")) }
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        val fileName = buildBackupFileName(timestampMs)

        val createdUri = runCatching {
            DocumentsContract.createDocument(resolver, parentDocUri, "application/json", fileName)
        }.getOrElse { err ->
            return Result.failure(err)
        } ?: return Result.failure(IllegalStateException("Could not create backup file in folder."))

        val writeResult = runCatching {
            val stream = resolver.openOutputStream(createdUri)
                ?: throw IllegalStateException("Could not open backup output stream.")
            stream.use { out ->
                out.write(jsonContent.toByteArray(Charsets.UTF_8))
                out.flush()
            }
        }
        if (writeResult.isFailure) {
            runCatching { DocumentsContract.deleteDocument(resolver, createdUri) }
            return Result.failure(writeResult.exceptionOrNull() ?: IllegalStateException("Write failed."))
        }

        // Best-effort pruning; never fail a completed backup because an old file could not be deleted.
        runCatching {
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            val entries = mutableListOf<BackupFileEntry>()
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val modIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: continue
                    val modified = if (cursor.isNull(modIdx)) 0L else cursor.getLong(modIdx)
                    entries += BackupFileEntry(docId, name, modified)
                }
            }
            val toDelete = selectBackupsToDelete(entries, maxKeep)
            for (old in toDelete) {
                val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, old.documentId)
                runCatching { DocumentsContract.deleteDocument(resolver, oldUri) }
                    .onFailure {
                        Log.w(TAG, "Failed to prune old backup ${old.displayName}", it)
                        LocalErrorLogger.warn(TAG, "Failed to prune old backup ${old.displayName}", it)
                    }
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to list backup folder for pruning", err)
            LocalErrorLogger.warn(TAG, "Failed to list backup folder for pruning", err)
        }

        return Result.success(fileName)
    }
}
