package io.wanjuan.app.help.book

import android.content.Context
import io.wanjuan.app.R
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.FileDoc
import io.wanjuan.app.utils.HtmlFormatter
import io.wanjuan.app.utils.openOutputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import splitties.init.appCtx
import java.io.File
import java.io.IOException
import java.io.OutputStream

internal class TxtExportFormatter(
    private val book: Book,
    private val processor: ContentProcessor = ContentProcessor.get(book.name, book.origin)
) {
    private val useReplace = AppConfig.exportUseReplace && book.getUseReplaceRule()
    private val includeTitle = !AppConfig.exportNoChapterName

    fun header(context: Context) = listOf(
        book.name,
        context.getString(R.string.author_show, book.getRealAuthor()),
        context.getString(R.string.intro_show, "\n" + HtmlFormatter.format(book.getDisplayIntro()))
    ).joinToString("\n")

    fun chapter(chapter: BookChapter, text: String): String =
        "\n\n" + processor.getContent(book, chapter.copy(isVip = false), text,
            includeTitle = includeTitle, useReplace = useReplace, chineseConvert = false, reSegment = false)
}

internal object ExportFiles {
    private fun validate(name: String) {
        require(name.isNotBlank() && name != "." && name != ".." &&
            name.none { it == '/' || it == '\\' || it.isISOControl() }) { "Invalid export filename" }
    }

    // Generate a complete sibling first. Rename never needs a delete-before-write window.
    suspend fun local(directory: File, name: String, write: suspend (OutputStream) -> Unit): File {
        validate(name)
        val target = File(directory, name)
        val staged = stage(directory, write)
        try {
            currentCoroutineContext().ensureActive()
            if (!staged.renameTo(target)) throw IOException("Could not publish $name")
            return target
        } finally {
            staged.delete()
        }
    }

    private suspend fun stage(directory: File, write: suspend (OutputStream) -> Unit): File {
        val file = File.createTempFile(".wanjuan-", ".part", directory)
        try {
            file.outputStream().buffered().use { write(it) }
            if (file.length() == 0L) throw IOException("Empty export")
            return file
        } catch (e: Throwable) {
            file.delete()
            throw e
        }
    }

    suspend fun save(directory: FileDoc, name: String, write: suspend (OutputStream) -> Unit): FileDoc {
        validate(name)
        directory.asFile()?.let { return FileDoc.fromFile(local(it, name, write)) }
        // Document providers do not guarantee atomic replacement. Never open the old URI for writing.
        val parent = checkNotNull(directory.asDocumentFile())
        val staged = stage(appCtx.cacheDir, write)
        try {
            val original = parent.findFile(name)
            val target = if (original == null) name else
                name.substringBeforeLast('.') + " (" + System.currentTimeMillis() + ")." + name.substringAfterLast('.')
            val type = when (name.substringAfterLast('.').lowercase()) {
                "epub" -> "application/epub+zip"
                "json" -> "application/json"
                "md" -> "text/markdown"
                else -> "text/plain"
            }
            currentCoroutineContext().ensureActive()
            val doc = checkNotNull(parent.createFile(type, target))
            check(doc.uri != original?.uri)
            try {
                val result = FileDoc.fromDocumentFile(doc)
                result.openOutputStream().getOrThrow().use { output ->
                    staged.inputStream().use { input -> check(input.copyTo(output) == staged.length()) }
                }
                val length = doc.length()
                if (length > 0 && length != staged.length()) throw IOException("Incomplete export")
                return FileDoc.fromDocumentFile(doc)
            } catch (e: Throwable) {
                doc.delete()
                throw e
            }
        } finally {
            staged.delete()
        }
    }
}
