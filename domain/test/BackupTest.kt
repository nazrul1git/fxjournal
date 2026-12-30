import com.nazrul.fxjournal.domain.backup.*
import com.nazrul.fxjournal.domain.data.LocalJournalRepository
import com.nazrul.fxjournal.domain.repository.DataGroup
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class BackupTest {
    private var clock = 1_770_000_000_000L

    private class Device(val repository: LocalJournalRepository, val manager: BackupManager)

    private fun device(name: String): Device {
        val store = MemoryStore()
        val repository = LocalJournalRepository(store)
        return Device(repository, BackupManager(repository, store, name) { clock++ })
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

    @Test fun keepsTheLastThreeSnapshotsAndRestores() = runTest {
        val phone = device("phone")
        phone.manager.run()
        assertEquals(0, phone.manager.status.value.snapshots.size)
        repeat(12) {
            phone.repository.saveAccount(usd.copy(name = "A$it"))
            phone.manager.run()
            phone.manager.run()
        }
        assertEquals(3, phone.manager.status.value.snapshots.size)

        phone.manager.restore(phone.manager.status.value.snapshots.last())
        assertEquals("A9", phone.repository.data.value.accounts.single().name)
    }

    @Test fun deletesAllButTheLatestSnapshot() = runTest {
        val phone = device("phone")
        repeat(3) {
            phone.repository.saveAccount(usd.copy(name = "A$it"))
            phone.manager.run()
        }
        phone.manager.deleteOlderSnapshots()
        assertEquals("A2", phone.manager.status.value.snapshots.single().data.accounts.single().name)
    }

    @Test fun resetSavesASnapshotFirst() = runTest {
        val phone = device("phone")
        phone.repository.saveAccount(usd)
        phone.repository.saveTrade(trade("5"))
        phone.manager.reset(DataGroup.TRADES)
        assertEquals(0, phone.repository.data.value.trades.size)
        assertEquals(1, phone.manager.status.value.snapshots.first().data.trades.size)
    }
}
