package com.pratham.cloudstorage.ui_v2.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/** Restrained file-type classes from the Graphite spec. Used only for small icon tints, never row backgrounds. */
enum class FileTypeClass { FOLDER, PDF, IMAGE, VIDEO, AUDIO, ARCHIVE, DOCUMENT, CODE, OTHER }

private val ARCHIVE_EXT = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "apk", "aab", "jar")
private val DOCUMENT_EXT = setOf("doc", "docx", "odt", "rtf", "txt", "md", "pages", "xls", "xlsx", "ods", "csv", "ppt", "pptx", "odp", "key", "numbers", "epub")
private val CODE_EXT = setOf(
    "kt", "kts", "java", "js", "mjs", "cjs", "ts", "tsx", "jsx", "py", "rb", "go", "rs", "c", "h", "cc", "cpp", "hpp",
    "cs", "swift", "m", "php", "sh", "zsh", "bash", "json", "yaml", "yml", "toml", "xml", "html", "htm", "css", "scss",
    "sql", "gradle", "ini", "conf"
)
private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "heif", "bmp", "svg", "tif", "tiff", "avif", "dng", "raw")
private val VIDEO_EXT = setOf("mp4", "mov", "mkv", "webm", "avi", "m4v", "3gp", "wmv")
private val AUDIO_EXT = setOf("mp3", "m4a", "aac", "wav", "flac", "ogg", "opus", "amr", "wma")

fun fileTypeClassOf(isDirectory: Boolean, mimeType: String?, name: String): FileTypeClass {
    if (isDirectory) return FileTypeClass.FOLDER
    val mime = mimeType?.lowercase().orEmpty()
    val ext = name.substringAfterLast('.', "").lowercase()
    return when {
        mime == "application/pdf" || ext == "pdf" -> FileTypeClass.PDF
        mime.startsWith("image/") || ext in IMAGE_EXT -> FileTypeClass.IMAGE
        mime.startsWith("video/") || ext in VIDEO_EXT -> FileTypeClass.VIDEO
        mime.startsWith("audio/") || ext in AUDIO_EXT -> FileTypeClass.AUDIO
        ext in ARCHIVE_EXT || mime.contains("zip") || mime.contains("compressed") || mime.contains("x-tar") -> FileTypeClass.ARCHIVE
        ext in CODE_EXT -> FileTypeClass.CODE
        ext in DOCUMENT_EXT || mime.startsWith("text/") || mime.contains("document") || mime.contains("spreadsheet") ||
            mime.contains("presentation") -> FileTypeClass.DOCUMENT
        else -> FileTypeClass.OTHER
    }
}

fun GraphiteColors.fileTypeColor(type: FileTypeClass): Color = when (type) {
    FileTypeClass.FOLDER -> ftFolder
    FileTypeClass.PDF -> ftPdf
    FileTypeClass.IMAGE -> ftImage
    FileTypeClass.VIDEO -> ftVideo
    FileTypeClass.AUDIO -> ftAudio
    FileTypeClass.ARCHIVE -> ftArchive
    FileTypeClass.DOCUMENT -> ftDocument
    FileTypeClass.CODE -> ftCode
    FileTypeClass.OTHER -> text2
}

/** The pastel behind a file-type icon (same map as the web console's fileType.ts). */
fun GraphiteColors.fileTypeTintBg(type: FileTypeClass): Color = when (type) {
    FileTypeClass.FOLDER, FileTypeClass.ARCHIVE, FileTypeClass.DOCUMENT -> tintMustard
    FileTypeClass.PDF -> tintRed
    FileTypeClass.IMAGE, FileTypeClass.CODE -> tintBlue
    FileTypeClass.VIDEO -> tintViolet
    FileTypeClass.AUDIO -> tintGreen
    FileTypeClass.OTHER -> surface2
}

@Composable
@ReadOnlyComposable
fun fileTypeTint(isDirectory: Boolean, mimeType: String?, name: String): Color =
    GraphiteTheme.colors.fileTypeColor(fileTypeClassOf(isDirectory, mimeType, name))
