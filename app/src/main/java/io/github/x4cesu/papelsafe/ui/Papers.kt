package io.github.x4cesu.papelsafe.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.x4cesu.papelsafe.data.Paper
import io.github.x4cesu.papelsafe.domain.PaperType
import io.github.x4cesu.papelsafe.domain.Urgency
import io.github.x4cesu.papelsafe.domain.roadLength
import io.github.x4cesu.papelsafe.domain.timeLeft
import io.github.x4cesu.papelsafe.domain.urgency
import io.github.x4cesu.papelsafe.kit.*
import java.time.LocalDate
import kotlinx.coroutines.delay

/** Changes at midnight while the app stays open. */
@Composable
fun rememberToday(): LocalDate {
    val time = LocalApp.current.container.time
    val today by produceState(time.today()) {
        while (true) {
            value = time.today()
            delay(30_000)
        }
    }
    return today
}

@Composable
private fun Urgency.color(): Color = when (this) {
    Urgency.EXPIRED, Urgency.URGENT -> colors.bad
    Urgency.SOON -> colors.highlight
    else -> colors.main
}

@Composable
private fun Urgency.textColor(): Color = if (this == Urgency.EXPIRED || this == Urgency.URGENT) colors.bad else colors.ink

fun expiryText(paper: Paper, today: LocalDate): String {
    val expires = paper.expires ?: return "No expiry date"
    return if (expires < today) "Expired on ${longDate(expires)}" else "Until ${longDate(expires)}"
}

private fun detail(paper: Paper) = listOf(paper.owner, paper.expires?.let(::longDate).orEmpty()).filter(String::isNotEmpty).joinToString(", ")

/** On a tablet the chosen paper is shown next to the list. On a phone it opens as its own page. */
@Composable
private fun ListAndPaper(papers: List<Paper>, list: @Composable (open: (Paper) -> Unit) -> Unit) {
    val app = LocalApp.current
    if (!LocalWide.current) {
        list { app.open("paper", it.id) }
        return
    }
    var chosen by rememberSaveable { mutableLongStateOf(0) }
    val paper = papers.firstOrNull { it.id == chosen } ?: papers.filter { it.expires != null }.minByOrNull { checkNotNull(it.expires) } ?: papers.firstOrNull()
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f)) { list { chosen = it.id } }
        Column(Modifier.weight(1f).fillMaxHeight().background(colors.bar).verticalScroll(rememberScrollState()).padding(28.dp).padding(bottom = 80.dp)) {
            if (paper == null) EmptyText("The paper you choose is shown here.") else key(paper.id) { PaperDetails(paper) }
        }
    }
}

@Composable
fun RoadScreen(papers: List<Paper>) = ListAndPaper(papers) { open ->
    val today = rememberToday()
    val dated = papers.filter { it.expires != null }.sortedBy { it.expires }
    TabPage("What expires next") {
        BackupHint(papers.isNotEmpty())
        UpdateCard(Modifier.padding(vertical = 8.dp))
        if (dated.isNotEmpty()) NotificationHint("Reminders are off, so PapelSafe cannot warn you.")
        if (papers.isEmpty()) {
            EmptyText("Add your first paper, such as a driver's license or passport. You will be reminded 90, 30 and 7 days before it expires.")
            return@TabPage
        }
        Road(dated, today, open)
        val never = papers.filter { it.expires == null }
        if (never.isNotEmpty()) {
            Section("No expiry date") { never.forEach { PaperRow(it, today) { open(it) } } }
        }
    }
}

private val DOT = 20.dp

