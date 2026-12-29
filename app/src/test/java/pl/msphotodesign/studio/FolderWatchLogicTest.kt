package pl.msphotodesign.studio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import pl.msphotodesign.studio.importer.FolderEntry
import pl.msphotodesign.studio.importer.FolderWatchLogic

class FolderWatchLogicTest {
    private fun e(name: String, size: Long = 1000, mod: Long = 1) = FolderEntry("id/$name", name, size, mod)

    @Test fun existingFilesAreBaselineNotImportedAutomatically() {
        val l = FolderWatchLogic()
        assertTrue(l.poll(listOf(e("A.jpg"), e("B.jpg"))) { false }.isEmpty())
        assertTrue(l.poll(listOf(e("A.jpg"), e("B.jpg"))) { false }.isEmpty())
    }

    @Test fun manualImportStillSeesBaselineFiles() { // błąd z wersji 1: auto-import "zjadał" pliki dla importu ręcznego
        val all = listOf(e("A.jpg", mod = 1), e("B.jpg", mod = 2), e("C.jpg", mod = 3))
        val got = FolderWatchLogic.manual(all, { false }, 2)
        assertEquals(listOf("B.jpg", "C.jpg"), got.map { it.name })
        assertTrue(FolderWatchLogic.manual(all, { it == all[1].key || it == all[2].key }, 5).map { it.name } == listOf("A.jpg"))
    }

    @Test fun newFileIsReturnedOnlyAfterItStopsGrowing() {
        val l = FolderWatchLogic()
        l.poll(emptyList()) { false }
        assertTrue(l.poll(listOf(e("N.jpg", size = 100))) { false }.isEmpty())   // pierwszy raz
        assertTrue(l.poll(listOf(e("N.jpg", size = 500))) { false }.isEmpty())   // nadal rośnie
        val ready = l.poll(listOf(e("N.jpg", size = 500))) { false }              // stabilny
        assertEquals(listOf("N.jpg"), ready.map { it.name })
    }

    @Test fun importedFileIsNotReturnedAgain() {
        val l = FolderWatchLogic()
        l.poll(emptyList()) { false }
        val f = e("N.jpg")
        l.poll(listOf(f)) { false }
        assertEquals(1, l.poll(listOf(f)) { false }.size)
        assertTrue(l.poll(listOf(f)) { it == f.key }.isEmpty())
    }

    @Test fun failedCopyIsRetriedThenGivenUp() {
        val l = FolderWatchLogic()
        l.poll(emptyList()) { false }
        val f = e("N.jpg")
        l.poll(listOf(f)) { false }
        var attempts = 0
        repeat(20) { l.poll(listOf(f)) { false }.forEach { attempts++; l.failed(it) } }
        assertEquals(FolderWatchLogic.MAX_RETRIES, attempts)
    }

    @Test fun providerWithoutSizeStillWorks() { // rozmiar 0 = nieznany
        val l = FolderWatchLogic()
        l.poll(emptyList()) { false }
        val f = e("N.jpg", size = 0, mod = 5)
        l.poll(listOf(f)) { false }
        assertEquals(1, l.poll(listOf(f)) { false }.size)
    }

    @Test fun rawIsSkippedWhenJpgWithSameNameExists() {
        val r = FolderWatchLogic.preferJpg(listOf(e("IMG_1.CR3"), e("IMG_1.JPG"), e("IMG_2.CR3")))
        assertEquals(listOf("IMG_1.JPG", "IMG_2.CR3"), r.map { it.name })
    }
}
