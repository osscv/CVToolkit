package cv.toolkit.device

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class StorageTest {
    @get:Rule
    val folder = TemporaryFolder()

    @Test
    fun systemIsWhatAppsCannotUse() {
        val storage = splitStorage(Space(total = 100, available = 40), physical = 128)
        assertEquals(InternalStorage(total = 128, system = 28, used = 60, free = 40), storage)
        assertEquals(68, storage.takenPercent)
    }

    @Test
    fun withoutThePhysicalSizeTheSharedPartIsAllThereIs() {
        assertEquals(InternalStorage(100, 0, 60, 40), splitStorage(Space(100, 40), null))
        assertEquals(InternalStorage(100, 0, 60, 40), splitStorage(Space(100, 40), 90))
    }

    @Test
    fun folderSizeIncludesSubfolders() = runBlocking {
        folder.newFile("a").writeBytes(ByteArray(10))
        folder.newFolder("b", "c").resolve("d").writeBytes(ByteArray(5))
        assertEquals(15L, folderBytes(folder.root))
        assertEquals(0L, folderBytes(folder.root.resolve("missing")))
    }
}
