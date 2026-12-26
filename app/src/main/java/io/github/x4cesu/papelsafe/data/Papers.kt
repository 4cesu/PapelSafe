package io.github.x4cesu.papelsafe.data

import androidx.room.withTransaction
import io.github.x4cesu.papelsafe.domain.DEFAULT_WARN_DAYS
import io.github.x4cesu.papelsafe.domain.PaperType
import io.github.x4cesu.papelsafe.domain.warningText
import io.github.x4cesu.papelsafe.domain.warningTimes
import io.github.x4cesu.papelsafe.kit.AppException
import io.github.x4cesu.papelsafe.kit.BackupStore
import io.github.x4cesu.papelsafe.kit.CheckedData
import io.github.x4cesu.papelsafe.kit.DataKey
import io.github.x4cesu.papelsafe.kit.FileVault
import io.github.x4cesu.papelsafe.kit.Notice
import io.github.x4cesu.papelsafe.kit.Page
import io.github.x4cesu.papelsafe.kit.ReminderSource
import io.github.x4cesu.papelsafe.kit.SettingsRepository
import io.github.x4cesu.papelsafe.kit.Snapshot
import io.github.x4cesu.papelsafe.kit.TimeSource
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

const val MAX_NAME = 60
const val MAX_NUMBER = 60
const val MAX_NOTE = 1000
const val MAX_PAGES = 20
const val NAMES_IN_REMINDERS = "names_in_reminders"

/** Also the shape of a paper in a backup. Dates are text such as 2026-12-31. */
@Serializable
data class Version(val id: Long = 0, val issued: String? = null, val expires: String? = null, val createdAt: Long = 0, val pages: List<String> = emptyList()) {
    val issuedOn: LocalDate? get() = issued?.let(LocalDate::parse)
    val expiresOn: LocalDate? get() = expires?.let(LocalDate::parse)
}

/** [versions] starts with the current one. */
@Serializable
data class Paper(
    val id: Long = 0,
    val type: PaperType = PaperType.ID,
    val name: String = "",
    val owner: String = "",
    val number: String = "",
    val note: String = "",
    val warnDays: List<Int> = DEFAULT_WARN_DAYS,
    val versions: List<Version> = listOf(Version()),
) {
    val current: Version get() = versions.first()
    val expires: LocalDate? get() = current.expiresOn
}

@Serializable
private data class PapersData(val papers: List<Paper>)

private class CheckedPapers(val papers: List<Paper>) : CheckedData {
    override val files = papers.flatMap { paper -> paper.versions.flatMap { it.pages } }.toSet()
    override val summary = listOf("Papers" to papers.size.toString(), "Pictures" to files.size.toString())
}

private val json = Json { encodeDefaults = true }
private val FILE_NAME = Regex("[0-9a-f-]{36}")
private val DATES = LocalDate.of(1900, 1, 1)..LocalDate.of(2200, 1, 1)

