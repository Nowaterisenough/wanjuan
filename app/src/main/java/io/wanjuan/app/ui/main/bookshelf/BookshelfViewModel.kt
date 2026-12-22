package io.wanjuan.app.ui.main.bookshelf

import android.app.Application
import androidx.lifecycle.MutableLiveData
import com.google.gson.stream.JsonWriter
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseViewModel
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.BookSourcePart
import io.wanjuan.app.exception.NoStackTraceException
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.coroutine.Coroutine
import io.wanjuan.app.help.http.decompressed
import io.wanjuan.app.help.http.newCallResponseBody
import io.wanjuan.app.help.http.okHttpClient
import io.wanjuan.app.help.http.text
import io.wanjuan.app.model.analyzeRule.AnalyzeUrl
import io.wanjuan.app.model.webBook.WebBook
import io.wanjuan.app.utils.FileUtils
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.NetworkUtils
import com.google.gson.JsonParser
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.help.book.BookTagHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import io.wanjuan.app.utils.fromJsonObject
import io.wanjuan.app.utils.isAbsUrl
import io.wanjuan.app.utils.isJsonArray
import io.wanjuan.app.utils.printOnDebug
import io.wanjuan.app.utils.toastOnUi
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter

class BookshelfViewModel(application: Application) : BaseViewModel(application) {
    val addBookProgressLiveData = MutableLiveData(-1)
    var addBookJob: Coroutine<*>? = null

    fun addBookByUrl(bookUrls: String) {
        var successCount = 0
        addBookJob = execute {
            val hasBookUrlPattern: List<BookSourcePart> by lazy {
                appDb.bookSourceDao.hasBookUrlPattern
            }
            val urls = bookUrls.split("\n")
            for (url in urls) {
                val bookUrl = url.trim()
                if (bookUrl.isEmpty()) continue
                if (appDb.bookDao.getBook(bookUrl) != null) {
                    successCount++
                    continue
                }
                val baseUrl = NetworkUtils.getBaseUrl(bookUrl) ?: continue
                var source: BookSource? = null
                val urlMatcher = AnalyzeUrl.paramPattern.matcher(bookUrl)
                if (urlMatcher.find()) { //指定书源
                    val origin = GSON.fromJsonObject<AnalyzeUrl.UrlOption>(
                        bookUrl.substring(urlMatcher.end())
                    ).getOrNull()?.getOrigin()
                    try {
                        origin?.let {
                            appDb.bookSourceDao.getBookSource(it)?.let { bs ->
                                if (bookUrl.matches(bs.bookUrlPattern!!.toRegex())) {
                                    source = bs
                                }
                            }
                        }
                    } catch (_: Exception) {
                    }
                }
                if (source == null) { //根据域名找书源
                    source = appDb.bookSourceDao.getBookSourceAddBook(baseUrl)
                }
                if (source == null) {
                    for (bookSource in hasBookUrlPattern) { //在所有启用的书源中查找
                        try {
                            val bs = bookSource.getBookSource()!!
                            if (bookUrl.matches(bs.bookUrlPattern!!.toRegex())) {
                                source = bs
                                break
                            }
                        } catch (_: Exception) {
                        }
                    }
                }
                val bookSource = source ?: continue
                val book = Book(
                    bookUrl = bookUrl,
                    origin = bookSource.bookSourceUrl,
                    originName = bookSource.bookSourceName
                )
                kotlin.runCatching {
                    WebBook.getBookInfoAwait(bookSource, book)
                }.onSuccess {
                    val dbBook = appDb.bookDao.getBook(it.name, it.author)
                    if (dbBook != null) {
                        val toc = WebBook.getChapterListAwait(bookSource, it).getOrThrow()
                        dbBook.migrateTo(it, toc)
                        appDb.bookDao.insert(it)
                        appDb.bookChapterDao.insert(*toc.toTypedArray())
                    } else {
                        it.order = appDb.bookDao.minOrder - 1
                        it.save()
                    }
                    successCount++
                    addBookProgressLiveData.postValue(successCount)
                }
            }
        }.onSuccess {
            if (successCount > 0) {
                context.toastOnUi(R.string.success)
            } else {
                context.toastOnUi("添加网址失败")
            }
        }.onError {
            AppLog.put("添加网址出错\n${it.localizedMessage}", it, true)
        }.onFinally {
            addBookProgressLiveData.postValue(-1)
        }
    }