/** The space between two stops shows the time between them. */
@Composable
private fun Road(papers: List<Paper>, today: LocalDate, open: (Paper) -> Unit) {
    val line = colors.line
    val (expired, coming) = papers.partition { checkNotNull(it.expires) < today }
    Column(
        Modifier.fillMaxWidth().padding(top = 16.dp).drawBehind {
            val x = DOT.toPx() / 2
            drawLine(line, Offset(x, DOT.toPx()), Offset(x, size.height), 6.dp.toPx(), StrokeCap.Round)
        },
    ) {
        expired.forEach { Stop(it, today) { open(it) } }
        StopRow(colors.main) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.Bottom) {
                Text("Today", style = type.titleLarge)
                Hint(longDate(today))
            }
        }
        var before = today
        coming.forEach { paper ->
            val expires = checkNotNull(paper.expires)
            Spacer(Modifier.height(12.dp + 72.dp * roadLength(before, expires)))
            Stop(paper, today) { open(paper) }
            before = expires
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Stop(paper: Paper, today: LocalDate, onClick: () -> Unit) {
    val urgency = urgency(paper.expires, today)
    StopRow(urgency.color(), Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Text(timeLeft(checkNotNull(paper.expires), today), color = urgency.textColor(), style = type.headlineSmall)
        Text(paper.name, style = type.titleMedium)
        Hint(detail(paper))
    }
}

@Composable
private fun StopRow(dot: Color, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Row(modifier.fillMaxWidth().heightIn(min = 48.dp).semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp)) {
        Box(Modifier.padding(top = 5.dp).size(DOT).background(colors.background, CircleShape).padding(1.dp).background(dot, CircleShape))
        Column(Modifier.weight(1f).padding(bottom = 6.dp), content = content)
    }

@Composable
private fun PaperRow(paper: Paper, today: LocalDate, onClick: () -> Unit) {
    val urgency = urgency(paper.expires, today)
    val urgent = urgency == Urgency.EXPIRED || urgency == Urgency.URGENT
    LinkRowColored(paper.name, listOf(paper.owner, expiryText(paper, today)).filter(String::isNotEmpty).joinToString(", "), if (urgent) colors.bad else colors.soft, onClick)
    Line()
}

@Composable
private fun LinkRowColored(title: String, detail: String, color: Color, onClick: () -> Unit) =
    ItemRow(title, detail, detailColor = color, onClick = onClick) { androidx.compose.material3.Icon(AppIcons.Next, null, tint = colors.soft) }

@Composable
fun AllScreen(papers: List<Paper>) = ListAndPaper(papers) { open ->
    val today = rememberToday()
    var search by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable { mutableStateOf<PaperType?>(null) }
    TabPage("All papers") {
        if (papers.isEmpty()) {
            EmptyText("Your papers are listed here once you add one.")
            return@TabPage
        }
        TextInput("Search name, owner or number", search, Modifier.padding(top = 8.dp)) { search = it }
        val kinds = PaperType.entries.filter { type -> papers.any { it.type == type } }
        if (kinds.size > 1) {
            Row(Modifier.padding(vertical = 10.dp).horizontalScroll(rememberScrollState()), Arrangement.spacedBy(8.dp)) {
                Chip("All", kind == null) { kind = null }
                kinds.forEach { type -> Chip(type.label, kind == type) { kind = if (kind == type) null else type } }
            }
        }
        val words = search.trim()
        val found = papers.filter { paper ->
            (kind == null || paper.type == kind) && listOf(paper.name, paper.owner, paper.number, paper.type.label).any { it.contains(words, ignoreCase = true) }
        }.sortedBy { it.name.lowercase() }
        found.forEach { PaperRow(it, today) { open(it) } }
        if (found.isEmpty()) EmptyText("Nothing matches. Try fewer letters or another type.")
    }
}

@Composable
fun OwnersScreen(papers: List<Paper>) = ListAndPaper(papers) { open ->
    val today = rememberToday()
    TabPage("Papers by owner") {
        if (papers.isEmpty()) EmptyText("Add a paper with an owner's name, and it is grouped here. One phone can hold the papers of your whole family.")
        papers.groupBy { it.owner }.toSortedMap(compareBy({ it.isEmpty() }, { it.lowercase() })).forEach { (owner, own) ->
            Section(owner.ifEmpty { "No owner" }) {
                own.sortedWith(compareBy(nullsLast()) { it.expires }).forEach { PaperRow(it, today) { open(it) } }
            }
        }
    }
}
