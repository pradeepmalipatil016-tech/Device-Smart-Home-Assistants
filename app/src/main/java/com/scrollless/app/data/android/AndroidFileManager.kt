package com.scrollless.app.data.android

import android.Manifest
import android.content.ClipData
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.scrollless.app.domain.android.AndroidActionResult
import com.scrollless.app.domain.android.AndroidActionStatus
import com.scrollless.app.domain.android.AndroidCommand
import com.scrollless.app.domain.android.FileAction
import com.scrollless.app.domain.android.FileType
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class IndexedFile(val uri: Uri, val name: String, val mimeType: String, val modifiedEpochSeconds: Long)

private data class FileQueryResult(val files: List<IndexedFile>, val permission: String? = null, val inaccessibleTrees: Int = 0)

class AndroidFileManager(
    private val context: Context,
    private val accessStore: AndroidFileAccessStore
) {
    suspend fun execute(command: AndroidCommand.FileOperation, confirmed: Boolean): AndroidActionResult = when (command.action) {
        FileAction.OPEN_DOWNLOADS -> requestDownloadsAccess(command)
        FileAction.SEARCH -> search(command)
        FileAction.OPEN_FILE -> openMatchingFile(command, confirmed)
    }

    private fun requestDownloadsAccess(command: AndroidCommand.FileOperation): AndroidActionResult {
        return AndroidActionResult(
            AndroidActionStatus.NEEDS_PERMISSION,
            "Select a folder to grant ScrollLess read-only file access.",
            command,
            mapOf("permission" to REQUEST_TREE, "folder" to "Downloads")
        )
    }

    private suspend fun search(command: AndroidCommand.FileOperation): AndroidActionResult {
        val result = queryIndexedFiles(command)
        if (result.permission != null && result.files.isEmpty()) {
            return permissionResult(command, result.permission)
        }
        val files = result.files.sortedByDescending { it.modifiedEpochSeconds }.take(MAX_RESULTS)
        val details = files.flatMapIndexed { index, file ->
            listOf(
                "file_${index}_label" to file.name,
                "file_${index}_uri" to file.uri.toString(),
                "file_${index}_mime" to file.mimeType,
                "file_${index}_modified" to file.modifiedEpochSeconds.toString()
            )
        }.toMap() + ("count" to files.size.toString())
        val message = when {
            files.isNotEmpty() -> "Found ${files.size} matching file(s)."
            result.inaccessibleTrees > 0 -> "No matching files were found. Some authorized folders are no longer accessible. Grant access again if needed."
            else -> "No matching files were found."
        }
        return AndroidActionResult(AndroidActionStatus.SUCCESS, message, command, details)
    }

    private suspend fun openMatchingFile(command: AndroidCommand.FileOperation, confirmed: Boolean): AndroidActionResult {
        val result = queryIndexedFiles(command)
        if (result.permission != null && result.files.isEmpty()) return permissionResult(command, result.permission)
        val files = result.files.sortedByDescending { it.modifiedEpochSeconds }.take(MAX_RESULTS)
        if (files.isEmpty()) {
            val message = if (result.inaccessibleTrees > 0) "No accessible matching files were found. Grant folder access again if needed." else "No matching files were found."
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, message, command)
        }
        if (command.selectedUri == null && files.size > 1) {
            return AndroidActionResult(
                AndroidActionStatus.NEEDS_FILE_SELECTION,
                "Multiple matching files were found. Select one to review before opening.",
                command,
                files.flatMapIndexed { index, file ->
                    listOf("file_${index}_label" to file.name, "file_${index}_uri" to file.uri.toString(), "file_${index}_mime" to file.mimeType)
                }.toMap()
            )
        }
        val selected = command.selectedUri?.let { uri -> files.firstOrNull { it.uri.toString() == uri } }
            ?: files.first()
        if (!confirmed) {
            return AndroidActionResult(
                AndroidActionStatus.NEEDS_CONFIRMATION,
                "Confirm opening ${selected.name} (${selected.mimeType}).",
                command.copy(selectedUri = selected.uri.toString()),
                mapOf("file_name" to selected.name, "file_uri" to selected.uri.toString(), "file_mime" to selected.mimeType)
            )
        }
        return openFile(selected, command)
    }

    private suspend fun openFile(file: IndexedFile, command: AndroidCommand.FileOperation): AndroidActionResult {
        val mimeType = resolveMimeType(file.uri, file.name, file.mimeType)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = file.uri
            type = mimeType
            clipData = ClipData.newRawUri(file.name, file.uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return AndroidActionResult(AndroidActionStatus.UNSUPPORTED, "No application can open ${file.name}.", command)
        }
        withContext(Dispatchers.Main.immediate) { context.startActivity(intent) }
        return AndroidActionResult(AndroidActionStatus.READY_FOR_USER, "${file.name} was opened.", command)
    }

    private suspend fun queryIndexedFiles(command: AndroidCommand.FileOperation): FileQueryResult = withContext(Dispatchers.IO) {
        val persistedTrees = accessStore.persistedReadTrees()
        val treeResult = queryPersistedTrees(persistedTrees, command)
        val mediaResult = queryMediaStore(command)
        FileQueryResult(
            files = (mediaResult.files + treeResult.files).distinctBy { it.uri.toString() },
            permission = mediaResult.permission,
            inaccessibleTrees = treeResult.inaccessibleTrees
        )
    }

    private fun queryMediaStore(command: AndroidCommand.FileOperation): FileQueryResult {
        val baseUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        } else {
            MediaStore.Files.getContentUri("external")
        }
        val selectionParts = mutableListOf<String>()
        val selectionArgs = mutableListOf<String>()
        command.query?.takeIf { it.isNotBlank() }?.let {
            selectionParts += "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? ESCAPE '\\'"
            selectionArgs += "%${escapeLike(it)}%"
        }
        if (command.recentOnly) {
            selectionParts += "${MediaStore.Files.FileColumns.DATE_MODIFIED} >= ?"
            selectionArgs += (System.currentTimeMillis() / 1000L - RECENT_WINDOW_SECONDS).toString()
        }
        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.DATE_MODIFIED
        )
        val files = mutableListOf<IndexedFile>()
        return try {
            context.contentResolver.query(
                baseUri,
                projection,
                selectionParts.takeIf { it.isNotEmpty() }?.joinToString(" AND "),
                selectionArgs.toTypedArray(),
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                val modifiedIndex = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DATE_MODIFIED)
                while (cursor.moveToNext() && files.size < MAX_RESULTS) {
                    val name = cursor.getString(nameIndex).orEmpty()
                    val mime = cursor.getString(mimeIndex).orEmpty().ifBlank { mimeFromName(name) }
                    val modified = cursor.getLong(modifiedIndex)
                    if (matchesFileQuery(name, mime, modified, command)) {
                        files += IndexedFile(ContentUris.withAppendedId(baseUri, cursor.getLong(idIndex)), name, mime, modified)
                    }
                }
            }
            FileQueryResult(files)
        } catch (_: SecurityException) {
            FileQueryResult(emptyList(), mediaPermissionFor(command))
        } catch (_: IllegalArgumentException) {
            FileQueryResult(emptyList())
        }
    }

    private fun queryPersistedTrees(trees: List<Uri>, command: AndroidCommand.FileOperation): FileQueryResult {
        val result = mutableListOf<IndexedFile>()
        var inaccessible = 0
        for (uri in trees) {
            try {
                val root = DocumentFile.fromTreeUri(context, uri)
                if (root == null || !root.canRead()) {
                    inaccessible++
                    continue
                }
                collectTreeFiles(root, command, depth = 0, result)
            } catch (_: SecurityException) {
                inaccessible++
            } catch (_: RuntimeException) {
                inaccessible++
            }
            if (result.size >= MAX_RESULTS) break
        }
        return FileQueryResult(result.take(MAX_RESULTS), inaccessibleTrees = inaccessible)
    }

    private fun collectTreeFiles(root: DocumentFile, command: AndroidCommand.FileOperation, depth: Int, result: MutableList<IndexedFile>) {
        if (depth > MAX_TREE_DEPTH || result.size >= MAX_RESULTS) return
        val children = try { root.listFiles() } catch (_: SecurityException) { return }
        for (file in children) {
            if (result.size >= MAX_RESULTS) return
            try {
                if (file.isDirectory) {
                    collectTreeFiles(file, command, depth + 1, result)
                } else {
                    val name = file.name ?: continue
                    val mime = file.type.orEmpty().ifBlank { mimeFromName(name) }
                    val modified = file.lastModified() / 1000L
                    if (matchesFileQuery(name, mime, modified, command)) result += IndexedFile(file.uri, name, mime, modified)
                }
            } catch (_: SecurityException) {
                // Skip an individual inaccessible child.
            } catch (_: RuntimeException) {
                // Providers may expose a stale or unsupported child; continue safely.
            }
        }
    }

    private fun resolveMimeType(uri: Uri, name: String, reported: String): String {
        val resolverType = runCatching { context.contentResolver.getType(uri) }.getOrNull()
        val extensionType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase(Locale.ROOT))
        return when {
            !resolverType.isNullOrBlank() && resolverType != OCTET_STREAM -> resolverType
            !extensionType.isNullOrBlank() -> extensionType
            reported.isNotBlank() -> reported
            else -> OCTET_STREAM
        }
    }

    private fun permissionResult(command: AndroidCommand.FileOperation, permission: String): AndroidActionResult = AndroidActionResult(
        AndroidActionStatus.NEEDS_PERMISSION,
        "Permission is required to search these files.",
        command,
        mapOf("permission" to permission)
    )

    private fun mediaPermissionFor(command: AndroidCommand.FileOperation): String? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        when (command.fileType) {
            FileType.IMAGE -> Manifest.permission.READ_MEDIA_IMAGES
            FileType.VIDEO -> Manifest.permission.READ_MEDIA_VIDEO
            FileType.AUDIO -> Manifest.permission.READ_MEDIA_AUDIO
            else -> null
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
        Manifest.permission.READ_EXTERNAL_STORAGE
    } else null

    private fun escapeLike(value: String): String = value.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")

    private companion object {
        const val MAX_RESULTS = 200
        const val MAX_TREE_DEPTH = 8
        const val RECENT_WINDOW_SECONDS = 30L * 24L * 60L * 60L
        const val REQUEST_TREE = "OPEN_DOCUMENT_TREE"
        const val OCTET_STREAM = "application/octet-stream"
    }
}

