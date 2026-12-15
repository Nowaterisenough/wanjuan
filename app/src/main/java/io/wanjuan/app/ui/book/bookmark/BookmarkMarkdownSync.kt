package io.wanjuan.app.ui.book.bookmark

import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.Mutex
import java.security.MessageDigest
import io.wanjuan.app.help.book.ExportFiles
import io.wanjuan.app.R
import android.content.Context
import android.net.Uri
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Bookmark
import io.wanjuan.app.utils.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import splitties.init.appCtx

internal object BookmarkMarkdownSync {
    private val prefs by lazy { appCtx.getSharedPreferences("bookmarkMarkdown", Context.MODE_PRIVATE) }
    private val folders by lazy { MutableStateFlow(prefs.getString("folder", null)) }
    val enabled get() = folders.value != null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var observer: Job? = null

    @Synchronized fun start() {
        if (observer?.isActive == true) return
        observer = scope.launch {
            folders.collectLatest { folder ->
                if (folder == null) return@collectLatest
                appDb.bookmarkDao.flowAll().collect { bookmarks ->
                    try {
                        update(Uri.parse(folder), bookmarks)
                    } catch (error: Exception) {
                        currentCoroutineContext().ensureActive()
                        AppLog.put("自动更新 Markdown 摘录失败", error, true)
                    }
                }
            }
        }
    }

    fun select(uri: Uri?) {
        prefs.edit().putString("folder", uri?.toString()).apply()
        folders.value = uri?.toString()
        start()
    }

    private val writes = Mutex()

    private fun digest(text: String) = MessageDigest.getInstance("SHA-256")
        .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    // A marker identifies the book, but only a matching last-write digest permits replacement.
    internal suspend fun update(uri: Uri, bookmarks: List<Bookmark>) = writes.withLock {
        val folder = FileDoc.fromUri(uri, true).createFolderIfNotExist("万卷摘录")
        val ledger = "files-" + MD5Utils.md5Encode(uri.toString())
        val previous = prefs.getStringSet(ledger, emptySet()).orEmpty()
        val current = mutableSetOf<String>()
        val changes = prefs.edit()
        val files = checkNotNull(folder.list()).associateBy { it.name }
        var conflict = false
        for ((book, notes) in BookmarkExport.groups(bookmarks)) {
            currentCoroutineContext().ensureActive()
            val id = MD5Utils.md5Encode(GSON.toJson(listOf(book.first, book.second)))
            val title = book.first.replace(Regex("""[\\/:*?"<>|\p{Cntrl}]"""), "_").take(48).ifBlank { "摘录" }
            val marker = "<!-- wanjuan-bookmarks:$id -->"
            val text = BookmarkExport.markdown(book, notes, marker)
            val base = "$title-${id.take(12)}.md"
            val last = prefs.getString("$ledger/book/$id", null)?.takeIf { it in previous } ?: base
            val existing = files[last]
            val old = existing?.readText()
            val known = prefs.getString("$ledger/hash/$last", null)
            val edited = old != null && (last !in previous || !old.startsWith(marker + "\n") ||
                (known == null && old != text) || (known != null && digest(old) != known))
            // Use bounded names on document providers instead of appending a timestamp on every edit.
            val name = when {
                !edited && old == text -> last
                !edited && !folder.isContentScheme -> last
                base !in files -> base
                else -> generateSequence(1) { it + 1 }.map { "$title-副本$it-${id.take(12)}.md" }
                    .first { it !in files && it !in current }
            }
            if (edited) conflict = true
            val actual = if (!edited && old == text) name else {
                val written = ExportFiles.save(folder, name) { it.write(text.toByteArray()) }
                check(written.readText() == text)
                written.name
            }
            changes.putString("$ledger/book/$id", actual)
            changes.putString("$ledger/hash/$actual", digest(text))
            current.add(actual)
        }
        for (name in previous - current) {
            currentCoroutineContext().ensureActive()
            val known = prefs.getString("$ledger/hash/$name", null)
            val file = files[name]
            if (known != null && file != null) {
                val old = file.readText()
                if (old.startsWith("<!-- wanjuan-bookmarks:") && digest(old) == known) file.delete()
            }
            changes.remove("$ledger/hash/$name")
        }
        changes.putStringSet(ledger, current).apply()
        if (conflict) appCtx.toastOnUi(R.string.mark_conflict)
    }
}
