package com.pratham.cloudstorage.desktop.app

import androidx.compose.foundation.Image
import androidx.compose.foundation.VerticalScrollbar
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollbarAdapter
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.pratham.cloudstorage.AppProblem
import com.pratham.cloudstorage.DebugEventLogger
import com.pratham.cloudstorage.ui_v2.icons.Lucide
import com.pratham.cloudstorage.ui_v2.theme.GraphiteTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Looks at photos, films, PDFs and texts without leaving Enablit. The arrows, also those on the keyboard, go on to the next one; Escape closes it. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Viewer(ask: Ask.Show, view: View, acts: Acts) {
    val c = GraphiteTheme.colors
    var at by remember { mutableStateOf(ask.at) }; var again by remember { mutableStateOf(0) }
    val file = ask.files[at]; val device = ask.device
    fun go(by: Int) { (at + by).takeIf { it in ask.files.indices }?.let { at = it } }
    Popup(Alignment.TopStart, onDismissRequest = { acts.ask(null) }, properties = PopupProperties(focusable = true, dismissOnClickOutside = false, clippingEnabled = false), onPreviewKeyEvent = { false }, onKeyEvent = { event ->
        val by = when (event.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
        if (by != 0 && event.type == KeyEventType.KeyDown) go(by)
        by != 0
    }) {
        Column(Modifier.fillMaxSize().background(c.bg).stopsClicks()) {
            Row(Modifier.fillMaxWidth().background(c.surface).padding(20.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                FileTile(file.name, false)
                TwoLines(file.name, listOfNotNull(if (device != null) "On ${device.name}" else null, Words.size(file.size), file.changedAt.takeIf { it > 0 }?.let { Words.day(it) }).joinToString(" · "), 18f)
                if (ask.files.size > 1) Say("${at + 1} of ${ask.files.size}", 15f)
                if (device == null) Btn("Open in your usual program", { acts.openFile(file) }, icon = Lucide.ExternalLink)
                else if (device.may("DOWNLOAD") && file.path !in view.far.saved) Btn("Save to this computer", { acts.save(device, file) }, icon = Lucide.Download)
                IconBtn(Lucide.X, "Close", { acts.ask(null) })
            }
            Box(Modifier.fillMaxWidth().height(Line).background(c.outline))
            Box(Modifier.weight(1f).fillMaxWidth()) {
                key(file.path, again) {
                    val shown by produceState<Shown?>(null) { value = acts.look(file, device) }
                    shown.let { now -> when (now) {
                        null -> Box(Modifier.align(Alignment.Center)) { AMoment() }
                        is Shown.Photo -> Photo(now.picture, file.name)
                        is Shown.Pages -> { DisposableEffect(now) { onDispose { now.pdf.close() } }; Pages(now.pdf, acts) }
                        is Shown.Text -> Lines(now)
                        is Shown.Film -> Film(now.player, file, acts, { again++ })
                        is Shown.Not -> Column(Modifier.align(Alignment.Center).padding(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
                            Tile(Lucide.TriangleAlert, c.tintRed, 64.dp); Head("This can’t be shown here", 24f, weight = FontWeight.Bold, align = TextAlign.Center); Say(now.why, 16f, Modifier.widthIn(max = 460.dp), align = TextAlign.Center)
                            Btn("Try again", { again++ }); ReportLink(acts, now.problem)
                        }
                    } }
                }
                if (at > 0) IconBtn(Lucide.ArrowLeft, "The one before", { go(-1) }, Modifier.align(Alignment.CenterStart).padding(14.dp))
                if (at < ask.files.lastIndex) IconBtn(Lucide.ArrowRight, "The next one", { go(1) }, Modifier.align(Alignment.CenterEnd).padding(14.dp))
            }
        }
    }
}

/** The wheel or a double click brings it closer; then it can be moved around. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun Photo(picture: ImageBitmap, name: String) = BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
    val wide = constraints.maxWidth.toFloat(); val high = constraints.maxHeight.toFloat()
    var near by remember { mutableStateOf(1f) }; var moved by remember { mutableStateOf(Offset.Zero) }
    fun put(closer: Float, to: Offset) {
        near = closer.coerceIn(1f, 8f)
        val x = wide * (near - 1) / 2; val y = high * (near - 1) / 2
        moved = Offset(to.x.coerceIn(-x, x), to.y.coerceIn(-y, y))
    }
    Image(picture, name, Modifier.fillMaxSize()
        .onPointerEvent(PointerEventType.Scroll) { event -> val by = event.changes.first().scrollDelta.y; if (by != 0f) put(near * (if (by < 0) 1.15f else 1 / 1.15f), moved) }
        .pointerInput(Unit) { detectTapGestures(onDoubleTap = { put(if (near > 1f) 1f else 2.5f, Offset.Zero) }) }
        .pointerInput(Unit) { detectDragGestures { change, by -> change.consume(); put(near, moved + by) } }
        .padding(16.dp).graphicsLayer { scaleX = near; scaleY = near; translationX = moved.x; translationY = moved.y },
        contentScale = ContentScale.Inside, filterQuality = FilterQuality.Medium)
}

@Composable
private fun BoxScope.Pages(pdf: PdfPages, acts: Acts) {
    val c = GraphiteTheme.colors; val state = rememberLazyListState()
    LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(72.dp, 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        items(pdf.count) { index ->
            var failed by remember { mutableStateOf(false) }
            val page by produceState<ImageBitmap?>(null, pdf, index) {
                value = try { withContext(Dispatchers.IO) { pdf.page(index, 1_600) } } catch (stopped: CancellationException) { throw stopped }
                    catch (failure: Exception) { DebugEventLogger.failure("PDF_PAGE", failure); failed = true; null }
            }
            Box(Modifier.widthIn(max = 860.dp).fillMaxWidth().then(if (page == null) Modifier.aspectRatio(pdf.shape) else Modifier).background(c.surface).border(outlined()), Alignment.Center) {
                page?.let { Image(it, "Page ${index + 1} of ${pdf.count}", Modifier.fillMaxWidth(), contentScale = ContentScale.FillWidth, filterQuality = FilterQuality.Medium) }
                if (page == null && !failed) AMoment()
                if (failed) Column(horizontalAlignment = Alignment.CenterHorizontally) { Say("Page ${index + 1} can’t be shown here.", 16f); ReportLink(acts, AppProblem("A page can't be shown", "PDF_PAGE", screen = "files")) }
            }
        }
    }
    VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
}

@Composable
private fun BoxScope.Lines(text: Shown.Text) {
    val c = GraphiteTheme.colors; val state = rememberLazyListState()
    SelectionContainer { LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(72.dp, 20.dp)) {
        if (text.words) item { Say("Only what is written in it. Your usual program shows how it really looks.", 14.5f, Modifier.padding(bottom = 16.dp)) }
        items(text.lines) { Say(it.ifEmpty { " " }, 15.5f, color = c.text) }
        if (text.cut) item { Say("This is only the beginning. Your usual program shows the rest.", 14.5f, Modifier.padding(top = 16.dp)) }
    } }
    VerticalScrollbar(rememberScrollbarAdapter(state), Modifier.align(Alignment.CenterEnd).fillMaxHeight())
}

/** A film or a song. It starts at once, as in every player; the button or a click on the picture stops it. */
@Composable
private fun BoxScope.Film(player: Player, file: CloudFile, acts: Acts, again: () -> Unit) {
    val c = GraphiteTheme.colors; val scope = rememberCoroutineScope(); val seconds = player.facts.seconds
    var going by remember { mutableStateOf<Double?>(null) }
    // Its programs and the loudspeakers take a moment to start, which the window must not wait for.
    fun away(act: () -> Unit) { scope.launch(Dispatchers.IO) { act() } }
    fun toggle() = away { if (player.playing) player.pause() else player.play() }
    LaunchedEffect(player) { withContext(Dispatchers.IO) { player.play() } }
    DisposableEffect(player) { onDispose { player.close() } }
    if (player.broken) {
        Column(Modifier.align(Alignment.Center).padding(40.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally) {
            Tile(Lucide.TriangleAlert, c.tintRed, 64.dp); Head("This stopped playing", 24f, weight = FontWeight.Bold, align = TextAlign.Center)
            Say("The file may be damaged, or its drive was unplugged.", 16f, Modifier.widthIn(max = 460.dp), align = TextAlign.Center)
            Btn("Try again", again); ReportLink(acts, AppProblem("A film or song stopped playing", "PLAYER_BROKEN", screen = "files"))
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxWidth().pointerInput(player) { detectTapGestures { toggle() } }, Alignment.Center) {
            val picture = player.picture
            if (!player.facts.picture) FileTile(file.name, false, 120.dp)
            else if (picture == null) AMoment()
            else Image(picture, file.name, Modifier.fillMaxSize().padding(16.dp), contentScale = ContentScale.Fit, filterQuality = FilterQuality.Medium)
        }
        Row(Modifier.fillMaxWidth().background(c.surface).padding(20.dp, 10.dp), Arrangement.spacedBy(14.dp), Alignment.CenterVertically) {
            IconBtn(if (player.playing) Lucide.Pause else Lucide.Play, if (player.playing) "Pause" else "Play", ::toggle)
            Say(Words.clock(going ?: player.at), 15f)
            if (seconds > 0) Slider((going ?: player.at).coerceIn(0.0, seconds).toFloat(), { going = it.toDouble() }, Modifier.weight(1f).semantics { contentDescription = "Where it is" },
                valueRange = 0f..seconds.toFloat(), onValueChangeFinished = { going?.let { to -> scope.launch { withContext(Dispatchers.IO) { player.seek(to) }; going = null } } },
                colors = SliderDefaults.colors(thumbColor = c.outline, activeTrackColor = c.outline, inactiveTrackColor = c.surface2))
            if (seconds > 0) Say(Words.clock(seconds), 15f)
        }
    }
}