    fun exportBookshelf(books: List<Book>?, success: (file: File) -> Unit) {
        execute {
            books?.let {
                val path = "${context.filesDir}/books.json"
                FileUtils.delete(path)
                val file = FileUtils.createFileWithReplace(path)
                FileOutputStream(file).use { out ->
                    val writer = JsonWriter(OutputStreamWriter(out, "UTF-8"))
                    writer.setIndent("  ")
                    writer.beginArray()
                    books.forEach {
                        val bookMap = hashMapOf<String, Any?>()
                        val names = appDb.bookGroupDao.getGroupNames(it.group)
                        bookMap["groups"] = names
                        bookMap["group"] = names.firstOrNull()
                        bookMap["tag"] = it.customTag
                        bookMap["title"] = it.name
                        bookMap["name"] = it.name
                        bookMap["author"] = it.author
                        bookMap["intro"] = it.getDisplayIntro()
                        GSON.toJson(bookMap, bookMap::class.java, writer)
                    }
                    writer.endArray()
                    writer.close()
                }
                file
            } ?: throw NoStackTraceException("书籍不能为空")
        }.onSuccess {
            success(it)
        }.onError {
            context.toastOnUi("导出书籍出错\n${it.localizedMessage}")
        }
    }

    fun importBookshelf(str: String, groupId: Long) {
        execute {
            val text = str.trim()
            when {
                text.isAbsUrl() -> {
                    okHttpClient.newCallResponseBody {
                        url(text)
                    }.decompressed().text().let {
                        importBookshelf(it, groupId)
                    }
                }

                text.isJsonArray() -> {
                    importBookshelfByJson(text, groupId)
                }

                else -> {
                    throw NoStackTraceException("格式不对")
                }
            }
        }.onError {
            context.toastOnUi(it.localizedMessage ?: "ERROR")
        }
    }

    private fun importBookshelfByJson(json: String, groupId: Long) {
        execute {
            val sources = appDb.bookSourceDao.allEnabledPart
            val semaphore = Semaphore(AppConfig.threadCount.coerceAtLeast(1))
            val entries = JsonParser.parseString(json).asJsonArray
            require(entries.size() > 0) { "书单为空" }
            val results = coroutineScope {
                entries.map { row -> async {
                    semaphore.withPermit {
                        try {
                            val item = row.asJsonObject
                            fun field(key: String) = item[key]?.takeIf { it.isJsonPrimitive }?.asString?.trim().orEmpty()
                            val name = field("name").ifEmpty { field("title") }
                            val author = field("author")
                            require(name.isNotBlank())
                            val names = item["groups"]?.takeIf { it.isJsonArray }?.asJsonArray
                                ?.mapNotNull { it.takeIf { it.isJsonPrimitive }?.asString?.trim() }
                                .orEmpty().plus(field("group")).filter { it.isNotBlank() }.distinct()
                            val existing = appDb.bookDao.getBook(name, author)
                            val candidate = existing ?: sources.firstNotNullOfOrNull { entry ->
                                val source = entry.getBookSource() ?: return@firstNotNullOfOrNull null
                                WebBook.preciseSearchAwait(source, name, author).getOrNull()
                            } ?: return@withPermit ImportResult.FAILED
                            saveEntry(candidate, names, groupId, field("tag").ifBlank { field("customTag") })
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            ImportResult.FAILED
                        }
                    }
                } }.awaitAll()
            }
            val counts = results.groupingBy { it }.eachCount()
            ImportResult.entries.mapNotNull { key -> counts[key]?.let { "${key.label} $it" } }.joinToString(" · ")
        }.onSuccess { summary ->
            context.toastOnUi(summary)
        }.onError {
            context.toastOnUi("无法读取书单，请检查文件格式")
        }
    }

    private enum class ImportResult(val label: String) {
        ADDED("已加入"), MERGED("已合并"), EXISTING("已存在"), FAILED("失败")
    }

    private fun saveEntry(candidate: Book, names: List<String>, target: Long, tags: String): ImportResult {
        var result = ImportResult.FAILED
        appDb.runInTransaction {
            val dao = appDb.bookDao
            val groups = appDb.bookGroupDao
            val previous = dao.getBook(candidate.name, candidate.author)
            val book = previous ?: candidate
            var mask = book.group or target.coerceAtLeast(0)
            for (name in names) {
                val group = groups.getByName(name)?.takeIf { it.groupId > 0 } ?: run {
                    require(groups.canAddGroup)
                    val id = groups.getUnusedId()
                    require(id > 0)
                    dao.removeGroup(id)
                    BookGroup(groupId = id, groupName = name, order = groups.maxOrder + 1)
                        .also { groups.insert(it) }
                }
                mask = mask or group.groupId
            }
            val merged = if (tags.isBlank()) book.customTag else
                BookTagHelper.join(BookTagHelper.parse(book.customTag) + BookTagHelper.parse(tags))
            result = when {
                previous == null -> ImportResult.ADDED
                mask != book.group || merged != book.customTag -> ImportResult.MERGED
                else -> ImportResult.EXISTING
            }
            if (result != ImportResult.EXISTING) {
                book.group = mask
                book.customTag = merged
                book.save()
            }
        }
        return result
    }
}
