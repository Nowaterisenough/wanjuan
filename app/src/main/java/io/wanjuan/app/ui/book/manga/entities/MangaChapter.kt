package io.wanjuan.app.ui.book.manga.entities

import io.wanjuan.app.data.entities.BookChapter

data class MangaChapter(
    val chapter: BookChapter,
    val pages: List<BaseMangaPage>,
    val imageCount: Int
) {
    // The chapter is replaced on refresh. Index its image pages once, excluding edge rows.
    val imagePages = pages.filterIsInstance<MangaPage>()
    val imageUrls = imagePages.map { it.mImageUrl }
}
