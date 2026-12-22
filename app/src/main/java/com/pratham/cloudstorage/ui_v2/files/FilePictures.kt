package com.pratham.cloudstorage.ui_v2.files

import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.DocumentsContract
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pratham.cloudstorage.FileThumbnails
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.ui_v2.components.graphite.GFileTypeIcon
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Marks a file's own picture, as opposed to the icon of its type, for tests. */
internal const val FILE_PICTURE = "file-picture"

/** The file's address inside the chosen folder; null while no folder is chosen. */
internal fun fileUri(folder: Uri?, document: NativeDocument): Uri? =
    folder?.let { runCatching { DocumentsContract.buildDocumentUriUsingTree(it, document.id) }.getOrNull() }

private val pictures = object : LruCache<String, ImageBitmap>(24 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}
/** Two at a time, waiting without holding a thread: rows scrolled past give up their place before they are drawn. */
@OptIn(ExperimentalCoroutinesApi::class)
private val drawing = Dispatchers.IO.limitedParallelism(2)

/** A small picture of the file, at most [pixels] on its longest side, once it is ready; null for files that have none. */
@Composable
internal fun rememberFilePicture(folder: Uri?, document: NativeDocument, pixels: Int): ImageBitmap? {
    if (!FileThumbnails.supports(fileTypeClassOf(false, document.mimeType, document.name))) return null
    val uri = remember(folder, document.id) { fileUri(folder, document) } ?: return null
    val context = LocalContext.current.applicationContext
    val key = "$uri|${document.modified}|${document.size}|$pixels"
    var picture by remember(key) { mutableStateOf(pictures.get(key)) }
    LaunchedEffect(key) {
        if (picture != null) return@LaunchedEffect
        delay(60) // A fast scroll passes many files; only the ones it stops at are drawn.
        picture = withContext(drawing) {
            FileThumbnails.jpeg(context, uri, document.name, document.mimeType, document.modified ?: 0, document.size ?: 0, pixels)
                ?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }
        }?.also { pictures.put(key, it) }
    }
    return picture
}

/** The tile at the start of a file's row: its own picture, else the tile for its type. Decorative; the name says the rest. */
@Composable
internal fun FilePictureTile(folder: Uri?, document: NativeDocument) {
    val picture = rememberFilePicture(folder, document, 160)
    if (picture == null) GFileTypeIcon(fileTypeClassOf(false, document.mimeType, document.name))
    else {
        val shape = RoundedCornerShape(5.dp)
        Image(picture, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.testTag(FILE_PICTURE).size(42.dp).clip(shape).border(GraphiteStroke.Emphasis, GraphiteTheme.colors.outline, shape))
    }
}
