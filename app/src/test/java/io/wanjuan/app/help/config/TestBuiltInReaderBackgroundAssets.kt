package io.wanjuan.app.help.config

import io.wanjuan.app.ui.book.read.ReaderBackgrounds
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

class TestBuiltInReaderBackgroundAssets {

    @Test
    fun everyBundledBackgroundIsExposedInReaderSelector() {
        val backgroundNames = repoFile("app/src/main/assets/bg")
            .list()
            ?.toSet()
            .orEmpty()
        val selectable = ReaderBackgrounds.paper + ReaderBackgrounds.pictures
        assertEquals(selectable.size, selectable.distinct().size)
        assertEquals(backgroundNames, selectable.toSet())
    }

    private fun repoFile(path: String): File {
        return generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, path) }
            .firstOrNull { it.exists() }
            ?: error("$path not found")
    }
}
