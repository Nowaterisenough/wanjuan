package io.wanjuan.app.ui.main.bookshelf

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TestBookshelfUpdateErrorBadge {

    @Test
    fun badgeViewCanRenderUpdateErrorAsRedExclamation() {
        val badgeView = repoFile("app/src/main/java/io/wanjuan/app/ui/widget/text/BadgeView.kt")
            .readText()

        assertTrue(
            "BadgeView should expose a dedicated update-error state for bookshelf refresh failures.",
            badgeView.contains("fun setUpdateError()")
        )
        assertTrue(
            "Update-error badge should show a white exclamation mark on the error color.",
            badgeView.contains("text = \"!\"") &&
                    badgeView.contains("R.color.error") &&
                    badgeView.contains("setTextColor(Color.WHITE)")
        )
    }

    @Test
    fun bookshelfAdaptersPreferUpdateErrorBadgeOverUnreadBadge() {
        listOf(
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/books/BooksAdapterList.kt",
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/books/BooksAdapterGrid.kt",
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BooksAdapterList.kt",
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BooksAdapterGrid.kt"
        ).forEach { relativePath ->
            val adapter = repoFile(relativePath).readText()

            assertTrue(
                "$relativePath should use the same badge renderer for initial binding and refresh.",
                adapter.contains("updateShelfRefresh(item, callBack)") &&
                    if (relativePath.endsWith("/style1/books/BooksAdapterList.kt")) {
                        adapter.contains("payloads.isEmpty() || payloads.any") &&
                            adapter.split("if (changed(\"refresh\")) updateShelfRefresh(item, callBack)").size == 3
                    } else {
                        adapter.contains("\"refresh\" -> updateShelfRefresh(item, callBack)")
                    }
            )
        }
        val renderer = repoFile("app/src/main/java/io/wanjuan/app/ui/main/bookshelf/ShelfRefresh.kt").readText()
        val errorIndex = renderer.indexOf("book.isUpError -> badge.setUpdateError()")
        assertTrue(errorIndex >= 0 && errorIndex < renderer.indexOf("AppConfig.showUnread"))
    }

    @Test
    fun bookshelfDiffPayloadsRefreshWhenUpdateErrorChanges() {
        listOf(
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style1/books/BaseBooksAdapter.kt",
            "app/src/main/java/io/wanjuan/app/ui/main/bookshelf/style2/BaseBooksAdapter.kt"
        ).forEach { relativePath ->
            val adapter = repoFile(relativePath).readText()

            assertTrue(
                "$relativePath should treat update-error flag changes as content changes.",
                adapter.contains("oldItem.isUpError != newItem.isUpError")
            )
            assertTrue(
                "$relativePath should send refresh payload when the update-error flag changes.",
                adapter.contains("bundle.putBoolean(\"refresh\", true)")
            )
        }
    }

    private fun repoFile(relativePath: String): File {
        return generateSequence(File("").absoluteFile) { it.parentFile }
            .map { File(it, relativePath) }
            .firstOrNull { it.exists() }
            ?: File(relativePath)
    }
}