internal fun matchesFileQuery(name: String, mime: String, modified: Long, command: AndroidCommand.FileOperation, nowEpochSeconds: Long = System.currentTimeMillis() / 1000L): Boolean {
    val queryMatches = command.query.isNullOrBlank() || name.lowercase(Locale.ROOT).contains(command.query.lowercase(Locale.ROOT))
    val normalizedMime = mime.lowercase(Locale.ROOT)
    val typeMatches = command.fileType?.let { type ->
        type.extensions.any { name.lowercase(Locale.ROOT).endsWith(".$it") } ||
            type.mimeTypes.any { it == normalizedMime || (it.endsWith("/*") && normalizedMime.startsWith(it.removeSuffix("*"))) }
    } ?: true
    val recentMatches = !command.recentOnly || modified >= nowEpochSeconds - 30L * 24L * 60L * 60L
    return queryMatches && typeMatches && recentMatches
}

private fun mimeFromName(name: String): String = when (name.substringAfterLast('.', "").lowercase(Locale.ROOT)) {
    "pdf" -> "application/pdf"
    "doc" -> "application/msword"
    "docx" -> "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    "xls" -> "application/vnd.ms-excel"
    "xlsx" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    "ppt" -> "application/vnd.ms-powerpoint"
    "pptx" -> "application/vnd.openxmlformats-officedocument.presentationml.presentation"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "gif" -> "image/gif"
    "webp" -> "image/webp"
    "mp4" -> "video/mp4"
    "mkv" -> "video/x-matroska"
    "webm" -> "video/webm"
    "mp3" -> "audio/mpeg"
    "m4a" -> "audio/mp4"
    "wav" -> "audio/wav"
    "ogg" -> "audio/ogg"
    "txt", "java", "kt", "kts", "py", "js", "ts", "cpp", "c", "h" -> "text/plain"
    "zip" -> "application/zip"
    else -> "application/octet-stream"
}
