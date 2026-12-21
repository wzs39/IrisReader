package com.iris.reader.feature.notes.dictionary

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class EnglishMorphologyFallbackTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun generatesExpectedInflectionCandidates() {
        assertTrue(EnglishMorphologyFallback.generateCandidates("running").contains("run"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("studied").contains("study"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("boxes").contains("box"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("matrices").contains("matrix"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("happier").contains("happy"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("knives").contains("knife"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("went").contains("go"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("children").contains("child"))
        assertTrue(EnglishMorphologyFallback.generateCandidates("making").contains("make"))
    }

    @Test
    fun managerFallsBackToLemmaWhenInflectedWordMissing() = runTest {
        val storageRoot = tempFolder.newFolder("morph_storage")
        val srcDir = StarDictEngineTest.buildTestStarDictDir(
            folder = tempFolder.newFolder("morph_src"),
            bookName = "Morph Dict",
            entries = listOf(
                "matrix" to "array of numbers",
                "run" to "move swiftly",
                "study" to "devote time to learning",
            ),
        )
        val manager = StarDictManager(storageDirProvider = { storageRoot })
        manager.importFromDirectory(srcDir).getOrThrow()

        val runHits = manager.lookup("running")
        assertEquals(1, runHits.size)
        assertEquals("run", runHits[0].word)

        val matrixHits = manager.lookup("Matrices,")
        assertEquals(1, matrixHits.size)
        assertEquals("matrix", matrixHits[0].word)

        val studyHits = manager.lookup("studied")
        assertEquals(1, studyHits.size)
        assertEquals("study", studyHits[0].word)
    }
}