/** Everything about the papers. Numbers and notes are encrypted before they reach the database. */
class Papers(
    private val database: PaperDatabase,
    override val vault: FileVault,
    private val key: DataKey,
    private val settings: SettingsRepository,
    private val time: TimeSource,
) : BackupStore, ReminderSource {
    private val dao = database.papers()

    val all: Flow<List<Paper>> = dao.watch().map { rows -> rows.map { it.toPaper() } }.flowOn(Dispatchers.Default)

    suspend fun read(): List<Paper> = dao.read().map { it.toPaper() }

    /** Saves a new paper or changes an existing one. Returns its id. */
    suspend fun save(paper: Paper): Long {
        val clean = paper.copy(name = paper.name.trim(), owner = paper.owner.trim(), number = paper.number.trim(), note = paper.note.trim())
        if (clean.name.isEmpty()) throw AppException("Give this paper a name.")
        checkDates(clean.current)
        return database.withTransaction {
            if (clean.id == 0L) {
                insert(clean.copy(versions = listOf(clean.current.copy(createdAt = time.now().toEpochMilli()))))
            } else {
                dao.change(clean.toRow())
                dao.change(clean.current.toRow(clean.id))
                dao.deletePages(clean.current.id)
                addPages(clean.current.id, clean.current.pages)
                clean.id
            }
        }.also { deleteUnusedFiles() }
    }

    /** Adds a new issue on top. The old one stays in the history. */
    suspend fun renew(id: Long, version: Version) {
        checkDates(version)
        val old = read().firstOrNull { it.id == id }?.current ?: throw AppException("This paper was deleted.")
        val oldExpiry = old.expiresOn
        val newExpiry = version.expiresOn
        if (oldExpiry != null && newExpiry != null && newExpiry <= oldExpiry) throw AppException("The new expiry date must be later than the old one.")
        database.withTransaction {
            val versionId = dao.add(version.copy(id = 0, createdAt = time.now().toEpochMilli()).toRow(id))
            addPages(versionId, version.pages)
        }
    }

    suspend fun deleteVersion(paper: Paper, version: Version) {
        if (paper.versions.size < 2) throw AppException("This is the only version. Delete the whole paper instead.")
        dao.deleteVersion(version.id)
        deleteFiles(version.pages)
    }

    suspend fun delete(id: Long) {
        val files = read().firstOrNull { it.id == id }?.versions.orEmpty().flatMap { it.pages }
        dao.delete(id)
        deleteFiles(files)
    }

    /** Only these files. Others that nothing uses yet can belong to a form that is still open. */
    private suspend fun deleteFiles(files: List<String>) = (files - dao.files().toSet()).forEach(vault::delete)

    suspend fun deleteAll() {
        dao.deleteAll()
        vault.deleteUnused(emptySet(), olderThanMillis = 0)
    }

    /** A form that is still open may use a young file, so those stay. */
    suspend fun deleteUnusedFiles() = vault.deleteUnused(dao.files().toSet(), FileVault.DAY_MILLIS)

    private fun checkDates(version: Version) {
        val issued = version.issuedOn
        val expires = version.expiresOn
        if (issued != null && expires != null && expires < issued) throw AppException("The expiry date is before the issue date.")
        if (version.pages.size > MAX_PAGES) throw AppException("A paper can have up to $MAX_PAGES pages.")
    }

    private suspend fun insert(paper: Paper): Long {
        val id = dao.add(paper.toRow().copy(id = 0))
        // The newest version gets the highest id.
        paper.versions.reversed().forEach { version -> addPages(dao.add(version.toRow(id).copy(id = 0)), version.pages) }
        return id
    }

    private suspend fun addPages(versionId: Long, files: List<String>) =
        dao.add(files.mapIndexed { index, file -> PageRow(versionId = versionId, position = index, file = file) })

    private fun Paper.toRow() = DocumentRow(id, type, name, owner, key.lockText(number), key.lockText(note), warnDays.joinToString(","))

    private fun Version.toRow(documentId: Long) = VersionRow(id, documentId, issuedOn, expiresOn, createdAt)

    private fun DocumentWithVersions.toPaper() = Paper(
        document.id, document.type, document.name, document.owner,
        key.openText(document.number).orEmpty(), key.openText(document.note).orEmpty(),
        document.warnDays.split(',').mapNotNull(String::toIntOrNull),
        versions.sortedByDescending { it.version.id }.map { (version, pages) ->
            Version(version.id, version.issued?.toString(), version.expires?.toString(), version.createdAt, pages.sortedBy { it.position }.map { it.file })
        }.ifEmpty { listOf(Version()) },
    )

    // Backup

    override val dataVersion = 1

    override suspend fun snapshot(): Snapshot {
        val checked = CheckedPapers(read())
        return Snapshot(json.encodeToJsonElement(PapersData.serializer(), PapersData(checked.papers)), checked.files)
    }

    override fun check(data: JsonElement, version: Int): CheckedData {
        val papers = json.decodeFromJsonElement(PapersData.serializer(), data).papers
        papers.forEach { paper ->
            require(paper.name.isNotBlank() && paper.name.length <= MAX_NAME && paper.owner.length <= MAX_NAME)
            require(paper.number.length <= MAX_NUMBER && paper.note.length <= MAX_NOTE)
            require(paper.warnDays.size <= 20 && paper.warnDays.all { it in 0..3650 })
            require(paper.versions.size in 1..200)
            paper.versions.forEach { version ->
                require(listOfNotNull(version.issuedOn, version.expiresOn).all { it in DATES })
                require(version.pages.size <= MAX_PAGES && version.pages.all(FILE_NAME::matches))
            }
        }
        return CheckedPapers(papers)
    }

    override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) {
        val papers = (data as CheckedPapers).papers
        database.withTransaction {
            dao.deleteAll()
            papers.forEach { paper ->
                insert(paper.copy(versions = paper.versions.map { version -> version.copy(pages = version.pages.map(newNames::getValue)) }))
            }
        }
    }

    // Reminders

    private suspend fun warnings(): List<Pair<Paper, Instant>> {
        val at = settings.current().reminderTime
        return read().flatMap { paper ->
            paper.expires?.let { warningTimes(it, paper.warnDays, at, time.zone()) }.orEmpty().map { (_, moment) -> paper to moment }
        }
    }

    override suspend fun between(from: Instant, to: Instant): List<Notice> {
        val showNames = settings.current().isOn(NAMES_IN_REMINDERS)
        val today = to.atZone(time.zone()).toLocalDate()
        return warnings().filter { (_, at) -> at > from && at <= to }.map { it.first }.distinctBy { it.id }.map { paper ->
            val what = warningText(checkNotNull(paper.expires), today)
            val title = if (showNames) "${paper.name} $what" else "A paper $what"
            Notice(tag(paper), title, "Open PapelSafe to see it or renew it.", "A paper needs your attention", Page("paper", paper.id))
        }
    }

    override suspend fun nextAfter(time: Instant): Instant? = warnings().map { it.second }.filter { it > time }.minOrNull()

    /** Renewed and deleted papers lose their notice. */
    override suspend fun stillTrue(tags: Set<String>): Set<String> = read().map(::tag).toSet() intersect tags

    private fun tag(paper: Paper) = "paper:${paper.id}:${paper.current.expires}"
}
