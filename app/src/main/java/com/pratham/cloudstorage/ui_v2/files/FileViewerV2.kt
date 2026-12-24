package com.pratham.cloudstorage.ui_v2.files

import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.ui_v2.components.ProblemText
import com.pratham.cloudstorage.ui_v2.components.ReportProblemLink
import android.content.Context
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.widget.VideoView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.pratham.cloudstorage.FileThumbnails
import com.pratham.cloudstorage.FilesPlace
import com.pratham.cloudstorage.OtherCloudProblem
import com.pratham.cloudstorage.TooLargeToShow
import com.pratham.cloudstorage.about
import com.pratham.cloudstorage.NativeDocument
import com.pratham.cloudstorage.NativeFileEntry
import com.pratham.cloudstorage.transferBytes
import com.pratham.cloudstorage.ui_v2.components.graphite.GButton
import com.pratham.cloudstorage.ui_v2.components.graphite.GButtonStyle
import com.pratham.cloudstorage.ui_v2.components.graphite.GEmptyState
import com.pratham.cloudstorage.ui_v2.components.graphite.GIconButton
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.screens.friendlyDay
import com.pratham.cloudstorage.ui_v2.theme.EnablitTypographyV2
import com.pratham.cloudstorage.ui_v2.theme.FileTypeClass
import com.pratham.cloudstorage.ui_v2.theme.GraphiteStroke
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import com.pratham.cloudstorage.ui_v2.theme.fileTypeClassOf
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal enum class PreviewKind { IMAGE, VIDEO, AUDIO, PDF, TEXT }

private val TEXT_ENDINGS = setOf("txt", "md", "csv", "log", "json", "xml", "yml", "yaml", "ini", "conf", "srt")

/** How the app can show this file itself; null when it needs another app (Word, zip and so on). */
internal fun previewKind(document: NativeDocument): PreviewKind? = when (fileTypeClassOf(document.directory, document.mimeType, document.name)) {
    FileTypeClass.IMAGE -> PreviewKind.IMAGE
    FileTypeClass.VIDEO -> PreviewKind.VIDEO
    FileTypeClass.AUDIO -> PreviewKind.AUDIO
    FileTypeClass.PDF -> PreviewKind.PDF
    FileTypeClass.CODE -> PreviewKind.TEXT
    FileTypeClass.DOCUMENT -> PreviewKind.TEXT.takeIf {
        document.mimeType.startsWith("text/") && !document.mimeType.startsWith("text/rtf") || document.name.substringAfterLast('.', "").lowercase() in TEXT_ENDINGS
    }
    else -> null
}

