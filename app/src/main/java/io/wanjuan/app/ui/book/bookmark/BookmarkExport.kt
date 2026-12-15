package io.wanjuan.app.ui.book.bookmark

import android.net.Uri
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.help.book.ExportFiles
import io.wanjuan.app.utils.FileDoc
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.writeToOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object BookmarkExport {
    fun groups(notes: List<Bookmark>) = notes.groupBy { it.bookName to it.bookAuthor }
        .mapValues { (_, entries) ->
            entries.sortedWith(compareBy(Bookmark::chapterIndex, Bookmark::chapterPos, Bookmark::time))
        }

    fun markdown(book: Pair<String, String>, notes: List<Bookmark>, marker: String? = null): String = buildString {
        if (marker == null) {
            appendLine("## " + listOf(book.first, book.second).filter { it.isNotBlank() }.joinToString(" "))
            appendLine()
        } else {
            appendLine(marker)
            appendLine("# ${book.first}")
            appendLine(book.second)
        }
        for (note in notes) {
            if (marker == null) {
                appendLine("#### ${note.chapterName}\n")
                appendLine("###### 原文\n ${note.bookText}\n")
                appendLine("###### 摘要\n ${note.content}\n")
            } else {
                appendLine()
                appendLine("## ${note.chapterName}\n")
                note.bookText.lineSequence().forEach { appendLine("> $it") }
                appendLine()
                appendLine(note.content)
            }
        }
    }

    suspend fun save(directory: Uri, notes: List<Bookmark>, asMarkdown: Boolean, book: Pair<String, String>? = null) {
        val suffix = if (asMarkdown) "md" else "json"
        val label = book?.let { "${it.first} ${it.second}".trim().replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").take(70) }
            ?: SimpleDateFormat("yyMMddHHmmssSSS", Locale.ROOT).format(Date())
        val grouped = groups(notes)
        ExportFiles.save(FileDoc.fromUri(directory, true), "bookmark-$label.$suffix") { out ->
            if (asMarkdown) {
                if (book != null) out.write(markdown(book, grouped[book].orEmpty()).toByteArray())
                else if (grouped.isEmpty()) out.write("# 书签\n".toByteArray())
                else grouped.forEach { (key, entries) -> out.write(markdown(key, entries).toByteArray()) }
            } else {
                GSON.writeToOutputStream(out, grouped.values.flatten())
            }
        }
    }
}
