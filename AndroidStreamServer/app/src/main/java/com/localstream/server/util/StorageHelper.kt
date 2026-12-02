package com.localstream.server.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import com.localstream.server.model.MediaFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.util.Locale

object StorageHelper {

    private const val MAX_FILES = 20_000

    /**
     * Persists URI permissions so the app can continue accessing the folder across restarts.
     */
    fun takePersistablePermissions(context: Context, uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    private class Found(val path: String, val name: String, val type: String?, val size: Long, val uri: Uri)

    /**
     * Lists the files in the chosen folder and its subfolders, sorted by path. Each folder is
     * read with one query; asking about files one at a time takes minutes on large folders.
     */
    suspend fun scanFolder(context: Context, treeUri: Uri): List<MediaFile> = withContext(Dispatchers.IO) {
        val found = mutableListOf<Found>()
        val folders = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(treeUri) to ""))
        val visited = mutableSetOf<String>()
        val columns = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_SIZE
        )

        while (folders.isNotEmpty() && found.size < MAX_FILES) {
            ensureActive()
            val (folderId, folderPath) = folders.removeFirst()
            if (!visited.add(folderId)) continue
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, folderId)
            context.contentResolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && found.size < MAX_FILES) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: "Unknown"
                    val type = cursor.getString(2)
                    val size = cursor.getLong(3)
                    val path = "$folderPath/$name"
                    if (type == Document.MIME_TYPE_DIR) {
                        folders.add(id to path)
                    } else if (size > 0) {
                        found.add(Found(path, name, type, size, DocumentsContract.buildDocumentUriUsingTree(treeUri, id)))
                    }
                }
            }
        }

        found.sortedBy { it.path.lowercase(Locale.ROOT) }.mapIndexed { index, file ->
            MediaFile(
                id = (index + 1).toString(),
                name = file.name,
                mimeType = resolveMimeType(file.name, file.type),
                size = file.size,
                uri = file.uri
            )
        }
    }

    /**
     * Resolves accurate MIME type for a file, supporting MP4, WebM, MKV, MP3, etc.
     */
    private fun resolveMimeType(fileName: String, docType: String?): String {
        if (!docType.isNullOrBlank() && docType != "application/octet-stream") {
            return docType
        }
        val extension = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: when (extension) {
            "mp4", "m4v" -> "video/mp4"
            "webm" -> "video/webm"
            "mkv" -> "video/x-matroska"
            "avi" -> "video/x-msvideo"
            "mov" -> "video/quicktime"
            "flv" -> "video/x-flv"
            "ts" -> "video/mp2t"
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg", "oga" -> "audio/ogg"
            "flac" -> "audio/flac"
            "aac" -> "audio/aac"
            "m4a" -> "audio/mp4"
            else -> "application/octet-stream"
        }
    }
}