/**
 * Looks at files without leaving Enablit: photos, videos, songs, PDFs and text, one per page. Swipe or use the arrows for
 * the next one. This phone's files are read straight from the drive, another device's as [FilesPlace] fetches them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun FileViewerV2(
    files: List<NativeFileEntry>,
    first: Int,
    place: FilesPlace?,
    onShowing: (NativeFileEntry) -> Unit,
    onOpenElsewhere: (NativeFileEntry) -> Unit,
    onClose: () -> Unit,
    /** Keeps a copy on this phone; only for another device's files. */
    onSave: ((NativeFileEntry) -> Unit)? = null,
) {
    if (files.isEmpty()) return
    val c = GraphiteTheme.colors
    val pager = rememberPagerState(initialPage = first.coerceIn(files.indices)) { files.size }
    val scope = rememberCoroutineScope()
    var zoomed by remember { mutableStateOf(false) }
    val entry = files[pager.currentPage.coerceIn(files.indices)]
    LaunchedEffect(pager.currentPage) { zoomed = false; onShowing(entry) }
    BackHandler(onBack = onClose)

    Column(
        // Takes every touch, so nothing behind it can be pressed.
        Modifier.fillMaxSize().background(c.bg).clickable(remember { MutableInteractionSource() }, indication = null) {}
            .statusBarsPadding().navigationBarsPadding().semantics { paneTitle = "Looking at ${entry.document.name}" }
    ) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            GIconButton(Lucide.ArrowLeft, "Close", onClose)
            Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                Text(entry.document.name, style = EnablitTypographyV2.titleMedium, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() })
                Text((place?.device?.let { "On $it · " } ?: "") + "${transferBytes(entry.document.size ?: 0)} · ${friendlyDay(entry.document.modified)}", style = EnablitTypographyV2.bodySmall, color = c.text2, maxLines = 1)
            }
            GIconButton(Lucide.ExternalLink, "Open in another app", { onOpenElsewhere(entry) })
        }
        Box(Modifier.fillMaxWidth().background(c.outline).padding(top = GraphiteStroke.Emphasis))
        HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = !zoomed, key = { files[it].path.relative }) { index ->
            val shown = files[index]
            val active = pager.settledPage == index
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val kind = previewKind(shown.document)
                // What another app could do with a file on this phone, a copy on this phone can do for one elsewhere.
                val otherwise = Otherwise(place?.device) { if (place?.device != null && onSave != null) onSave(shown) else onOpenElsewhere(shown) }
                if (place == null || kind == null) CantShow(kind, null, otherwise)
                else when (kind) {
                    PreviewKind.IMAGE -> ImagePage(place, shown.document, active, onZoomed = { if (active) zoomed = it }, otherwise)
                    PreviewKind.VIDEO, PreviewKind.AUDIO -> MediaPage(place, shown.document, kind == PreviewKind.AUDIO, active, otherwise)
                    PreviewKind.PDF -> PdfPage(place, shown.document, otherwise)
                    PreviewKind.TEXT -> TextPage(place, shown.document, otherwise)
                }
            }
        }
        if (onSave != null) {
            Box(Modifier.fillMaxWidth().background(c.outline).padding(top = GraphiteStroke.Emphasis))
            GButton("Save to this phone", { onSave(entry) }, style = GButtonStyle.Primary, icon = Lucide.Download, fullWidth = true, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp))
        }
        if (files.size > 1) {
            Box(Modifier.fillMaxWidth().background(c.outline).padding(top = GraphiteStroke.Emphasis))
            Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                GIconButton(Lucide.ChevronLeft, "Previous file", { scope.launch { pager.animateScrollToPage(pager.currentPage - 1) } }, enabled = pager.currentPage > 0)
                Text("${pager.currentPage + 1} of ${files.size}", style = EnablitTypographyV2.labelLarge, color = c.text)
                GIconButton(Lucide.ChevronRight, "Next file", { scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } }, enabled = pager.currentPage < files.lastIndex)
            }
        }
    }
}

/** What reading a file gave; null while it is being read. */
private sealed interface Loaded<out T> {
    data class Ready<T>(val value: T) : Loaded<T>
    data class Failed(val error: Throwable) : Loaded<Nothing>
}

/** What to offer when a file can't be shown: another app here, or saving it first when it is on [device]. */
private class Otherwise(val device: String?, val act: () -> Unit)

@Composable
private fun <T : Any> rememberLoaded(place: FilesPlace, document: NativeDocument, read: suspend (Context) -> T?): Loaded<T>? {
    val context = LocalContext.current.applicationContext
    return produceState<Loaded<T>?>(null, place.key, document.id, document.modified, document.size) {
        value = withContext(Dispatchers.IO) {
            try { read(context)?.let { Loaded.Ready(it) } ?: Loaded.Failed(java.io.IOException("Nothing to show")) }
            catch (cancelled: CancellationException) { throw cancelled }
            // A drive pulled out, a damaged file, a picture too large for this phone: all end in the same plain message.
            catch (error: Exception) { DebugEventLogger.failure("VIEWER_READ", error); Loaded.Failed(error) }
            catch (error: OutOfMemoryError) { DebugEventLogger.failure("VIEWER_READ", error); Loaded.Failed(error) }
        }
    }.value
}

@Composable
private fun Working() = CircularProgressIndicator(Modifier.size(32.dp).semantics { contentDescription = "Opening" }, color = GraphiteTheme.colors.text)

@Composable
private fun CantShow(kind: PreviewKind?, error: Throwable?, otherwise: Otherwise) = Column(horizontalAlignment = Alignment.CenterHorizontally) {
    val far = otherwise.device?.let { (error as? OtherCloudProblem)?.about(it) }
    val large = error is TooLargeToShow
    GEmptyState(
        icon = Lucide.File,
        title = far?.title ?: if (large) "Too large to show from here" else "Can't show this one here",
        message = far?.why ?: when {
            large -> "Save it to this phone, then open it."
            otherwise.device != null -> "The file may be damaged, or of a kind this phone can't show. Save it to this phone to try another app."
            else -> "The file may be damaged, or your drive isn't answering. Another app may still open it."
        },
        actionLabel = if (otherwise.device != null) "Save to this phone" else "Open in another app",
        onAction = otherwise.act
    )
    if (!large) ReportProblemLink(AppProblem("Can't show this file", "VIEWER ${kind ?: "NO_FILE"}${far?.let { " ${it.code}" } ?: ""}"))
}

