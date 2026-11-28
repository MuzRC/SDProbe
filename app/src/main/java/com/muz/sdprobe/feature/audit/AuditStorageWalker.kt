package com.muz.sdprobe.feature.audit

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.system.Os
import android.system.OsConstants
import com.muz.sdprobe.core.storage.SdCardInfo
import com.muz.sdprobe.core.storage.SdFileAccessor
import java.io.File

data class WalkResult(
    val accessMode: String,
    val files: List<AuditedFile>,
    val folderCount: Int,
    val cancelled: Boolean
)

/**
 * Pengimbas fail hibrid berkelajuan tinggi untuk Tab 3 Audit:
 * - Direct I/O (All Files Access) dengan perlindungan symlink (Os.lstat).
 * - SAF pantas menggunakan kursor DocumentsContract (elak IPC N+1 DocumentFile).
 */
object AuditStorageWalker {

    fun walkCard(
        context: Context,
        card: SdCardInfo,
        isCancelled: () -> Boolean,
        onProgress: (filesFound: Int, foldersFound: Int) -> Unit
    ): Result<WalkResult> {
        // 1. Utamakan Direct I/O jika All Files Access dibenarkan & direktori boleh dibaca
        if (card.hasAllFilesAccess && !card.mountPath.isNullOrBlank()) {
            val root = File(card.mountPath)
            if (root.exists() && root.isDirectory && root.canRead()) {
                val direct = walkDirect(root, isCancelled, onProgress)
                if (direct.files.isNotEmpty() || direct.folderCount > 0 || card.safTreeUri == null) {
                    return Result.success(direct)
                }
            }
        }

        // 2. Sandaran rasmi SAF menggunakan kursor pukal DocumentsContract
        val safUri = card.safTreeUri
        if (safUri != null) {
            val safResult = walkSafFast(context, safUri, isCancelled, onProgress)
            return Result.success(safResult)
        }

        return Result.failure(
            IllegalStateException(
                "Tiada akses baca ke kad SD. Sila beri izin SAF atau All Files Access di Tab Info dahulu."
            )
        )
    }

    fun deleteFile(context: Context, file: AuditedFile): Boolean {
        if (!file.directPath.isNullOrBlank()) {
            val f = File(file.directPath)
            if (!f.exists()) return true
            if (f.delete()) return true
        }
        val uri = file.safUri
        if (uri != null) {
            return try {
                DocumentsContract.deleteDocument(context.contentResolver, uri)
            } catch (_: Throwable) {
                false
            }
        }
        return false
    }

