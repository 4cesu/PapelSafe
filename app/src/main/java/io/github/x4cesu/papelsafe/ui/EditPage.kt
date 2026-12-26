package io.github.x4cesu.papelsafe.ui

import android.content.ActivityNotFoundException
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.x4cesu.papelsafe.data.MAX_NAME
import io.github.x4cesu.papelsafe.data.MAX_NOTE
import io.github.x4cesu.papelsafe.data.MAX_NUMBER
import io.github.x4cesu.papelsafe.data.MAX_PAGES
import io.github.x4cesu.papelsafe.data.Paper
import io.github.x4cesu.papelsafe.data.Version
import io.github.x4cesu.papelsafe.domain.PaperType
import io.github.x4cesu.papelsafe.kit.*
import java.time.LocalDate
import kotlinx.serialization.json.Json

/** Papers many people have, so adding one takes a tap. */
private val COMMON = listOf(
    "National ID" to PaperType.ID, "Driver's license" to PaperType.LICENCE, "Passport" to PaperType.PASSPORT,
    "Car registration" to PaperType.CERTIFICATE, "Car insurance" to PaperType.INSURANCE, "Health card" to PaperType.ID,
    "School or company ID" to PaperType.ID, "PRC license" to PaperType.LICENCE, "Warranty" to PaperType.WARRANTY,
)
private val WARN_CHOICES = listOf(180, 90, 60, 30, 14, 7, 1, 0)
private val ALLOWED = LocalDate.of(1950, 1, 1)..LocalDate.of(2150, 12, 31)

private val paperSaver = Saver<MutableState<Paper>, String>(
    { Json.encodeToString(Paper.serializer(), it.value) }, { mutableStateOf(Json.decodeFromString(Paper.serializer(), it)) },
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditPage(saved: Paper?, papers: List<Paper>) {
    val app = LocalApp.current
    val start = remember { saved ?: Paper() }
    var draft by rememberSaveable(saver = paperSaver) { mutableStateOf(start) }
    var neverExpires by rememberSaveable { mutableStateOf(saved != null && saved.expires == null) }
    var tried by rememberSaveable { mutableStateOf(false) }
    fun version(change: (Version) -> Version) { draft = draft.copy(versions = listOf(change(draft.current)) + draft.versions.drop(1)) }

    FormPage(if (saved == null) "Add a paper" else "Edit paper", changed = draft != start) {
        if (saved == null) {
            Hint("Quick choices", Modifier.padding(top = 8.dp, bottom = 8.dp))
            FlowRow(Modifier.padding(bottom = 16.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) {
                COMMON.forEach { (name, type) -> Chip(name, draft.name == name) { draft = draft.copy(name = name, type = type) } }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextInput("Name", draft.name, max = MAX_NAME) { draft = draft.copy(name = it) }
            TextInput("Owner (optional)", draft.owner, max = MAX_NAME) { draft = draft.copy(owner = it) }
            val owners = papers.map { it.owner }.filter { it.isNotEmpty() && it != draft.owner }.distinct().take(6)
            if (owners.isNotEmpty()) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    owners.forEach { owner -> Chip(owner, false) { draft = draft.copy(owner = owner) } }
                }
            }
        }
        PickRow("Type", PaperType.entries, draft.type, { it.label }) { draft = draft.copy(type = it) }
        Line()
        SwitchRow("Never expires", null, neverExpires) { on ->
            neverExpires = on
            if (on) version { it.copy(expires = null) }
        }
        if (!neverExpires) DateRow("Expiry date", draft.expires, ALLOWED, app.container.time.today()) { date -> version { it.copy(expires = date.toString()) } }
        Line()
        DateRow("Issue date (optional)", draft.current.issuedOn, ALLOWED, app.container.time.today()) { date -> version { it.copy(issued = date.toString()) } }
        Section("Pictures") { PagePicker(draft.current.pages) { pages -> version { it.copy(pages = pages(it.pages)) } } }
        Section("Details") {
            TextInput("Number (optional)", draft.number, max = MAX_NUMBER) { draft = draft.copy(number = it) }
            OutlinedTextField(
                draft.note, { draft = draft.copy(note = it.take(MAX_NOTE)) }, Modifier.fillMaxWidth().padding(top = 12.dp),
                label = { Text("Note (optional)") }, minLines = 2, shape = RoundedCornerShape(12.dp),
            )
        }
        if (!neverExpires) {
            Section("Remind me") {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WARN_CHOICES.forEach { days ->
                        val on = days in draft.warnDays
                        Chip(warnLabel(days), on) { draft = draft.copy(warnDays = if (on) draft.warnDays - days else (draft.warnDays + days).sortedDescending()) }
                    }
                }
            }
        }
        val missing = when {
            draft.name.isBlank() -> "Give this paper a name."
            !neverExpires && draft.expires == null -> "Choose the expiry date, or turn on Never expires."
            else -> null
        }
        Problem(missing.takeIf { tried })
        MainButton("Save paper", Modifier.fillMaxWidth().padding(top = 12.dp)) {
            tried = true
            if (missing == null) {
                app.change(onDone = { app.back(); app.say("Paper saved") }) {
                    app.container.papers.save(draft)
                    app.container.refresh()
                }
            }
        }
    }
}

