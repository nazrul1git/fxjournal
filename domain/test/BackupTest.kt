import com.nazrul.fxjournal.domain.backup.*
import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.repository.DataGroup
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeDrive : DriveRemote {
    val files = mutableListOf<Pair<RemoteBackup, String>>()
    override var hasToken = false
    var failing = false
    private var next = 0
    override suspend fun signIn(clientId: String) { hasToken = true }
    override fun signOut() { hasToken = false }
    override suspend fun list() = files.map { it.first }
    override suspend fun upload(info: RemoteBackup, content: String) {
        if (failing) error("offline")
        files.add(info.copy(id = "f${next++}") to content)
    }
    override suspend fun download(id: String) = files.first { it.first.id == id }.second
    override suspend fun delete(id: String) { files.removeAll { it.first.id == id } }
}

private class MemoryPreferences : Preferences {
    private val values = mutableMapOf<String, String>()
    override fun get(key: String) = values[key]
    override fun set(key: String, value: String?) { if (value == null) values.remove(key) else values[key] = value }
}

class BackupTest {
    private var clock = 1_770_000_000_000L
    private val drive = FakeDrive()

    private class Device(val repository: LocalJournalRepository, val manager: BackupManager)

    private fun device(name: String): Device {
        val store = MemoryStore()
        val repository = LocalJournalRepository(store)
        return Device(repository, BackupManager(repository, store, drive, MemoryPreferences(), name, { clock++ }, { name }))
    }

    @Test fun knownHash() {
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256("abc"))
    }

    @Test fun codecRejectsDamage() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        val text = encodeBackup(phone.repository.data.value, 1, "phone")
        assertEquals(phone.repository.data.value, decodeBackup(text).data)
        assertFailsWith<BadBackupException> { decodeBackup(text.replace("Main", "Mine")) }
    }

    @Test fun emptyDataIsNeverUploaded() = runTest {
        val phone = device("phone")
        phone.manager.signIn("id")
        assertEquals(0, drive.files.size)
    }

    @Test fun uploadsOnceUntilSomethingChanges() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        phone.manager.signIn("id")
        phone.manager.run()
        assertEquals(1, drive.files.size)
        assertEquals(1, phone.manager.status.value.snapshots.size)
    }

    @Test fun failureStaysPending() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        drive.failing = true
        phone.manager.signIn("id")
        assertTrue(phone.manager.status.value.pending)
        assertNull(phone.manager.status.value.lastBackupAt)
        assertNotNull(phone.manager.status.value.error)
    }

    @Test fun secondDeviceMustChoose() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        phone.manager.signIn("id")

        val laptop = device("laptop")
        laptop.manager.signIn("id")
        val conflict = assertNotNull(laptop.manager.status.value.conflict)
        assertEquals(1, drive.files.size)

        laptop.manager.restore(laptop.manager.fetch(conflict), conflict)
        assertEquals(phone.repository.data.value.accounts, laptop.repository.data.value.accounts)

        laptop.repository.saveAccount(cent)
        laptop.manager.run()
        assertEquals(2, drive.files.size)

        phone.manager.run()
        assertNotNull(phone.manager.status.value.conflict)
        phone.manager.keepDeviceData()
        assertNull(phone.manager.status.value.conflict)
        assertEquals(3, drive.files.size)
    }

    @Test fun resetSavesASnapshotFirst() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        phone.repository.saveTrade(trade("5"))
        phone.manager.reset(DataGroup.TRADES)
        assertEquals(0, phone.repository.data.value.trades.size)
        assertEquals(1, phone.manager.status.value.snapshots.first().data.trades.size)
    }

    @Test fun retentionKeepsLatestAndDaily() {
        val day = 86_400_000L
        val now = 100 * day
        val times = (0 until 25).map { now - it } + (1..40).map { now - it * day }
        val kept = times - backupsToDelete(times, now, { it }).toSet()
        assertTrue(kept.containsAll((0 until 20).map { now - it }))
        assertTrue(now - 29 * day in kept)
        assertTrue(now - 30 * day !in kept)
    }
}
