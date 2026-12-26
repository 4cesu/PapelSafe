package io.github.x4cesu.papelsafe.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.x4cesu.papelsafe.data.Paper
import io.github.x4cesu.papelsafe.data.Version
import io.github.x4cesu.papelsafe.domain.Urgency
import io.github.x4cesu.papelsafe.domain.timeLeft
import io.github.x4cesu.papelsafe.domain.urgency
import io.github.x4cesu.papelsafe.kit.*

@Composable
fun PaperPage(paper: Paper?) {
    val app = LocalApp.current
    SubPage("", app::back) {
        if (paper == null) EmptyText("This paper was deleted.") else PaperDetails(paper)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaperDetails(paper: Paper) {
    val app = LocalApp.current
    val today = rememberToday()
    val urgency = urgency(paper.expires, today)
    Text(paper.name, style = type.headlineMedium)
    val left = paper.expires?.let { if (it < today) "Expired" else timeLeft(it, today) + if (urgency == Urgency.URGENT && it == today) "" else " left" }
    if (left != null) {
        val text = when (left) { "Today left", "Today" -> "Expires today"; "Tomorrow left" -> "Expires tomorrow"; else -> left }
        Text(text, Modifier.padding(top = 4.dp), color = if (urgency == Urgency.EXPIRED || urgency == Urgency.URGENT) colors.bad else colors.ink, style = type.headlineSmall)
    }
    FlowRow(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(10.dp), Arrangement.spacedBy(10.dp)) {
        MainButton("Renew") { app.open("renew", paper.id) }
        QuietButton("Edit") { app.open("edit", paper.id) }
        if (paper.current.pages.isNotEmpty()) QuietButton("Share") { app.open("share", paper.id) }
    }
    Pages(paper.current.pages) { app.open("view", paper.id) }
    FactRow("Type", paper.type.label)
    if (paper.owner.isNotEmpty()) FactRow("Owner", paper.owner)
    if (paper.number.isNotEmpty()) NumberRow(paper.number)
    paper.current.issuedOn?.let { FactRow("Issued", longDate(it)) }
    FactRow("Expires", paper.expires?.let(::longDate) ?: "Never")
    if (paper.note.isNotEmpty()) FactRow("Note", paper.note)
    History(paper)
    DeletePaper(paper)
}

@Composable
private fun NumberRow(number: String) {
    val app = LocalApp.current
    val context = LocalContext.current
    Line()
    ItemRow("Number", number) {
        QuietButton("Copy") {
            val clip = ClipData.newPlainText("Number", number)
            // Newer Android versions then hide it in the preview.
            clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
            (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
            app.say("Number copied")
        }
    }
}

@Composable
private fun History(paper: Paper) {
    val app = LocalApp.current
    var deleting by remember { mutableStateOf<Version?>(null) }
    if (paper.versions.size > 1) {
        Section("Older versions") {
            paper.versions.drop(1).forEach { version ->
                ItemRow(version.expiresOn?.let { "Until ${longDate(it)}" } ?: "No expiry date", "Saved ${dateOf(version.createdAt)}, ${version.pages.size} pictures") {
                    RoundIcon(AppIcons.Trash, "Delete this version") { deleting = version }
                }
                Line()
            }
        }
    }
    deleting?.let { version ->
        ConfirmDialog("Delete this older version?", "Its pictures are deleted too. This cannot be undone.", "Delete", true, { deleting = null }) {
            app.change(onDone = { app.say("Version deleted") }) { app.container.papers.deleteVersion(paper, version) }
        }
    }
}

@Composable
private fun DeletePaper(paper: Paper) {
    val app = LocalApp.current
    var asking by remember { mutableStateOf(false) }
    QuietButton("Delete paper", Modifier.padding(top = 28.dp), danger = true) { asking = true }
    if (asking) {
        ConfirmDialog("Delete ${paper.name}?", "The paper, its pictures and its older versions are deleted. This cannot be undone.", "Delete", true, { asking = false }) {
            app.change(onDone = { app.close("paper", paper.id); app.say("Paper deleted") }) {
                app.container.papers.delete(paper.id)
                app.container.refresh()
            }
        }
    }
}

/** Decrypted only while it is on screen. */
@Composable
fun rememberPicture(name: String, maxSide: Int): State<ImageBitmap?> {
    val pictures = LocalApp.current.container.pictures
    return produceState<ImageBitmap?>(null, name, maxSide) { value = pictures.load(name, maxSide)?.asImageBitmap() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Pages(files: List<String>, onRemove: ((String) -> Unit)? = null, onOpen: ((Int) -> Unit)? = null) {
    if (files.isEmpty()) return
    FlowRow(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(12.dp), Arrangement.spacedBy(12.dp)) {
        files.forEachIndexed { index, file ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val picture by rememberPicture(file, 400)
                val shape = RoundedCornerShape(12.dp)
                val click = if (onOpen == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Open page") { onOpen(index) }
                Box(Modifier.size(150.dp, 108.dp).clip(shape).background(colors.line).then(click)) {
                    picture?.let { Image(it, "Page ${index + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
                if (onRemove != null) QuietButton("Remove", Modifier.padding(top = 6.dp)) { onRemove(file) }
            }
        }
    }
}

@Composable
fun Pages(files: List<String>, onOpen: (Int) -> Unit) = Pages(files, null, onOpen)

@Composable
fun ViewerPage(paper: Paper) {
    val app = LocalApp.current
    val files = paper.current.pages
    val pager = rememberPagerState { files.size }
    var zoomed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        ScreenTitle(paper.name, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), onBack = app::back)
        HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !zoomed) { index ->
            ZoomPicture(files[index], "Page ${index + 1} of ${paper.name}", pager.currentPage == index) { zoomed = it }
        }
        Hint("Page ${pager.currentPage + 1} of ${files.size}. Pinch or tap twice to zoom.", Modifier.align(Alignment.CenterHorizontally).padding(14.dp))
    }
}

@Composable
private fun ZoomPicture(file: String, label: String, visible: Boolean, onZoom: (Boolean) -> Unit) {
    val picture by rememberPicture(file, 2400)
    var scale by remember { mutableFloatStateOf(1f) }
    var shift by remember { mutableStateOf(Offset.Zero) }
    fun zoom(to: Float) {
        scale = to.coerceIn(1f, 6f)
        if (scale == 1f) shift = Offset.Zero
        onZoom(scale > 1f)
    }
    LaunchedEffect(visible) { if (!visible) { scale = 1f; shift = Offset.Zero } else onZoom(false) }
    val gestures = rememberTransformableState { change, pan, _ ->
        zoom(scale * change)
        if (scale > 1f) shift += pan
    }
    BoxWithConstraints(
        Modifier.fillMaxSize().clipToBounds().transformable(gestures, canPan = { scale > 1f })
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom(if (scale > 1f) 1f else 2.5f) }) },
        Alignment.Center,
    ) {
        val x = constraints.maxWidth * (scale - 1) / 2
        val y = constraints.maxHeight * (scale - 1) / 2
        picture?.let {
            Image(
                it, label,
                Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = shift.x.coerceIn(-x, x)
                    translationY = shift.y.coerceIn(-y, y)
                },
                contentScale = ContentScale.Fit,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SharePage(paper: Paper) {
    val app = LocalApp.current
    val context = LocalContext.current
    val files = paper.current.pages
    var chosen by rememberSaveable { mutableStateOf(files.indices.toList()) }
    var mark by rememberSaveable { mutableStateOf("") }
    SubPage("Share ${paper.name}", app::back) {
        Text("The copy you share is not encrypted. A mark across the picture makes it harder to misuse.", Modifier.padding(vertical = 12.dp))
        if (files.size > 1) {
            FlowRow(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                files.indices.forEach { index ->
                    Chip("Page ${index + 1}", index in chosen) { chosen = if (index in chosen) chosen - index else (chosen + index).sorted() }
                }
            }
        }
        TextInput("Mark, such as: For bank application only", mark, max = 60) { mark = it }
        Hint("Today's date is added to the mark.", Modifier.padding(top = 6.dp))
        MainButton("Choose an app", Modifier.fillMaxWidth().padding(top = 24.dp), chosen.isNotEmpty()) {
            app.change {
                val text = if (mark.isBlank()) "" else "${mark.trim()}, ${longDate(app.container.time.today())}"
                val uri = app.container.pictures.copyToShare(chosen.map(files::get), text)
                val send = Intent(Intent.ACTION_SEND).setType(if (chosen.size == 1) "image/jpeg" else "application/pdf")
                    .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                context.startActivity(Intent.createChooser(send, "Share"))
            }
        }
    }
}