@Composable
private fun ImagePage(place: FilesPlace, document: NativeDocument, active: Boolean, onZoomed: (Boolean) -> Unit, otherwise: Otherwise) {
    when (val loaded = rememberLoaded(place, document) { FileThumbnails.image(it, place.file(it, document), MAX_IMAGE_PIXELS)?.asImageBitmap() }) {
        null -> Working()
        is Loaded.Failed -> CantShow(PreviewKind.IMAGE, loaded.error, otherwise)
        is Loaded.Ready -> BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            var scale by remember { mutableFloatStateOf(1f) }
            var offset by remember { mutableStateOf(Offset.Zero) }
            fun move(to: Float, by: Offset) {
                scale = to.coerceIn(1f, MAX_ZOOM)
                val x = width * (scale - 1) / 2
                val y = height * (scale - 1) / 2
                offset = Offset((offset.x + by.x).coerceIn(-x, x), (offset.y + by.y).coerceIn(-y, y))
                onZoomed(scale > 1.01f)
            }
            LaunchedEffect(active) { if (!active) { scale = 1f; offset = Offset.Zero } }
            Image(
                loaded.value, contentDescription = "Picture: ${document.name}", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) { detectTapGestures(onDoubleTap = { if (scale > 1.01f) move(1f, Offset.Zero) else move(2.5f, Offset(width / 2 - it.x, height / 2 - it.y) * 1.5f) }) }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            do {
                                val event = awaitPointerEvent()
                                // One finger on a picture that isn't enlarged belongs to the pager: it swipes to the next file.
                                if (scale > 1.01f || event.changes.count { it.pressed } > 1) {
                                    move(scale * event.calculateZoom(), event.calculatePan())
                                    event.changes.forEach { if (it.positionChanged()) it.consume() }
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
            )
        }
    }
}

private fun clock(ms: Int): String { val s = ms / 1000; return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60) }

@Composable
private fun MediaPage(place: FilesPlace, document: NativeDocument, audio: Boolean, active: Boolean, otherwise: Otherwise) {
    val c = GraphiteTheme.colors
    val (uri, headers) = remember(place.key, document.id) { place.media(document) }
    var failed by remember(uri) { mutableStateOf(false) }
    if (failed) { CantShow(if (audio) PreviewKind.AUDIO else PreviewKind.VIDEO, null, otherwise); return }
    val cover = rememberFilePicture(place, document, 640)
    var view by remember(uri) { mutableStateOf<VideoView?>(null) }
    var length by remember(uri) { mutableIntStateOf(0) }
    var position by remember(uri) { mutableIntStateOf(0) }
    var playing by remember(uri) { mutableStateOf(false) }
    var started by remember(uri) { mutableStateOf(false) }
    // Only the page in view plays, and only its file is opened.
    LaunchedEffect(active) { if (!active) { view?.pause(); playing = false } }
    LaunchedEffect(playing, view) { while (playing) { view?.let { position = it.currentPosition; if (!it.isPlaying && started && position >= length - 500) playing = false }; delay(250) } }
    DisposableEffect(uri) { onDispose { view?.stopPlayback() } }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            if (active || started) AndroidView(
                factory = { context ->
                    VideoView(context).apply {
                        setOnPreparedListener { length = duration.coerceAtLeast(0) }
                        setOnCompletionListener { playing = false; position = 0; seekTo(0) }
                        setOnErrorListener { _, what, extra -> DebugEventLogger.log("VIEWER_PLAY what=$what extra=$extra"); failed = true; true }
                        setVideoURI(uri, headers)
                        view = this
                    }
                },
                // A song has nothing to look at, but its player still needs a place on screen.
                modifier = if (audio) Modifier.size(1.dp) else Modifier.fillMaxWidth()
            )
            if (audio || !started) {
                if (cover != null) Image(cover, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize().padding(if (audio) 32.dp else 0.dp))
                else com.pratham.cloudstorage.ui_v2.components.graphite.GFileTypeIcon(if (audio) FileTypeClass.AUDIO else FileTypeClass.VIDEO, size = 96.dp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GIconButton(if (playing) Lucide.Pause else Lucide.Play, if (playing) "Pause" else "Play", {
                view?.let { if (playing) it.pause() else { started = true; it.start() }; playing = !playing }
            }, outlined = true, enabled = view != null)
            Text(clock(position), style = EnablitTypographyV2.bodySmall, color = c.text)
            Slider(
                value = position.toFloat().coerceIn(0f, length.toFloat().coerceAtLeast(1f)),
                onValueChange = { position = it.toInt(); view?.seekTo(position) },
                valueRange = 0f..length.toFloat().coerceAtLeast(1f),
                enabled = length > 0,
                colors = SliderDefaults.colors(thumbColor = c.outline, activeTrackColor = c.primary, inactiveTrackColor = c.surface3),
                modifier = Modifier.weight(1f).semantics { contentDescription = "Position in ${document.name}" }
            )
            Text(clock(length), style = EnablitTypographyV2.bodySmall, color = c.text)
        }
    }
}

