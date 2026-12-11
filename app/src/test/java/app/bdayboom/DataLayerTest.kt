package app.bdayboom

import app.bdayboom.data.AppSettings
import app.bdayboom.data.Backup
import app.bdayboom.data.BackupException
import app.bdayboom.data.BackupSettings
import app.bdayboom.data.ContactBirthday
import app.bdayboom.data.EntryType
import app.bdayboom.data.Feb29Rule
import app.bdayboom.data.Person
import app.bdayboom.data.Repository
import app.bdayboom.data.db.AppDatabase
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Data layer against real SQLite (in memory), the same schema and queries the app ships. */
class DataLayerTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var db: AppDatabase
    private lateinit var repo: Repository
    private lateinit var backup: Backup
    private var changes = 0
    private val settings = object : BackupSettings {
        var s = AppSettings()
        override fun now() = s
        override fun restore(hour: Int?, minute: Int, feb29: Feb29Rule?, wishes: List<String>) {
            s = s.copy(
                reminderHour = hour ?: s.reminderHour, reminderMinute = if (hour != null) minute else s.reminderMinute, feb29 = feb29 ?: s.feb29,
                myWishes = (s.myWishes + wishes).distinct(),
            )
        }
    }

    @Before fun setUp() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties().apply { put("foreign_keys", "true") })
        AppDatabase.Schema.create(driver)
        db = AppDatabase(driver)
        repo = Repository(db) { changes++ }
        backup = Backup(db, settings, tmp.newFolder("photos")) { changes++ }
    }

    private fun person(name: String, m: Int, d: Int, y: Int? = null, notes: String = "", group: String? = null) =
        Person("", EntryType.Birthday, name, m, d, y, group, notes, true)

    private fun contact(key: String, m: Int, d: Int, y: Int? = 1990) = ContactBirthday(key, "C $key", EntryType.Birthday, m, d, y)

    // F03-E1
    @Test fun reimportingContactsAddsNoDuplicates() = runBlocking {
        val found = listOf(contact("k1", 5, 12), contact("k2", 8, 23, null))
        repo.importContacts(found)
        repo.importContacts(found)
        assertEquals(2, repo.peopleNow().size)
    }

    // F03-E2
    @Test fun changedContactDateUpdatesButKeepsNotesAndGroup() = runBlocking {
        repo.importContacts(listOf(contact("k1", 5, 12)))
        val p = repo.peopleNow().single()
        repo.save(p.copy(notes = "loves tea", groupId = "grp-family"))
        repo.importContacts(listOf(contact("k1", 6, 15)))
        val after = repo.peopleNow().single()
        assertEquals(6 to 15, after.month to after.day)
        assertEquals("loves tea", after.notes)
        assertEquals("grp-family", after.groupId)
    }

    @Test fun groupsRenameRefusesDuplicatesAndDeleteKeepsThePeople() = runBlocking {
        repo.save(person("Asha", 3, 11, group = "grp-family"))
        assertFalse(repo.renameGroup("grp-family", "friends")) // case-insensitive clash with "Friends"
        assertTrue(repo.renameGroup("grp-family", "Home"))
        repo.deleteGroup("grp-family")
        assertNull(repo.peopleNow().single().groupId)
    }

    // F07-E2: a removed person no longer feeds the reminder engine
    @Test fun softDeletedPeopleAreNotScheduled() = runBlocking {
        val id = repo.save(person("Gone", 10, 30))
        repo.softDelete(id)
        assertTrue(repo.peopleNow().isEmpty())
        repo.undoDelete(id)
        assertEquals(1, repo.peopleNow().size)
    }

    // reminders fire once per (person, occurrence, offset)
    @Test fun markFiredIsIdempotent() = runBlocking {
        val id = repo.save(person("Once", 10, 30))
        assertTrue(repo.markFiredNow(id, "2026-10-30", 0))
        assertFalse(repo.markFiredNow(id, "2026-10-30", 0))
        assertTrue(repo.markFiredNow(id, "2026-10-30", 1))
    }

    // Partners: one shared anniversary, kept on both cards, shown and reminded once
    @Test fun partnersShareOneSecondDateAndShowOnce() = runBlocking {
        val neeraj = repo.save(person("Neeraj", 3, 4, 1992))
        val sakshi = repo.save(person("Sakshi", 9, 12, 1994))
        val n = repo.peopleNow().first { it.id == neeraj }
        repo.save(n.copy(secondLabel = "Anniversary", secondMonth = 2, secondDay = 14, secondYear = 2020, partnerId = sakshi))

        val s = repo.peopleNow().first { it.id == sakshi }
        assertEquals(neeraj, s.partnerId)
        assertEquals(Triple(2, 14, 2020), Triple(s.secondMonth, s.secondDay, s.secondYear))

        val merged = app.bdayboom.data.Couples.merge(repo.peopleNow())
        val withDate = merged.filter { it.secondMonth != null }
        assertEquals(1, withDate.size)
        assertEquals("Neeraj & Sakshi", withDate.single().coupleName)
        val onTheDay = app.bdayboom.reminders.ReminderEngine.onTheDay(
            merged, java.time.LocalTime.of(9, 0), Feb29Rule.Feb28, java.time.LocalDateTime.of(2027, 2, 14, 10, 0),
        )
        assertEquals(1, onTheDay.size)

        // Editing from Sakshi's card moves the date on both
        repo.save(s.copy(secondDay = 15))
        assertEquals(15, repo.peopleNow().first { it.id == neeraj }.secondDay)

        // The link survives a backup
        val bytes = backupBytes()
        repo.deleteAllNow()
        backup.restore(ByteArrayInputStream(bytes), replace = true)
        assertEquals(sakshi, repo.peopleNow().first { it.id == neeraj }.partnerId)
    }

    @Test fun removingTheSharedDateRemovesItFromBothAndSwitchingKeepsTheOldCopy() = runBlocking {
        val a = repo.save(person("A", 1, 1))
        val b = repo.save(person("B", 2, 2))
        val c = repo.save(person("C", 3, 3))
        fun get(id: String) = repo.peopleNow().first { it.id == id }
        repo.save(get(a).copy(secondLabel = "Anniversary", secondMonth = 6, secondDay = 6, partnerId = b))

        // Switching A's partner to C: B is unlinked but keeps its date
        repo.save(get(a).copy(partnerId = c))
        assertNull(get(b).partnerId)
        assertEquals(6, get(b).secondMonth)
        assertEquals(a, get(c).partnerId)

        // Removing the date on C removes it from A too
        repo.save(get(c).copy(secondLabel = null, secondMonth = null, secondDay = null, secondYear = null, partnerId = null))
        assertNull(get(a).secondMonth)
        assertNull(get(a).partnerId)
    }

    @Test fun oldDatabaseGainsThePartnerColumn() {
        val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, Properties())
        AppDatabase.Schema.create(driver)
        driver.execute(null, "ALTER TABLE entry DROP COLUMN partner_id", 0) // as v0.1.8 left it
        AppDatabase.Schema.migrate(driver, 1, AppDatabase.Schema.version)
        val r = Repository(AppDatabase(driver)) {}
        runBlocking { r.save(person("Old", 4, 4)) }
        assertNull(r.peopleNow().single().partnerId)
    }

    private fun backupBytes(): ByteArray = ByteArrayOutputStream().also { backup.write(it, "test") }.toByteArray()

    // F08-H1
    @Test fun replaceRestoreRoundTripsPeopleAndSettings() = runBlocking {
        repo.save(person("Zoë 🎂 Ñandú", 2, 29, null, notes = "leap"))
        repo.save(person("Asha", 1, 5, 1990))
        repo.setOffset(7, true)
        settings.s = settings.s.copy(reminderHour = 8, reminderMinute = 15, myWishes = listOf("Have a great one, {name}!"))
        val bytes = backupBytes()

        repo.deleteAllNow()
        settings.s = AppSettings()
        val r = backup.restore(ByteArrayInputStream(bytes), replace = true)

        assertEquals(2, r.added)
        assertEquals(setOf("Zoë 🎂 Ñandú", "Asha"), repo.peopleNow().map { it.name }.toSet())
        assertEquals("leap", repo.peopleNow().first { it.day == 29 }.notes)
        assertEquals(listOf(0, 7), repo.offsetsNow())
        assertEquals(8 to 15, settings.s.reminderHour to settings.s.reminderMinute)
        assertEquals(listOf("Have a great one, {name}!"), settings.s.myWishes)
    }

    // F08-E1
    @Test fun addRestoreTwiceAddsNoDuplicates() = runBlocking {
        repo.save(person("Asha", 1, 5))
        val bytes = backupBytes()
        assertEquals(0, backup.restore(ByteArrayInputStream(bytes), replace = false).added)
        assertEquals(1, repo.peopleNow().size)
    }

    // F08-E2: found on device earlier (3 duplicate notifications); keep it fixed
    @Test fun replaceRestoreKeepsAlreadyNotifiedRows() = runBlocking {
        val id = repo.save(person("Today", 10, 30))
        repo.markFiredNow(id, "2026-10-30", 0)
        backup.restore(ByteArrayInputStream(backupBytes()), replace = true)
        assertFalse("would notify again", repo.markFiredNow(id, "2026-10-30", 0))
    }

    private fun zipOf(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray()); z.closeEntry() } }
    }.toByteArray()

    // F08-N1
    @Test fun badFilesAreRefusedAndTheListIsUntouched() = runBlocking {
        repo.save(person("Keep me", 3, 3))
        val bad = listOf(
            zipOf("notes.txt" to "hello"), // not a backup
            zipOf("backup.json" to "{ broken"), // damaged
            zipOf("backup.json" to """{"format":"birthdays-backup","schema_version":99,"entries":[]}"""), // newer app
            "not even a zip".toByteArray(),
        )
        for (b in bad) {
            try {
                backup.restore(ByteArrayInputStream(b), replace = true)
                throw AssertionError("restore should have refused this file")
            } catch (e: BackupException) { /* refused, as it should be */ }
        }
        assertEquals(listOf("Keep me"), repo.peopleNow().map { it.name })
    }

    // BUG-001: before restoring, show what's in the file so the wrong backup isn't picked by accident
    @Test fun previewShowsWhatsInsideWithoutChangingAnything() = runBlocking {
        repo.save(person("A", 1, 1))
        repo.save(person("B", 2, 2))
        val bytes = backupBytes()
        repo.save(person("C", 3, 3))

        val p = backup.preview(ByteArrayInputStream(bytes))

        assertEquals(2, p.people)
        assertEquals(0, p.photos)
        assertTrue(p.exportedAt.startsWith("20"))
        assertEquals(3, repo.peopleNow().size) // nothing changed
    }
}