    private fun walkDirect(
        rootDir: File,
        isCancelled: () -> Boolean,
        onProgress: (Int, Int) -> Unit
    ): WalkResult {
        val collected = ArrayList<AuditedFile>(512)
        val stack = ArrayDeque<Pair<File, String>>()
        stack.addLast(rootDir to "")

        var foldersVisited = 0
        var lastTick = System.currentTimeMillis()

        while (stack.isNotEmpty()) {
            if (isCancelled()) {
                return WalkResult("Direct I/O (All Files)", collected, foldersVisited, true)
            }

            val (dir, relFolder) = stack.removeLast()
            val children = try {
                dir.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue

            for (child in children) {
                if (isCancelled()) {
                    return WalkResult("Direct I/O (All Files)", collected, foldersVisited, true)
                }

                val name = child.name
                if (name == SdFileAccessor.TEST_FOLDER_NAME) continue
                if (isSymlink(child)) continue

                val relPath = if (relFolder.isEmpty()) name else "$relFolder/$name"
                if (child.isDirectory) {
                    foldersVisited++
                    stack.addLast(child to relPath)
                } else if (child.isFile) {
                    collected.add(
                        AuditedFile(
                            id = child.absolutePath,
                            name = name,
                            relativePath = relPath,
                            parentFolder = relFolder.ifEmpty { "/" },
                            extension = extractExtension(name),
                            sizeBytes = child.length().coerceAtLeast(0L),
                            lastModified = child.lastModified(),
                            directPath = child.absolutePath,
                            safUri = null
                        )
                    )
                }

                val now = System.currentTimeMillis()
                if (now - lastTick >= 200L) {
                    lastTick = now
                    onProgress(collected.size, foldersVisited)
                }
            }
        }

        onProgress(collected.size, foldersVisited)
        return WalkResult("Direct I/O (All Files)", collected, foldersVisited, false)
    }

    private fun walkSafFast(
        context: Context,
        treeUri: Uri,
        isCancelled: () -> Boolean,
        onProgress: (Int, Int) -> Unit
    ): WalkResult {
        val resolver = context.contentResolver
        val rootDocId = try {
            DocumentsContract.getTreeDocumentId(treeUri)
        } catch (_: Throwable) {
            return WalkResult("SAF (Kursor Pantas)", emptyList(), 0, false)
        }

        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )

        val collected = ArrayList<AuditedFile>(512)
        val stack = ArrayDeque<Pair<String, String>>()
        stack.addLast(rootDocId to "")

        var foldersVisited = 0
        var lastTick = System.currentTimeMillis()

        while (stack.isNotEmpty()) {
            if (isCancelled()) {
                return WalkResult("SAF (Kursor Pantas)", collected, foldersVisited, true)
            }

            val (parentDocId, relFolder) = stack.removeLast()
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)

            try {
                resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                    val idxId = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                    val idxName = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                    val idxMime = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                    val idxSize = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                    val idxMod = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)

                    while (cursor.moveToNext()) {
                        if (isCancelled()) {
                            return WalkResult("SAF (Kursor Pantas)", collected, foldersVisited, true)
                        }

                        val docId = if (idxId >= 0) cursor.getString(idxId) else continue
                        val name = if (idxName >= 0) cursor.getString(idxName).orEmpty() else ""
                        if (name.isBlank() || name == SdFileAccessor.TEST_FOLDER_NAME) continue

                        val mime = if (idxMime >= 0) cursor.getString(idxMime).orEmpty() else ""
                        val relPath = if (relFolder.isEmpty()) name else "$relFolder/$name"

                        if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                            foldersVisited++
                            stack.addLast(docId to relPath)
                        } else {
                            val size = if (idxSize >= 0 && !cursor.isNull(idxSize)) {
                                cursor.getLong(idxSize).coerceAtLeast(0L)
                            } else {
                                0L
                            }
                            val mod = if (idxMod >= 0 && !cursor.isNull(idxMod)) {
                                cursor.getLong(idxMod)
                            } else {
                                0L
                            }
                            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            collected.add(
                                AuditedFile(
                                    id = docUri.toString(),
                                    name = name,
                                    relativePath = relPath,
                                    parentFolder = relFolder.ifEmpty { "/" },
                                    extension = extractExtension(name),
                                    sizeBytes = size,
                                    lastModified = mod,
                                    directPath = null,
                                    safUri = docUri
                                )
                            )
                        }

                        val now = System.currentTimeMillis()
                        if (now - lastTick >= 200L) {
                            lastTick = now
                            onProgress(collected.size, foldersVisited)
                        }
                    }
                }
            } catch (_: Throwable) {
                // Langkau folder sistem yang disekat akses
            }
        }

        onProgress(collected.size, foldersVisited)
        return WalkResult("SAF (Kursor Pantas)", collected, foldersVisited, false)
    }

    private fun isSymlink(file: File): Boolean {
        return try {
            val st = Os.lstat(file.absolutePath)
            OsConstants.S_ISLNK(st.st_mode)
        } catch (_: Throwable) {
            false
        }
    }

    private fun extractExtension(name: String): String {
        val dot = name.lastIndexOf('.')
        if (dot <= 0 || dot >= name.length - 1) return ""
        return name.substring(dot + 1).lowercase()
    }
}