/** One open PDF. Android draws one page at a time, and closing it during a page would crash, so both take turns. */
private class PdfFile(context: Context, uri: Uri) {
    private val file = context.contentResolver.openFileDescriptor(uri, "r") ?: throw java.io.IOException("Not readable")
    private val pdf = try { PdfRenderer(file) } catch (problem: Exception) { file.close(); throw problem }
    private var open = true
    val pages = pdf.pageCount
    /** Height by width of the first page, for the space a page takes before it is drawn. */
    val shape: Float = if (pages == 0) 1f else pdf.openPage(0).use { it.width.toFloat() / it.height.coerceAtLeast(1) }
    @Synchronized fun draw(index: Int, pixels: Int): Bitmap? = if (!open) null else pdf.openPage(index).use { FileThumbnails.page(it, pixels) }
    @Synchronized fun close() { if (open) { open = false; pdf.close(); file.close() } }
}

@Composable
private fun PdfPage(place: FilesPlace, document: NativeDocument, otherwise: Otherwise) {
    val c = GraphiteTheme.colors
    val loaded = rememberLoaded(place, document) { PdfFile(it, place.file(it, document)) }
    DisposableEffect(loaded) { onDispose { (loaded as? Loaded.Ready)?.value?.close() } }
    when (loaded) {
        null -> Working()
        is Loaded.Failed -> CantShow(PreviewKind.PDF, loaded.error, otherwise)
        is Loaded.Ready -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val pdf = loaded.value
            val pixels = (constraints.maxWidth / minOf(pdf.shape, 1f)).toInt().coerceIn(200, MAX_IMAGE_PIXELS)
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(pdf.pages) { index ->
                    var failed by remember(pdf, index) { mutableStateOf(false) }
                    val page by produceState<Bitmap?>(null, pdf, index) {
                        value = withContext(Dispatchers.IO) {
                            try { pdf.draw(index, pixels) }
                            catch (error: Exception) { DebugEventLogger.failure("VIEWER_PAGE", error); failed = true; null }
                            catch (error: OutOfMemoryError) { DebugEventLogger.failure("VIEWER_PAGE", error); failed = true; null }
                        }
                    }
                    val frame = Modifier.fillMaxWidth().border(GraphiteStroke.Emphasis, c.outline)
                    page?.let { Image(it.asImageBitmap(), "Page ${index + 1} of ${pdf.pages}", frame, contentScale = ContentScale.FillWidth) }
                        ?: Box(frame.aspectRatio(pdf.shape.coerceIn(0.2f, 5f)).background(c.surface), contentAlignment = Alignment.Center) {
                            if (failed) ProblemText("Page ${index + 1} can't be shown here.", AppProblem("Can't show a page", "VIEWER PDF_PAGE")) else Working()
                        }
                }
            }
        }
    }
}

@Composable
private fun TextPage(place: FilesPlace, document: NativeDocument, otherwise: Otherwise) {
    val c = GraphiteTheme.colors
    val loaded = rememberLoaded(place, document) { String(place.beginning(it, document, MAX_TEXT_BYTES), Charsets.UTF_8).removePrefix("\uFEFF").lines() }
    when (loaded) {
        null -> Working()
        is Loaded.Failed -> CantShow(PreviewKind.TEXT, loaded.error, otherwise)
        is Loaded.Ready -> SelectionContainer {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp)) {
                items(loaded.value) { Text(it, style = EnablitTypographyV2.bodyMedium.copy(fontFamily = FontFamily.Monospace), color = c.text) }
                if ((document.size ?: 0) > MAX_TEXT_BYTES) item {
                    Text("Only the beginning is shown. Open it in another app to read the rest.", Modifier.padding(top = 16.dp), style = EnablitTypographyV2.bodySmall, color = c.text2)
                }
            }
        }
    }
}

private const val MAX_ZOOM = 6f
/** Sharp when enlarged, yet at most about 25 MB in memory. */
private const val MAX_IMAGE_PIXELS = 2560
private const val MAX_TEXT_BYTES = 256 * 1024
