package com.pratham.cloudstorage.desktop.drives

import java.util.Locale

/** What a file is, from its name: the same list on every computer, where the systems' own lists differ. */
object FileTypes {
    fun of(name: String): String? = name.substringAfterLast('.', "").takeIf { it.isNotEmpty() }?.let(::ofExtension)
    fun ofExtension(extension: String): String? = TYPES[extension.lowercase(Locale.ROOT)]

    private val TYPES = """
        jpg image/jpeg|jpeg image/jpeg|png image/png|gif image/gif|webp image/webp|bmp image/bmp|svg image/svg+xml|heic image/heic|heif image/heif|avif image/avif|tif image/tiff|tiff image/tiff|ico image/x-icon|dng image/x-adobe-dng
        mp4 video/mp4|m4v video/x-m4v|mov video/quicktime|mkv video/x-matroska|webm video/webm|avi video/x-msvideo|3gp video/3gpp|mpg video/mpeg|mpeg video/mpeg|mts video/mp2t|wmv video/x-ms-wmv
        mp3 audio/mpeg|m4a audio/mp4|aac audio/aac|wav audio/x-wav|flac audio/flac|ogg audio/ogg|opus audio/ogg|mid audio/midi|wma audio/x-ms-wma
        txt text/plain|log text/plain|md text/markdown|csv text/csv|html text/html|htm text/html|css text/css|js text/javascript|xml text/xml|json application/json
        pdf application/pdf|rtf application/rtf|epub application/epub+zip|doc application/msword|xls application/vnd.ms-excel|ppt application/vnd.ms-powerpoint
        docx application/vnd.openxmlformats-officedocument.wordprocessingml.document|xlsx application/vnd.openxmlformats-officedocument.spreadsheetml.sheet|pptx application/vnd.openxmlformats-officedocument.presentationml.presentation
        odt application/vnd.oasis.opendocument.text|ods application/vnd.oasis.opendocument.spreadsheet|odp application/vnd.oasis.opendocument.presentation
        zip application/zip|rar application/vnd.rar|7z application/x-7z-compressed|tar application/x-tar|gz application/gzip|apk application/vnd.android.package-archive|dmg application/x-apple-diskimage|iso application/x-iso9660-image
    """.trim().split('|', '\n').map { it.trim() }.associate { it.substringBefore(' ') to it.substringAfter(' ') }
}
