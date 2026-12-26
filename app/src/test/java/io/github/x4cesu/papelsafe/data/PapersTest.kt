package io.github.x4cesu.papelsafe.data

import android.app.NotificationManager
import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.x4cesu.papelsafe.FakeSecrets
import io.github.x4cesu.papelsafe.kit.AppException
import io.github.x4cesu.papelsafe.kit.BackupStore
import io.github.x4cesu.papelsafe.kit.Backups
import io.github.x4cesu.papelsafe.kit.CheckedData
import io.github.x4cesu.papelsafe.kit.DataKey
import io.github.x4cesu.papelsafe.kit.EncryptedVault
import io.github.x4cesu.papelsafe.kit.Reminders
import io.github.x4cesu.papelsafe.kit.SettingsRepository
import io.github.x4cesu.papelsafe.kit.ThemeChoice
import io.github.x4cesu.papelsafe.kit.TimeSource
import io.github.x4cesu.papelsafe.kit.WrongPasswordException
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

private const val PASSWORD = "correct horse"

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PapersTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val clock = object : TimeSource {
        var date: Instant = at("2026-12-26T08:00")
        override fun now() = date
        override fun zone(): ZoneId = ZoneId.of("Asia/Manila")
    }
    private val database = Room.inMemoryDatabaseBuilder(context, PaperDatabase::class.java).allowMainThreadQueries().build()
    private val secrets = FakeSecrets()
    private val settings by lazy { SettingsRepository(PreferenceDataStoreFactory.create { File(folder.root, "s.preferences_pb") }) }
    private val key by lazy { DataKey(File(folder.root, "key"), secrets) }
    private val vault by lazy { EncryptedVault(File(folder.root, "pages"), key) }
    private val papers by lazy { Papers(database, vault, key, settings, clock) }
    private val backups by lazy { Backups(context, papers, settings, clock, secrets) }

    @After
    fun close() = database.close()

    private fun at(text: String): Instant = java.time.LocalDateTime.parse(text).atZone(ZoneId.of("Asia/Manila")).toInstant()
    private fun picture(text: String) = vault.add(text.encodeToByteArray())
    private fun version(expires: String?, vararg pages: String) = Version(expires = expires, pages = pages.toList())
    private fun license(vararg pages: String) =
        Paper(name = " Driver's license ", owner = "Mateo", number = "N01-23-456789", note = "secret note", versions = listOf(version("2026-12-31", *pages)))

    private suspend fun refused(block: suspend () -> Unit): String {
        try {
            block()
        } catch (e: AppException) {
            return e.message.orEmpty()
        }
        fail("Should be refused")
        return ""
    }

    @Test
    fun `numbers and notes are unreadable in the database`() = runBlocking {
        val id = papers.save(license())
        val row = database.papers().read().single().document
        assertFalse((row.number + row.note).contains("N01") || row.note.contains("secret"))
        val saved = papers.read().single()
        assertEquals("Driver's license", saved.name)
        assertEquals("N01-23-456789", saved.number)
        papers.save(saved.copy(note = "changed"))
        assertEquals(listOf(id to "changed"), papers.read().map { it.id to it.note })
    }

    @Test
    fun `renewing keeps the old version and needs a later date`() = runBlocking {
        val old = picture("old")
        val id = papers.save(license(old))
        assertTrue(refused { papers.renew(id, version("2026-12-31")) }.contains("later"))
        val new = picture("new")
        papers.renew(id, version("2031-12-31", new))
        val paper = papers.read().single()
        assertEquals(listOf("2031-12-31", "2026-12-31"), paper.versions.map { it.expires })
        assertEquals(listOf(new), paper.current.pages)
        // Editing changes the current version only.
        papers.save(paper.copy(versions = listOf(paper.current.copy(expires = "2032-01-01")) + paper.versions.drop(1)))
        assertEquals(listOf("2032-01-01", "2026-12-31"), papers.read().single().versions.map { it.expires })
        papers.deleteVersion(paper, paper.versions.last())
        assertEquals(1, papers.read().single().versions.size)
        assertTrue(refused { papers.deleteVersion(papers.read().single(), paper.current) }.contains("only version"))
    }

    @Test
    fun `impossible papers are refused`() = runBlocking {
        assertTrue(refused { papers.save(Paper(name = " ")) }.contains("name"))
        assertTrue(refused { papers.save(Paper(name = "A", versions = listOf(Version(issued = "2027-01-02", expires = "2027-01-01")))) }.contains("before"))
    }

    @Test
    fun `a warning comes once, hides the name, and goes away after renewing`() = runBlocking {
        settings.update { it.copy(started = true) }
        val reminders = Reminders(context, papers, settings, clock)
        val id = papers.save(license())
        reminders.refresh()
        val shown = shadowOf(context.getSystemService(NotificationManager::class.java))
        assertEquals(0, shown.size())
        assertEquals(at("2026-12-31T09:00"), papers.nextAfter(clock.now()))
        clock.date = at("2026-12-31T09:00")
        reminders.refresh()
        assertEquals("A paper expires today", shadowOf(shown.allNotifications.single()).contentTitle)
        assertNull(papers.nextAfter(clock.now()))
        assertEquals(emptyList<Any>(), papers.between(clock.now(), clock.now().plusSeconds(60)))
        settings.update { it.with(NAMES_IN_REMINDERS, true) }
        assertEquals("Driver's license expires today", papers.between(clock.now().minusSeconds(60), clock.now()).single().title)
        papers.renew(id, version("2031-12-31"))
        reminders.refresh()
        assertEquals(0, shown.size())
    }

    private suspend fun backUp(password: String? = PASSWORD): File = backups.fileToShare(password).copyTo(File(folder.root, "saved"), overwrite = true)

    private suspend fun fillAndBackUp(): File {
        settings.update { it.copy(started = true, theme = ThemeChoice.DARK, appLock = true) }
        val id = papers.save(license(picture("page one"), picture("page two")))
        papers.renew(id, version("2031-12-31", picture("new page")))
        return backUp()
    }

    private suspend fun pages() = papers.read().single().versions.flatMap { it.pages }.map { vault.read(it)?.decodeToString() }

    @Test
    fun `a backup brings everything back, and the safety copy undoes it`() = runBlocking {
        val file = fillAndBackUp()
        assertFalse(file.readBytes().decodeToString().contains("Driver"))
        papers.deleteAll()
        papers.save(Paper(name = "Only here"))
        settings.update { it.copy(theme = ThemeChoice.LIGHT, appLock = false) }

        assertTrue(backups.pick(Uri.fromFile(file)))
        val opened = backups.openPicked(PASSWORD)
        assertEquals(listOf("Papers" to "1", "Pictures" to "3"), opened.summary)
        backups.restore(opened)
        assertEquals(listOf("new page", "page one", "page two"), pages())
        assertEquals("N01-23-456789", papers.read().single().number)
        assertEquals(ThemeChoice.DARK, settings.current().theme)
        assertFalse("App lock belongs to the device", settings.current().appLock)

        backups.restoreSafetyCopy()
        assertEquals("Only here", papers.read().single().name)
        assertEquals(ThemeChoice.LIGHT, settings.current().theme)
        backups.restoreSafetyCopy()
        assertEquals(listOf("new page", "page one", "page two"), pages())
    }

    @Test
    fun `wrong passwords and damaged files change nothing`() = runBlocking {
        val file = fillAndBackUp()
        val before = papers.read()
        val filesBefore = vault.names()
        backups.pick(Uri.fromFile(file))
        try {
            backups.openPicked("wrong password")
            fail()
        } catch (_: WrongPasswordException) {
        }
        val good = file.readBytes()
        val damaged = listOf(good.copyOf(good.size - 3), good.copyOf().also { it[it.size - 5] = (it[it.size - 5] + 1).toByte() }, "hello".encodeToByteArray(), ByteArray(0))
        damaged.forEach { bytes ->
            file.writeBytes(bytes)
            backups.pick(Uri.fromFile(file))
            refused { backups.openPicked(PASSWORD) }
        }
        assertEquals(before, papers.read())
        assertEquals(filesBefore, vault.names())
    }

    @Test
    fun `the safety copy is complete before anything is replaced`() = runBlocking {
        val file = fillAndBackUp()
        var checked = false
        val stopsHere = object : BackupStore by papers {
            override suspend fun replaceAll(data: CheckedData, newNames: Map<String, String>) {
                checked = Backups(context, papers, settings, clock, secrets).hasSafetyCopy()
                throw IllegalStateException("The phone was switched off")
            }
        }
        val before = papers.read()
        val unlucky = Backups(context, stopsHere, settings, clock, secrets)
        unlucky.pick(Uri.fromFile(file))
        refused { unlucky.restore(unlucky.openPicked(PASSWORD)) }
        assertTrue(checked)
        assertEquals(before, papers.read())
        backups.restoreSafetyCopy()
        assertEquals(listOf("new page", "page one", "page two"), pages())
    }

    @Test
    fun `a broken picture does not block a restore the user insists on`() = runBlocking {
        val file = fillAndBackUp()
        papers.read().single().current.pages.forEach { File(folder.root, "pages/$it").writeBytes(ByteArray(40)) }
        backups.pick(Uri.fromFile(file))
        val opened = backups.openPicked(PASSWORD)
        assertTrue(refused { backups.restore(opened) }.contains("cannot be opened"))
        backups.restore(opened, withoutSafetyCopy = true)
        assertEquals(listOf("new page", "page one", "page two"), pages())
    }

    @Test
    fun `deleting a paper keeps the pictures of an open form`() = runBlocking {
        val own = picture("own")
        val id = papers.save(license(own))
        val inForm = picture("in a form")
        File(folder.root, "pages/$inForm").setLastModified(System.currentTimeMillis() - 3_600_000)
        papers.delete(id)
        assertEquals(setOf(inForm), vault.names())
    }

    private fun zip(json: String, vararg files: String) = File(folder.root, "made").apply {
        ZipOutputStream(outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("data.json"))
            zip.write(json.encodeToByteArray())
            files.forEach { zip.putNextEntry(ZipEntry(it)); zip.write(1) }
        }
    }

    private fun json(papers: String, app: String = "PapelSafe", version: Int = 1) =
        """{"format":1,"app":"$app","version":$version,"createdAt":1,"settings":{"theme":"DARK","reminderMinute":540,"backupHints":true},"data":{"papers":[$papers]}}"""

    @Test
    fun `made-up backups are refused`() = runBlocking {
        val name = "00000000-0000-0000-0000-000000000000"
        suspend fun open(file: File) {
            assertFalse(backups.pick(Uri.fromFile(file)))
            backups.openPicked(null)
        }
        open(zip(json("""{"name":"Fine","versions":[{"expires":"2030-01-01","pages":["$name"]}]}"""), "files/$name"))
        assertTrue(refused { open(zip(json("", version = 2))) }.contains("newer version"))
        listOf(
            zip(json("", app = "Ipon")),
            zip(json("""{"name":"Missing page","versions":[{"pages":["$name"]}]}""")),
            zip(json("""{"name":"Path","versions":[{"pages":["../../key"]}]}"""), "files/../../key"),
            zip(json("""{"name":"Bad date","versions":[{"expires":"2030-02-31"}]}""")),
            zip(json("""{"name":"No version","versions":[]}""")),
            zip(json("""{"name":""}""")),
            zip("not json"),
        ).map { it.copyTo(File.createTempFile("made", null, folder.root), overwrite = true) }.forEach { file -> assertTrue(refused { open(file) }.contains("Your current data")) }
        assertEquals(0, papers.read().size)
    }

    @Test
    fun `an unreadable picture stops the backup`() = runBlocking {
        val page = picture("x")
        papers.save(license(page))
        File(folder.root, "pages/$page").writeBytes(ByteArray(40))
        assertTrue(refused { backUp() }.contains("cannot be opened"))
    }

    @Test
    fun `deleting everything removes the files`() = runBlocking {
        papers.save(license(picture("x")))
        papers.deleteAll()
        assertEquals(emptySet<String>(), vault.names())
        assertArrayEquals(emptyArray<Paper>(), papers.read().toTypedArray())
        assertEquals(LocalDate.of(2026, 12, 26), clock.today())
    }
}
