package io.wanjuan.app.ui.book.cache

import io.wanjuan.app.help.book.BookTagHelper
import io.wanjuan.app.help.book.ExportFiles
import io.wanjuan.app.utils.verificationField
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files

class TestExportBoundaries {
    @Test fun failedAndEmptyExportsPreserveOriginalAndRemoveStagingFiles() = runBlocking {
        val dir = Files.createTempDirectory("export-test").toFile()
        try {
            val old = File(dir, "book.txt").apply { writeText("old") }
            val failure = runCatching {
                ExportFiles.local(dir, old.name) { it.write(1); throw IOException("interrupted") }
            }
            assertTrue(failure.isFailure)
            assertEquals("old", old.readText())
            assertTrue(runCatching { ExportFiles.local(dir, old.name) { } }.isFailure)
            assertEquals("old", old.readText())
            assertTrue(runCatching { ExportFiles.local(dir, "../unsafe") { it.write(1) } }.isFailure)
            assertEquals(listOf(old), dir.listFiles()!!.toList())
            ExportFiles.local(dir, old.name) { it.write("complete".toByteArray()) }
            assertEquals("complete", old.readText())
            assertEquals(listOf(old), dir.listFiles()!!.toList())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun invalidRangesDoNotEnterTheExportQueue() {
        assertTrue(verificationField("1-5,8,10-18"))
        for (entry in listOf("0", "2-1", "1,0", "1-", "1,9-3", "999999999999")) {
            assertFalse(entry, verificationField(entry))
        }
    }

    @Test fun configuredTagsDoNotHideNewBookTags() {
        val configured = listOf("待读", "AI")
        val assigned = listOf("科幻", "ai", "待读", "已读")
        assertEquals(listOf("待读", "AI", "已读", "科幻"), BookTagHelper.merge(configured, assigned))
        assertEquals(listOf("待读", "科幻"), BookTagHelper.merge(configured, assigned, setOf("ai", "已读")))
    }
}
