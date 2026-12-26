package com.pratham.cloudstorage

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.call
import io.ktor.server.response.header
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Downloads: one file (with ranges), a folder or several items as a zip. Mounted under /api after [nodeAuthorization]. */
fun Route.nodeDownloadRoutes(host: NodeHost) = with(host) {
    get("/download") {
        val path = call.request.queryParameters["path"]
        val fileName = call.request.queryParameters["file"] ?: return@get call.respond(HttpStatusCode.BadRequest, "Missing file")
        val targetPath = runCatching { CanonicalStoragePath.parse(path.orEmpty()).child(fileName).relative }.getOrNull()
            ?: return@get call.respond(HttpStatusCode.BadRequest, mapOf("error" to "INVALID_PATH"))
        if (!call.isPathAllowedForUser(targetPath)) return@get call.respond(HttpStatusCode.Forbidden, mapOf("error" to "PATH_NOT_ALLOWED"))

        val root = storage.root()
        val targetDir = resolveSafePath(root, path)
        val targetFile = targetDir?.child(fileName)

        if (targetFile != null && targetFile.canRead() && !targetFile.isDirectory) {
            val mimeType = targetFile.mimeType ?: "application/octet-stream"
            val fileLength = targetFile.size

            val rangeHeader = call.request.headers[HttpHeaders.Range]
            if (rangeHeader != null && rangeHeader.startsWith("bytes=")) {
                val rangeTrimmed = rangeHeader.removePrefix("bytes=")
                val parts = rangeTrimmed.split("-")
                val start = parts.getOrNull(0)?.toLongOrNull() ?: 0L
                val endStr = parts.getOrNull(1)
                val end = if (!endStr.isNullOrEmpty()) endStr.toLong() else (fileLength - 1)
                val contentLength = end - start + 1

                call.response.header(HttpHeaders.ContentRange, "bytes $start-$end/$fileLength")
                call.response.header(HttpHeaders.AcceptRanges, "bytes")

                call.respondTrackedDownload(
                    contentType = ContentType.parse(mimeType),
                    status = HttpStatusCode.PartialContent,
                    contentLength = contentLength
                ) {
                    (targetFile.input() ?: throw IOException("Download source unavailable")).use { input ->
                        call.requireCurrentStorage(targetPath)
                        if (start > 0) input.skip(start)
                        AuthorizedStorageIo.copy(input, this, targetPath, call.allowedStorage(), contentLength)
                    }
                }
            } else {
                call.response.header(HttpHeaders.AcceptRanges, "bytes")
                call.respondTrackedDownload(
                    contentType = ContentType.parse(mimeType),
                    status = HttpStatusCode.OK,
                    contentLength = fileLength
                ) {
                    (targetFile.input() ?: throw IOException("Download source unavailable")).use { input ->
                        AuthorizedStorageIo.copy(input, this, targetPath, call.allowedStorage())
                    }
                }
                // Fix 2: Emit activity for download
                activity.emit("download", fileName, call.getActorName(), authorizationPaths = listOf(targetPath))
                AuditLogger.done(AuditAction.FILE_DOWNLOAD, targetPath, call.getActorName(), fileLength)
            }
        } else {
            call.respond(HttpStatusCode.NotFound, "File not found or unreadable")
        }
    }

    get("/download-folder") {
        try {
            val rawPath = call.request.queryParameters["path"]
            val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"

            if (path.contains("..")) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "invalid_path"))
                return@get
            }

            val root = storage.root()
                ?: run {
                    call.respond(HttpStatusCode.ServiceUnavailable, mapOf("error" to "storage_unavailable"))
                    return@get
                }

            val folderDoc = resolveFilePath(root, path)
                ?: run {
                    call.respond(HttpStatusCode.NotFound, mapOf("error" to "folder_not_found", "path" to path))
                    return@get
                }

            if (!folderDoc.isDirectory) {
                call.respond(HttpStatusCode.BadRequest, mapOf("error" to "path_is_not_directory"))
                return@get
            }

            val top = withContext(Dispatchers.IO) { folderDoc.children() }
            call.response.header(HttpHeaders.ContentDisposition, ContentDispositionHeader.value("${folderDoc.name ?: "download"}.zip"))

            call.respondTrackedDownload(
                contentType = ContentType.parse("application/zip"),
                status = HttpStatusCode.OK,
                file = FilePart.of(call.storagePrincipal().session.tokenHash, CanonicalStoragePath.parse(path).relative)
            ) {
                // Finished only when everything is in it: closing it after a failure would give a short zip a valid ending.
                val zip = ZipOutputStream(this)
                call.writeScopedZip(zip, folderDoc, path, top = top)
                zip.finish()
            }
            AuditLogger.done(AuditAction.FILE_DOWNLOAD, path, call.getActorName())
        } catch (e: Exception) {
            if (e is StorageNotAnsweringException) throw e
            NodeLog.e("DownloadFolder", "Error creating ZIP", e)
            call.respond(HttpStatusCode.InternalServerError, mapOf("error" to "${e::class.simpleName}: ${e.message}"))
        }
    }

    get("/download_folder") {
        val rawPath = call.request.queryParameters["path"]
        val path = rawPath?.takeIf { it.isNotBlank() } ?: "/"
        val folderName = call.request.queryParameters["folder"] ?: return@get call.respond(HttpStatusCode.BadRequest)

        // Path traversal sanitization
        if (folderName.contains("..") || folderName.contains("/") || folderName.contains("\\")) {
            return@get call.respond(HttpStatusCode.BadRequest, "Invalid folder name")
        }

        val root = storage.root()
        val targetDir = resolveSafePath(root, path)
        val targetFolder = targetDir?.child(folderName)

        if (targetFolder != null && targetFolder.isDirectory) {
            val folderPath = CanonicalStoragePath.parse(path).child(folderName).relative
            val top = withContext(Dispatchers.IO) { targetFolder.children() }
            // Exact folder name (spaces/Unicode) with an ASCII fallback for old clients
            call.response.header(HttpHeaders.ContentDisposition, ContentDispositionHeader.value("$folderName.zip"))

            call.respondTrackedDownload(contentType = ContentType.parse("application/zip"), status = HttpStatusCode.OK) {
                val zipOut = ZipOutputStream(this)
                call.writeScopedZip(zipOut, targetFolder, folderPath, top = top)
                zipOut.finish()
            }
            AuditLogger.done(AuditAction.FILE_DOWNLOAD, folderPath, call.getActorName())
        } else {
            call.respond(HttpStatusCode.NotFound, mapOf("error" to "Folder not found"))
        }
    }

    get("/download_bulk") {
        val itemsJsonStr = call.request.queryParameters["items"] ?: return@get call.respond(HttpStatusCode.BadRequest)
        val items = JsonBody.parseItems(itemsJsonStr)

        val root = storage.root() ?: return@get call.respond(HttpStatusCode.NotFound)

        val sent = mutableListOf<String>()
        call.respondTrackedDownload(contentType = ContentType.parse("application/zip"), status = HttpStatusCode.OK) {
            val zipOut = ZipOutputStream(this)

            for (item in items) {
                val path = item.optString("path", "")
                val name = item.optString("name", "")
                val targetDir = resolveSafePath(root, path) ?: continue
                val targetFile = targetDir.child(name) ?: continue

                val fullPath = CanonicalStoragePath.parse(path).child(name).relative
                call.requireCurrentStorage(fullPath)

                if (targetFile.isDirectory) {
                    // Writes the folder's own entry too; adding it here as well made the zip fail as a duplicate.
                    call.writeScopedZip(zipOut, targetFile, CanonicalStoragePath.parse(path).child(name).relative, targetFile.name ?: "folder")
                } else {
                    zipOut.putNextEntry(ZipEntry(targetFile.name))
                    targetFile.input()?.use { AuthorizedStorageIo.copy(it, zipOut, fullPath, call.allowedStorage()) }
                    zipOut.closeEntry()
                }
                sent += fullPath
            }
            zipOut.finish()
        }
        val actor = call.getActorName()
        sent.forEach { AuditLogger.done(AuditAction.FILE_DOWNLOAD, it, actor) }
    }
}