private fun warnLabel(days: Int) = when (days) {
    0 -> "On the day"
    1 -> "1 day before"
    else -> "$days days before"
}

private val versionSaver = Saver<MutableState<Version>, String>(
    { Json.encodeToString(Version.serializer(), it.value) }, { mutableStateOf(Json.decodeFromString(Version.serializer(), it)) },
)

@Composable
fun RenewPage(paper: Paper) {
    val app = LocalApp.current
    var draft by rememberSaveable(saver = versionSaver) { mutableStateOf(Version()) }
    FormPage("Renew ${paper.name}", changed = draft != Version()) {
        Text("Enter the dates on the new paper. The old version stays in its history.", Modifier.padding(vertical = 10.dp))
        DateRow("New expiry date", draft.expiresOn, ALLOWED, paper.expires ?: app.container.time.today()) { draft = draft.copy(expires = it.toString()) }
        Line()
        DateRow("Issue date (optional)", draft.issuedOn, ALLOWED, app.container.time.today()) { draft = draft.copy(issued = it.toString()) }
        Section("New pictures") { PagePicker(draft.pages) { pages -> draft = draft.copy(pages = pages(draft.pages)) } }
        MainButton("Save renewal", Modifier.fillMaxWidth().padding(top = 28.dp), draft.expires != null) {
            app.change(onDone = { app.back(); app.say("Paper renewed") }) {
                app.container.papers.renew(paper.id, draft)
                app.container.refresh()
            }
        }
    }
}

/** [onChange] receives a change, not a list, because the camera may answer after the form was drawn again. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PagePicker(files: List<String>, onChange: ((List<String>) -> List<String>) -> Unit) {
    val app = LocalApp.current
    val pictures = app.container.pictures
    var photo by rememberSaveable { mutableStateOf<String?>(null) }
    val room = MAX_PAGES - files.size
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val uri = photo
        photo = null
        if (taken && uri != null) app.change { val file = pictures.addPhoto(Uri.parse(uri)); onChange { it + file } } else pictures.deletePhotos()
    }
    fun add(uris: List<Uri>) {
        if (uris.isNotEmpty()) app.change { val added = pictures.add(uris, room); onChange { it + added } }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PAGES)) { add(it) }
    val pdf = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> add(listOfNotNull(uri)) }

    Pages(files, onRemove = { file -> onChange { it - file } }, onOpen = null)
    if (room <= 0) {
        Hint("This paper has the most pages it can hold.")
        return
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        QuietButton("Take photo") {
            val uri = pictures.newPhoto()
            photo = uri.toString()
            app.container.lock.expectReturn()
            try {
                camera.launch(uri)
            } catch (_: ActivityNotFoundException) {
                app.say("This device has no camera app.")
            }
        }
        QuietButton("Choose photos") { app.container.lock.expectReturn(); gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
        QuietButton("Add PDF") { app.container.lock.expectReturn(); pdf.launch(arrayOf("application/pdf")) }
    }
    Hint("Pictures are encrypted. Hidden details such as the place a photo was taken are removed.", Modifier.padding(top = 10.dp))
}
