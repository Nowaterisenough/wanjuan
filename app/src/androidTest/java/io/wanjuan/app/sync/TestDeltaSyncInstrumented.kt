package io.wanjuan.app.sync

import io.wanjuan.app.data.entities.ReadRecord
import io.wanjuan.app.data.entities.RssReadRecord
import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.wanjuan.app.constant.BookType
import io.wanjuan.app.data.AppDatabase
import io.wanjuan.app.data.DatabaseMigrations
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookGroup
import io.wanjuan.app.data.entities.BookSource
import io.wanjuan.app.data.entities.RssSource
import io.wanjuan.app.data.entities.RuleSub
import io.wanjuan.app.model.ReaderBookSession
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.sync.delta.*
import io.wanjuan.app.sync.remote.*
import io.wanjuan.app.sync.local.SyncDeltaPayloadStore
import io.wanjuan.app.sync.local.SyncDeltaPayloadCodec
import io.wanjuan.app.sync.local.SyncDeltaState
import io.wanjuan.app.sync.local.SyncDeltaCursor
import io.wanjuan.app.sync.model.SyncObjectType
import io.wanjuan.app.utils.GSON
import com.google.gson.JsonObject
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TestDeltaSyncInstrumented {
    private val replicas = arrayListOf<Replica>()
    private val remote = Remote()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @After fun close() { replicas.forEach { it.db.close() } }

    @Test fun reopeningTextInSameChapterUsesSyncedOffset() {
        val old = ReadBook.book
        val oldIndex = ReadBook.durChapterIndex
        val oldOffset = ReadBook.durChapterPos
        try {
            val book = Book(bookUrl = "fixture-reader", name = "Reader", durChapterIndex = 10, durChapterPos = 90)
            ReadBook.book = book.copy(durChapterPos = 20)
            ReadBook.durChapterIndex = 10
            ReadBook.durChapterPos = 20
            ReadBook.upData(book)
            assertEquals(90, ReadBook.durChapterPos)
        } finally {
            ReadBook.book = old
            ReadBook.durChapterIndex = oldIndex
            ReadBook.durChapterPos = oldOffset
        }
    }

    @Test fun queuedReaderSaveCannotReplaceSyncedProgressOrUnrelatedColumns() {
        val dao = replica().db.bookDao
        val cached = Book(bookUrl = "book", origin = "source", name = "Reader", durChapterIndex = 10,
            durChapterPos = 20, syncTime = 100, readConfig = Book.ReadConfig(pageAnim = 1))
        dao.insert(cached)
        val session = ReaderBookSession(cached)
        dao.update(cached.copy(durChapterPos = 90, syncTime = 200, customTag = "remote", totalChapterNum = 120,
            charset = "UTF-8", variable = "remote", readConfig = Book.ReadConfig(pageAnim = 2)))
        dao.touchRecentRead(cached.bookUrl, 300)
        session.save(dao)
        val synced = dao.getBook(cached.bookUrl)!!
        assertEquals(90, synced.durChapterPos)
        assertEquals(200L, synced.syncTime)
        assertEquals(2, synced.readConfig?.pageAnim)
        assertEquals("UTF-8", synced.charset)
        assertEquals("remote", synced.variable)
        cached.durChapterPos = 5 // intentional backward read after the sync
        cached.syncTime = 400
        cached.config.pageAnim = 3
        session.save(dao)
        val edited = dao.getBook(cached.bookUrl)!!
        assertEquals(5, edited.durChapterPos)
        assertEquals(3, edited.readConfig?.pageAnim)
        assertEquals("remote", edited.customTag)
        assertEquals(120, edited.totalChapterNum)
    }

    @Test fun finishedNewChaptersOverrideOlderPendingReadDuringBookshelfRefresh() = runBlocking {
        val a = replica(); val b = replica()
        val book = Book(bookUrl = "reading-book", origin = "source", name = "Read across devices",
            totalChapterNum = 100, durChapterIndex = 98, durChapterTitle = "Chapter 99", syncTime = 100)
        a.db.bookDao.insert(book); a.engine.flush(); b.engine.pull()
        val beforeRefresh = b.db.bookDao.getBook(book.bookUrl)!!
        b.db.bookDao.update(beforeRefresh.copy(durChapterIndex = 99, durChapterTitle = "Chapter 100",
            syncTime = 200, customTag = "B local tag"))
        b.engine.capture()
        a.db.bookDao.update(a.db.bookDao.getBook(book.bookUrl)!!.copy(totalChapterNum = 102,
            durChapterIndex = 101, durChapterTitle = "Chapter 102", durChapterPos = 80, syncTime = 300))
        a.engine.flush()
        b.engine.pull()
        // A directory request started before the pull and finishes afterwards.
        io.wanjuan.app.help.book.BookCatalogUpdate.save(b.db, beforeRefresh,
            beforeRefresh.copy(totalChapterNum = 102, lastCheckTime = 500), emptyList())
        b.engine.flush(); a.engine.pull()
        for (replica in listOf(a, b)) {
            val result = replica.db.bookDao.getBook(book.bookUrl)!!
            assertEquals(101, result.durChapterIndex)
            assertEquals(80, result.durChapterPos)
            assertEquals(300L, result.syncTime)
            assertEquals("Chapter 102", result.durChapterTitle)
            assertEquals("B local tag", result.customTag)
            assertEquals(0, result.totalChapterNum - result.durChapterIndex - 1)
            assertEquals(0, replica.engine.flush().uploaded)
        }
    }

    @Test fun metadataUploadDoesNotRestampReadingAndOlderDelayedReadCannotWin() = runBlocking {
        val a = replica(); val b = replica()
        val book = Book(bookUrl = "reading-book", origin = "source", name = "Read across devices",
            totalChapterNum = 102, durChapterIndex = 99, syncTime = 100)
        a.db.bookDao.insert(book); a.engine.flush(); b.engine.pull()
        a.db.bookDao.update(a.db.bookDao.getBook(book.bookUrl)!!.copy(durChapterIndex = 101, syncTime = 300))
        a.engine.flush(); b.engine.pull()
        b.db.bookDao.update(b.db.bookDao.getBook(book.bookUrl)!!.copy(customTag = "metadata"))
        b.engine.flush(); a.engine.pull()
        assertEquals(300L, a.db.bookDao.getBook(book.bookUrl)!!.syncTime)
        // An old in-memory reader snapshot saves after the newer remote progress was applied.
        b.db.bookDao.update(b.db.bookDao.getBook(book.bookUrl)!!.copy(durChapterIndex = 99, syncTime = 200))
        b.engine.flush(); a.engine.pull()
        assertEquals(101, b.db.bookDao.getBook(book.bookUrl)!!.durChapterIndex)
        assertEquals(101, a.db.bookDao.getBook(book.bookUrl)!!.durChapterIndex)
        assertEquals(0, b.engine.flush().uploaded)
    }

    @Test fun unchangedPullOnlyReadsBookStateAndStillRestoresMissingBooks() = runBlocking {
        val a = replica()
        val book = Book(bookUrl = "book", origin = "source", name = "Book")
        a.db.bookDao.insert(book)
        a.engine.flush()
        // An unrelated oversized source must not even be decoded by shelf recovery.
        a.db.syncDeltaDao.save(SyncDeltaState("target", SyncObjectType.BookSource, "unrelated",
            remoteJson = "${SyncDeltaPayloadCodec.PREFIX}${"a".repeat(64)}:1:40000"))
        a.engine.pull()
        a.db.bookDao.delete(book)
        a.engine.pull()
        assertNotNull(a.db.bookDao.getBook(book.bookUrl))
        assertTrue(a.local.states("target", setOf(SyncObjectType.Book)).all { it.objectType == SyncObjectType.Book })
        assertTrue(runCatching { a.local.states("target") }.isFailure)
    }

    @Test fun payloadCapturePreservesEveryObjectAndOrderWithoutLegacyHashes() {
        val a = replica()
        a.db.bookGroupDao.insert(BookGroup(1, "First", order = 2, syncId = "first"),
            BookGroup(2, "Second", order = 1, syncId = "second"))
        a.db.bookDao.insert(Book(bookUrl = "book", origin = "source", name = "Book", group = 3))
        a.db.bookSourceDao.insert(BookSource(bookSourceUrl = "https://example.test", bookSourceName = "Source"))
        a.db.rssSourceDao.insert(RssSource(sourceUrl = "https://example.test/rss", sourceName = "RSS"))
        a.db.ruleSubDao.insert(RuleSub(name = "Sub", url = "https://example.test/sub"))
        val old = a.snapshots.currentSnapshots().associate { SyncIdentity(it.objectType, it.objectId) to it.payloadJson }
        assertEquals(old, a.snapshots.currentPayloads(SyncObjectSelection.all))
        assertEquals(old.mapValues { (id, json) -> DeltaCodec.normalize(id.objectType, json) }, a.local.snapshots())
        SyncObjectSelection.all.forEach { type ->
            assertEquals(old.filterKeys { it.objectType == type }, a.snapshots.currentPayloads(setOf(type)))
        }
        val book = GSON.fromJson(old.getValue(SyncIdentity(SyncObjectType.Book, SyncIds.bookId(a.db.bookDao.all.single()))),
            io.wanjuan.app.sync.model.SyncBookPayload::class.java)
        assertEquals(listOf("second", "first"), book.book.groupSyncIds)
        assertTrue(a.snapshots.currentSnapshots().all { it.contentHash.isNotBlank() })
    }

    @Test fun measureRefreshLocalWorkWithThreeHundredSources() = runBlocking {
        val a = replica()
        val script = "// synthetic rule data\n".repeat(500)
        a.db.bookSourceDao.insert(*(1..300).map {
            BookSource(bookSourceUrl = "https://example.test/$it", bookSourceName = "Source $it", jsLib = script)
        }.toTypedArray())
        a.db.bookDao.insert(*(1..30).map {
            Book(bookUrl = "book-$it", origin = "source", name = "Book $it")
        }.toTypedArray())
        a.local.transaction {
            a.local.snapshots().forEach { (id, json) ->
                a.local.save(SyncDeltaState("target", id.objectType, id.objectId, remoteJson = json, observedJson = json))
            }
            a.local.saveCursor(SyncDeltaCursor("target", legacyImported = true))
        }
        // Reproduce the previous full-state/full-snapshot recovery and legacy hash path.
        val previousLocal = object : DeltaLocal by a.local {
            override fun states(target: String, objectTypes: Set<String>) = a.local.states(target).filter { it.objectType in objectTypes }
            override fun snapshots() = a.snapshots.currentSnapshots().associate {
                SyncIdentity(it.objectType, it.objectId) to DeltaCodec.normalize(it.objectType, it.payloadJson)
            }
            override fun snapshots(objectTypes: Set<String>) = snapshots().filterKeys { it.objectType in objectTypes }
        }
        val previous = DeltaEngine(previousLocal, DeltaRemote(remote), "target", a.clock)
        suspend fun refresh(engine: DeltaEngine, trailingCapture: Boolean): Long {
            val start = System.nanoTime()
            assertEquals(0, engine.pull().downloaded)
            if (trailingCapture) assertEquals(0, engine.capture())
            assertEquals(0, engine.flush().uploaded)
            if (trailingCapture) assertEquals(0, engine.capture())
            return (System.nanoTime() - start) / 1_000_000
        }
        refresh(previous, true); refresh(a.engine, false)
        val before = arrayListOf<Long>(); val after = arrayListOf<Long>()
        repeat(3) {
            // Alternate order to avoid always measuring one path with a colder runtime.
            if (it % 2 == 0) { before += refresh(previous, true); after += refresh(a.engine, false) }
            else { after += refresh(a.engine, false); before += refresh(previous, true) }
        }
        InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply {
            putString("stream", "SYNC_LOCAL_BENCHMARK: sources=300 books=30 beforeMs=$before afterMs=$after\n")
        })
        assertTrue(remote.objects.isEmpty())
        assertEquals(0, a.local.pendingCount("target"))
    }

    @Test fun pendingQueriesDoNotDecodeUnchangedPayloadsOrOtherTargets() {
        val replica = replica()
        val dao = replica.db.syncDeltaDao
        dao.save(SyncDeltaState("target", "book", "unchanged", remoteJson =
            "${SyncDeltaPayloadCodec.PREFIX}${"a".repeat(64)}:1:40000"))
        dao.save(SyncDeltaState("target", "book", "pending", pendingId = "op", pendingJson = "{}"))
        dao.save(SyncDeltaState("other", "book", "elsewhere", pendingId = "other-op", pendingJson = "{}"))
        assertEquals(1, replica.local.pendingCount("target"))
        assertEquals(setOf("pending"), replica.local.pendingBookIds("target"))
        assertEquals("pending", replica.local.pending("target", 64).single().objectId)
        assertTrue(replica.local.pending("target", 0).isEmpty())
    }

    @Test fun measureRefreshWithOneEditedBookAndThreeHundredSources() = runBlocking {
        val a = replica()
        a.db.bookSourceDao.insert(*(1..300).map {
            BookSource(bookSourceUrl = "https://example.test/$it", bookSourceName = "Source $it", jsLib = "// fixture\n".repeat(1000))
        }.toTypedArray())
        a.db.bookDao.insert(*(1..30).map { Book(bookUrl = "book-$it", origin = "source", name = "Book $it") }.toTypedArray())
        while (a.engine.flush().pending > 0) { /* finish publishing the initial shelf */ }
        // Use the same Room databases and remote. Reproduce the previous JSON round trip,
        // shelf recovery scan and independent read-for-update before publishing.
        val previousLocal = object : DeltaLocal by a.local {
            override fun snapshots() = snapshots(SyncObjectSelection.all)
            override fun snapshots(objectTypes: Set<String>) = a.snapshots.currentPayloads(objectTypes)
                .mapValues { (id, json) -> DeltaCodec.normalize(id.objectType, json) }
            override fun missingBookStates(target: String): List<SyncDeltaState> {
                val types = setOf(SyncObjectType.Book)
                val keys = snapshots(types).keys
                return states(target, types).filter { !it.pendingDelete && SyncIdentity(it.objectType, it.objectId) !in keys }
            }
        }
        var edit = 0
        suspend fun measure(local: DeltaLocal, reuse: Boolean): Long {
            val engine = DeltaEngine(local, DeltaRemote(remote), "target", a.clock, reusePullForUpload = reuse)
            val start = System.nanoTime()
            remote.reads.clear()
            engine.pull()
            val book = a.db.bookDao.getBook("book-1")!!
            a.db.bookDao.update(book.copy(customTag = "edit-${++edit}"))
            assertEquals(1, engine.flush().uploaded)
            assertEquals(if (reuse) 1 else 2, remote.reads.count { it == DeltaRemote.HEAD })
            return (System.nanoTime() - start) / 1_000_000
        }
        measure(previousLocal, false); measure(a.local, true)
        val before = mutableListOf<Long>(); val after = mutableListOf<Long>()
        repeat(3) {
            if (it % 2 == 0) { before += measure(previousLocal, false); after += measure(a.local, true) }
            else { after += measure(a.local, true); before += measure(previousLocal, false) }
        }
        InstrumentationRegistry.getInstrumentation().sendStatus(2, android.os.Bundle().apply {
            putString("stream", "REFRESH_FLOW_BENCHMARK: beforeMs=$before afterMs=$after headReads=2->1\n")
        })
    }

    @Test fun migrationPreservesExistingOutboxAndAddsDurableCursor() {
        val name = "delta-migration-95-97"
        createOldDatabase(name, 95)
        context.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("INSERT INTO sync_outbox (objectType,objectId,operation,createdAt,attemptCount,versionTimestamp,versionDeviceId) VALUES ('book','pending','delete',123,0,123,'device')")
        }
        val migrated = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*DatabaseMigrations.migrations).build()
        migrated.openHelper.writableDatabase.apply {
            query("select count(*) from sync_outbox where objectId = 'pending'").use { assertTrue(it.moveToFirst()); assertEquals(1, it.getInt(0)) }
            query("select count(*) from sync_delta_cursor").use { assertTrue(it.moveToFirst()); assertEquals(0, it.getInt(0)) }
        }
        migrated.close()
        context.deleteDatabase(name)
    }

    @Test fun migrationRescuesOversizedV96RowsWithoutReadingThemThroughCursorWindow() {
        val name = "delta-migration-large-96-97"
        createOldDatabase(name, 96)
        val large = "{\"value\":\"" + "\u4e66\ud83d\udcd6".repeat(180000) + "\"}"
        context.openOrCreateDatabase(name, 0, null).use { old ->
            old.execSQL("""INSERT INTO sync_delta_state (target,objectType,objectId,remoteJson,observedJson,pendingId,pendingJson,
                pendingDelete,pendingCreate,inFlightChange,inFlightValue) VALUES ('test','book','large',?,?,'pending',?,0,0,null,null)""",
                arrayOf(large, large, large))
            old.execSQL("INSERT INTO sync_delta_cursor VALUES ('test',123,'existing-block',1)")
        }
        val db = Room.databaseBuilder(context, AppDatabase::class.java, name).addMigrations(*DatabaseMigrations.migrations).build()
        val raw = db.syncDeltaDao.states("test")
        assertTrue(raw.single().remoteJson!!.startsWith(SyncDeltaPayloadCodec.PREFIX))
        val decoded = SyncDeltaPayloadStore(db.syncDeltaDao).decode(raw).single()
        assertEquals(large, decoded.remoteJson)
        assertEquals(large, decoded.pendingJson)
        assertEquals("pending", decoded.pendingId)
        assertEquals(123L, db.syncDeltaDao.cursor("test")!!.timestamp)
        db.close()
        context.deleteDatabase(name)
    }

    @Test fun migrate99PreservesHistoryAndIsolatesAuthorDeviceAndSubscription() {
        val name = "history-test-${System.nanoTime()}"
        createOldDatabase(name, 99)
        try {
            context.openOrCreateDatabase(name, 0, null).use { old ->
                old.execSQL("INSERT INTO books (bookUrl,name,author,durChapterPos,customTag) VALUES ('one','Book','A',42,'tag'), ('two','Twin','A',5,''), ('three','Twin','B',6,'')")
                old.execSQL("INSERT INTO readRecord(deviceId,bookName,readTime) VALUES ('old','Book',10), ('','Book',5), ('','Twin',7)")
                old.execSQL("INSERT INTO rssReadRecords(record,origin,read,durPos,readTime) VALUES ('same','A',1,91,1)")
                old.execSQL("INSERT INTO readRecordDaily(date,readTime) VALUES ('2026-10-01',22)")
            }
            val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
                .addMigrations(*DatabaseMigrations.migrations).build()
            try {
                val author = ReadRecord.authorKey("A")
                val times = db.readRecordDao
                times.addTime(ReadRecord(bookName = "Book", readTime = 2, authorKey = author))
                assertEquals(17L, times.getReadTime("Book", author))
                assertEquals(7L, times.getReadTime("Twin", ""))
                times.addTime(ReadRecord(bookName = "Twin", readTime = 4, authorKey = author))
                times.addTime(ReadRecord(bookName = "Twin", readTime = 9, authorKey = ReadRecord.authorKey("B")))
                times.deleteBookTime("Twin", author)
                assertEquals(9L, times.getReadTime("Twin", ReadRecord.authorKey("B")))
                assertEquals(7L, times.getReadTime("Twin", ""))
                assertEquals(22L, db.readRecordDailyDao.get("2026-10-01")?.readTime)
                val book = db.bookDao.getBook("one")!!
                assertEquals(42, book.durChapterPos)
                assertEquals("tag", book.customTag)
                val rss = db.rssReadRecordDao
                rss.insertRecord(RssReadRecord(record = "same", origin = "B", readTime = 2))
                rss.insertRecord(RssReadRecord(record = "same", origin = "A", readTime = 3))
                assertEquals(2, rss.countRecords)
                assertEquals("A", rss.getRecords().first().origin)
                assertEquals(91, rss.getRecord("same", "A")!!.durPos)
                rss.deleteRecordsByOrigin("A")
                assertEquals("B", rss.getRecords().single().origin)
            } finally {
                db.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }

    private fun createOldDatabase(name: String, version: Int) {
        context.deleteDatabase(name)
        // Build the exported old schema directly: the test runtime's Room bundle serializer
        // is incompatible with its transitive kotlinx.serialization runtime.
        val json = InstrumentationRegistry.getInstrumentation().context.assets
            .open("io.wanjuan.app.data.AppDatabase/$version.json").bufferedReader().use { it.readText() }
        val schema = GSON.fromJson(json, JsonObject::class.java).getAsJsonObject("database")
        context.openOrCreateDatabase(name, 0, null).use { old ->
            schema.getAsJsonArray("entities").forEach { entry ->
                val table = entry.asJsonObject
                val tableName = table["tableName"].asString
                old.execSQL(table["createSql"].asString.replace("\${TABLE_NAME}", tableName))
                table.getAsJsonArray("indices")?.forEach { index ->
                    old.execSQL(index.asJsonObject["createSql"].asString.replace("\${TABLE_NAME}", tableName))
                }
            }
            schema.getAsJsonArray("views").forEach { entry ->
                val view = entry.asJsonObject
                old.execSQL(view["createSql"].asString.replace("\${VIEW_NAME}", view["viewName"].asString))
            }
            schema.getAsJsonArray("setupQueries").forEach { old.execSQL(it.asString) }
            old.version = version
        }
    }

    @Test fun largePayloadsRoundTripThroughRealRoomWithoutOversizedStateRows() = runBlocking {
        val a = replica(); val b = replica()
        val large = "\u4e66\ud83d\udcd6".repeat(180000)
        val book = Book(bookUrl = "large-book", origin = "source", name = "Large", customIntro = large)
        a.db.bookDao.insert(book)
        var result = a.engine.flush()
        repeat(10) { if (result.pending > 0) result = a.engine.flush() }
        assertEquals(0, result.pending)
        b.engine.pull()
        assertEquals(large, b.db.bookDao.getBook(book.bookUrl)!!.customIntro)
        assertEquals(0, a.engine.flush().uploaded)
        assertEquals(0, b.engine.flush().uploaded)
        assertTrue(a.db.syncDeltaDao.states("target").all { (it.remoteJson?.length ?: 0) < 40000 })
    }

    @Test fun roomProgressCatalogMetadataAndDeletionUseOneDeltaPipeline() = runBlocking {
        val a = replica(); val b = replica()
        val books = (1..20).map { Book(bookUrl = "book-$it", origin = "source", name = "Book $it", author = "Author",
            totalChapterNum = 120, durChapterIndex = 1, syncTime = 100, lastCheckTime = 100, durChapterTime = 100) }
        a.db.bookDao.insert(*books.toTypedArray())
        a.engine.flush(); b.engine.pull()
        assertEquals(20, b.db.bookDao.all.size)
        repeat(3) { round ->
            a.db.bookDao.all.forEach { a.db.bookDao.update(it.copy(lastCheckTime = 900L + round,
                durChapterTime = 900L + round, lastCheckCount = round, type = it.type or BookType.updateError)) }
            assertEquals(0, a.engine.flush().uploaded)
        }
        val first = a.db.bookDao.all.first()
        a.db.bookDao.update(first.copy(durChapterIndex = 10, durChapterPos = 20, syncTime = 1000))
        assertEquals(1, a.engine.flush().uploaded)
        b.engine.pull()
        assertEquals(10, b.db.bookDao.getBook(first.bookUrl)!!.durChapterIndex)
        assertEquals(0, b.engine.flush().uploaded)
        a.db.bookDao.update(a.db.bookDao.getBook(first.bookUrl)!!.copy(totalChapterNum = 121, latestChapterTitle = "New chapter"))
        assertEquals(1, a.engine.flush().uploaded)
        b.engine.pull()
        assertEquals(121, b.db.bookDao.getBook(first.bookUrl)!!.totalChapterNum)
        assertTrue(a.books.deleteLocalBook(a.db.bookDao.getBook(first.bookUrl)!!))
        a.engine.flush(); b.engine.pull()
        assertNull(b.db.bookDao.getBook(first.bookUrl))
        assertEquals(0, b.engine.flush().uploaded)
    }

    @Test fun groupsAndOrderPreserveDeviceLocalBitsAndDoNotEcho() = runBlocking {
        val a = replica(); val b = replica()
        a.db.bookGroupDao.insert(BookGroup(1, "First", order = 1, syncId = "g1"), BookGroup(2, "Second", order = 0, syncId = "g2"))
        b.db.bookGroupDao.insert(BookGroup(1, "Local", syncId = "local"))
        a.db.bookDao.insert(Book(bookUrl = "book", origin = "source", name = "Book", group = 3))
        a.engine.flush(); b.engine.pull(); b.engine.flush(); a.engine.pull()
        assertEquals(setOf("g1", "g2"), b.groups.localMaskToRemoteGroupIds(b.db.bookDao.all.single().group).toSet())
        val first = a.db.bookGroupDao.all.first { it.syncId == "g1" }
        a.db.bookGroupDao.update(first.copy(groupName = "Renamed"))
        a.engine.flush(); b.engine.pull()
        assertEquals(a.db.bookGroupDao.all.sortedBy { it.order }.map { it.syncId },
            b.db.bookGroupDao.all.sortedBy { it.order }.map { it.syncId })
        assertEquals(0, b.engine.flush().uploaded)
    }

    @Test fun sourcesRssAndSubscriptionsShareCaptureAndCursor() = runBlocking {
        val a = replica(); val b = replica()
        a.db.bookSourceDao.insert(BookSource(bookSourceUrl = "https://example.test/source", bookSourceName = "Source", customOrder = 7))
        a.db.rssSourceDao.insert(RssSource(sourceUrl = "https://example.test/rss", sourceName = "RSS"))
        a.db.ruleSubDao.insert(RuleSub(name = "Subscription", url = "https://example.test/sub"))
        a.engine.flush(); b.engine.pull()
        assertEquals("Source", b.db.bookSourceDao.all.single().bookSourceName)
        assertEquals("RSS", b.db.rssSourceDao.all.single().sourceName)
        assertEquals("Subscription", b.db.ruleSubDao.all.single().name)
        a.db.bookSourceDao.update(a.db.bookSourceDao.all.single().copy(enabled = false))
        a.db.rssSourceDao.update(a.db.rssSourceDao.all.single().copy(sourceName = "Edited RSS"))
        a.db.ruleSubDao.update(a.db.ruleSubDao.all.single().copy(name = "Edited sub"))
        assertEquals(3, a.engine.flush().uploaded)
        b.engine.pull()
        assertFalse(b.db.bookSourceDao.all.single().enabled)
        assertEquals("Edited RSS", b.db.rssSourceDao.all.single().sourceName)
        assertEquals("Edited sub", b.db.ruleSubDao.all.single().name)
        assertEquals(0, b.engine.flush().uploaded)
    }

    @Test fun reopeningEngineKeepsCursorAndOnlyReadsHeadWhenUnchanged() = runBlocking {
        val a = replica()
        a.db.bookDao.insert(Book(bookUrl = "book", origin = "source", name = "Book"))
        a.engine.flush()
        val before = a.db.syncDeltaDao.cursor("target")!!
        remote.reads.clear()
        val restarted = DeltaEngine(a.local, DeltaRemote(remote), "target", a.clock)
        assertEquals(0, restarted.pull().downloaded)
        assertEquals(before, a.db.syncDeltaDao.cursor("target"))
        assertEquals(listOf(DeltaRemote.HEAD), remote.reads)
    }

    @Test fun addingThenRemovingUnpublishedBookCancelsBothChanges() = runBlocking {
        val a = replica()
        a.engine.pull()
        val book = Book(bookUrl = "temporary", origin = "source", name = "Temporary")
        a.db.bookDao.insert(book)
        a.engine.capture()
        a.books.deleteLocalBook(book)
        assertEquals(0, a.engine.flush().uploaded)
        assertFalse(a.engine.hasPending())
    }

    @Test fun missingCachedBookIsRestoredWithoutPublishingDeletion() = runBlocking {
        val a = replica()
        val book = Book(bookUrl = "book", origin = "source", name = "Book")
        a.db.bookDao.insert(book); a.engine.flush()
        a.db.bookDao.delete(book)
        a.engine.pull()
        assertNotNull(a.db.bookDao.getBook(book.bookUrl))
        assertEquals(0, a.engine.flush().uploaded)
    }

    @Test fun refreshRestoresLocalSeriesFromPreviewWithoutDeletingCloudBooks() = runBlocking {
        val phone = replica(); val tablet = replica()
        val books = (1..12).map { n -> Book(bookUrl = "wanjuan-library://fixture/series/$n.txt",
            origin = BookType.localTag, originName = "$n.txt", name = "Volume $n", seriesName = "Series",
            type = BookType.text or BookType.local, durChapterIndex = n) }
        phone.db.bookDao.insert(*books.toTypedArray()); phone.engine.flush(); tablet.engine.pull()
        for (book in tablet.db.bookDao.all) tablet.db.bookDao.update(book.copy(type = book.type or BookType.notShelf))
        tablet.engine.pull(); tablet.engine.flush(); phone.engine.pull()
        for (device in listOf(phone, tablet)) {
            assertEquals(12, device.db.bookDao.all.size)
            for (book in device.db.bookDao.all) {
                assertEquals(0, book.type and BookType.notShelf)
                assertEquals("Series", book.seriesName)
                assertEquals(books.single { it.bookUrl == book.bookUrl }.durChapterIndex, book.durChapterIndex)
            }
        }
        val book = tablet.db.bookDao.getBook(books.first().bookUrl)!!
        assertTrue(tablet.books.deleteLocalBook(book)); tablet.engine.flush(); phone.engine.pull()
        assertNull(phone.db.bookDao.getBook(book.bookUrl))
    }

    @Test fun sameTitleLocalCopyCannotRemoveTheCloudOriginalOnRefresh() = runBlocking {
        val phone = replica(); val tablet = replica()
        val original = Book(bookUrl = "wanjuan-library://fixture/volume.txt", origin = BookType.localTag,
            name = "Volume", originName = "volume.txt", type = BookType.text or BookType.local)
        phone.db.bookDao.insert(original); phone.engine.flush(); tablet.engine.pull()
        tablet.db.bookDao.insert(original.copy(bookUrl = "content://documents/volume.txt"))
        tablet.engine.pull(); tablet.engine.flush(); phone.engine.pull()
        assertNotNull(phone.db.bookDao.getBook(original.bookUrl))
        val fresh = replica(); fresh.engine.pull()
        assertNotNull(fresh.db.bookDao.getBook(original.bookUrl))
    }

    @Test fun replacingBookUrlDeletesOldIdentityWithoutLosingTheNewBook() = runBlocking {
        val a = replica(); val b = replica()
        val old = Book(bookUrl = "old", origin = "source", name = "Book", author = "Author")
        a.db.bookDao.insert(old); a.engine.flush(); b.engine.pull()
        val replacement = old.copy(bookUrl = "new", origin = "other-source")
        a.db.bookDao.replace(old, replacement)
        a.engine.flush(); b.engine.pull()
        assertNull(b.db.bookDao.getBook(old.bookUrl))
        assertNotNull(b.db.bookDao.getBook(replacement.bookUrl))
        assertEquals(0, b.engine.flush().uploaded)
    }

    private fun replica() = Replica().also { replicas += it }
    private inner class Replica {
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build()
        val clock = object : SyncClock { override fun now() = 1000L }
        val groups = BookGroupSyncCoordinator(RoomBookGroupSyncStore(db))
        val repository = SyncRepository(db, remote, clock, deviceIdProvider = { "device" })
        val books = BookshelfSyncCoordinator(remote, repository, clock, { "device" }, groups,
            BookshelfObjectApplier(RoomBookshelfSyncStore(db)), db)
        // Source coordinators are adapted to this replica rather than the application's database.
        private val handlers = productionSyncPullHandlers(groups, books,
            BookSourceSyncCoordinator(repository, clock, { "device" }, db),
            RssSourceSyncCoordinator(repository, clock, { "device" }, RssSourceSyncApplier(RoomRssSourceSyncStore(db))),
            RuleSubSyncCoordinator(repository, clock, { "device" }, db))
        val snapshots = RoomSyncSnapshotSource(db, clock, { "device" }, groups, trackBookVersions = false)
        val local = RoomDeltaLocal(db, snapshots, books, handlers)
        val engine = DeltaEngine(local, DeltaRemote(remote), "target", clock)
    }

    private class Remote : SyncRemoteStore {
        val objects = linkedMapOf<String, String>()
        val reads = arrayListOf<String>()
        override suspend fun ensureDirs() = Unit
        override suspend fun list(relativeDir: String): List<SyncRemoteFile> = emptyList()
        override suspend fun downloadJson(relativePath: String): String? { reads += relativePath; return objects[relativePath] }
        override suspend fun uploadJson(relativePath: String, json: String) { objects[relativePath] = json }
        override suspend fun readForUpdate(path: String) = SyncRemoteRead(downloadJson(path))
        override suspend fun compareAndSetJson(path: String, previous: SyncRemoteRead, json: String): Boolean {
            if (objects[path] != previous.json) return false
            objects[path] = json
            return true
        }
    }
}
