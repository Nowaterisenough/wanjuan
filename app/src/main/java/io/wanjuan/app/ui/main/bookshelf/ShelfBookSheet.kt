package io.wanjuan.app.ui.main.bookshelf

import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import io.wanjuan.app.R
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.help.book.isAudio
import io.wanjuan.app.help.book.isVideo
import io.wanjuan.app.help.book.simulatedTotalChapterNum
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.GlassStyle
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.ui.book.confirmShelfRemoval
import io.wanjuan.app.ui.book.info.BookInfoActivity
import io.wanjuan.app.ui.book.manage.BookshelfManageViewModel
import io.wanjuan.app.ui.book.read.ReaderChapterListPanel
import io.wanjuan.app.ui.book.read.config.ReaderUiStyle
import io.wanjuan.app.ui.widget.image.CoverImageView
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.utils.startActivityForBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun Fragment.openShelfSheet(book: Book, chaptersOnly: Boolean = false) {
    val manager = childFragmentManager
    if (manager.isStateSaved || manager.findFragmentByTag(if (chaptersOnly) "shelfToc" else "shelfBook") != null) return
    ShelfBookSheet().apply {
        arguments = Bundle().apply {
            putString("url", book.bookUrl)
            putBoolean("chapters", chaptersOnly)
        }
    }.show(manager, if (chaptersOnly) "shelfToc" else "shelfBook")
}

class ShelfBookSheet : BottomSheetDialogFragment() {
    private val ctx get() = requireContext()
    private val full = LayoutParams.MATCH_PARENT
    private val wrap = LayoutParams.WRAP_CONTENT

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) =
        LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val root = view as LinearLayout
        val url = requireArguments().getString("url") ?: return dismiss()
        val toc = requireArguments().getBoolean("chapters")
        viewLifecycleOwner.lifecycleScope.launch {
            val book = withContext(Dispatchers.IO) { appDb.bookDao.getBook(url) } ?: return@launch dismiss()
            if (book.isAudio || book.isVideo) {
                if (toc) startActivityForBook(book) else fullInfo(book)
                dismiss()
                return@launch
            }
            val chapters = withContext(Dispatchers.IO) {
                if (toc) appDb.bookChapterDao.getChapterList(url)
                else {
                    val first = (book.durChapterIndex - 1).coerceIn(0, (book.totalChapterNum - 4).coerceAtLeast(0))
                    appDb.bookChapterDao.getChapterList(url, first, first + 3)
                }
            }
            if (toc && chapters.isNotEmpty()) {
                val panel = ReaderChapterListPanel(ctx, book.durChapterIndex, { dismiss() }) { read(book, it) }
                panel.manga = book
                root.addView(panel, LayoutParams(full, (resources.displayMetrics.heightPixels * .76f).toInt()))
                panel.submitChapters(chapters)
            } else if (toc) {
                fullInfo(book)
                dismiss()
            } else {
                root.addView(details(book, chapters))
            }
            (dialog as? BottomSheetDialog)?.behavior?.state = BottomSheetBehavior.STATE_EXPANDED
        }
    }

    override fun onStart() {
        super.onStart()
        val sheet = dialog as BottomSheetDialog
        sheet.behavior.apply {
            maxHeight = (resources.displayMetrics.heightPixels * .86f).toInt()
            skipCollapsed = true
            state = BottomSheetBehavior.STATE_EXPANDED
        }
        sheet.findViewById<View>(com.google.android.material.R.id.design_bottom_sheet)?.background = ColorDrawable(Color.TRANSPARENT)
        if (Build.VERSION.SDK_INT >= 31 && !AppConfig.isEInkMode) {
            sheet.window?.apply {
                addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                attributes = attributes.apply { blurBehindRadius = 12.dpToPx() }
            }
        }
    }

    private fun read(book: Book, chapter: BookChapter? = null) {
        startActivityForBook(book) {
            if (chapter != null || book.shelfStatus == ShelfFilter.FINISHED) {
                putExtra("index", chapter?.index ?: 0)
                putExtra("chapterPos", 0)
            }
        }
        dismiss()
    }

    private fun fullInfo(book: Book) {
        startActivity<BookInfoActivity> {
            putExtra("name", book.name)
            putExtra("author", book.author)
        }
    }

    private fun label(value: String, size: Int, bold: Boolean = false) = TextView(ctx).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(ctx.primaryTextColor)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER_VERTICAL
        maxLines = 1
        ellipsize = TextUtils.TruncateAt.END
    }

    private fun details(book: Book, chapters: List<BookChapter>): View {
        val body = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(21.dpToPx(), 16.dpToPx(), 21.dpToPx(), 20.dpToPx())
        }
        val header = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        header.addView(label(getString(R.string.shelf_details), 20, true), LayoutParams(0, wrap, 1f))
        header.addView(ReaderUiStyle.icon(ctx, R.drawable.ic_lucide_more_horizontal, getString(R.string.book_info), ctx.primaryTextColor).apply {
            setOnClickListener { fullInfo(book); dismiss() }
        })
        header.addView(ReaderUiStyle.icon(ctx, R.drawable.ic_lucide_x, getString(android.R.string.cancel), ctx.primaryTextColor).apply {
            GlassStyle.control(this)
            setOnClickListener { dismiss() }
        })
        body.addView(header)
        val info = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        info.addView(CoverImageView(ctx).apply {
            heightRatio = 1.5f
            load(book, fragment = this@ShelfBookSheet)
            elevation = 5f.dpToPx()
        }, LayoutParams(105.dpToPx(), wrap))
        val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        column.addView(label(book.name, 24, true).apply { maxLines = 2; typeface = Typeface.create(Typeface.SERIF, Typeface.BOLD) })
        column.addView(label(book.author, 16).apply { isVisible = book.author.isNotBlank() },
            LayoutParams(full, wrap).apply { topMargin = 8.dpToPx() })
        val progress = book.progressLabel(ctx)
        val readProgress = if (book.shelfStatus == ShelfFilter.READING && book.simulatedTotalChapterNum() > 1)
            getString(R.string.shelf_read_progress, progress) else progress
        column.addView(label(readProgress, 13).apply { setTextColor(ctx.secondaryTextColor) },
            LayoutParams(full, wrap).apply { topMargin = 8.dpToPx() })
        info.addView(column, LayoutParams(0, wrap, 1f).apply { marginStart = 20.dpToPx() })
        body.addView(info, LayoutParams(full, wrap).apply { topMargin = 16.dpToPx() })
        book.getDisplayIntro()?.trim()?.takeIf { it.isNotEmpty() }?.let { intro ->
            body.addView(label(intro, 16).apply {
                letterSpacing = 0.045f
                maxLines = 4
                setLineSpacing(0f, 1.45f)
                setOnClickListener { maxLines = if (maxLines == 4) Int.MAX_VALUE else 4 }
            }, LayoutParams(full, wrap).apply { topMargin = 24.dpToPx() })
        }
        val buttons = LinearLayout(ctx)
        val fill = WindowStyle.selectionFill(ctx)
        buttons.addView(label(getString(R.string.shelf_remove_title), 15, true).apply {
            gravity = Gravity.CENTER
            background = GlassStyle.surface(ctx, 24, ctx.getColor(R.color.reader_soft_action))
            setTextColor(ctx.accentColor)
            setOnClickListener {
                val manager = ViewModelProvider(requireParentFragment())[BookshelfManageViewModel::class.java]
                ctx.confirmShelfRemoval(listOf(book)) { removeFile ->
                    manager.deleteBook(listOf(book), removeFile)
                    dismiss()
                }
            }
        }, LayoutParams(0, 44.dpToPx(), 1f))
        buttons.addView(label(getString(book.shelfAction), 15, true).apply {
            gravity = Gravity.CENTER
            background = WindowStyle.filledBackground(fill, 23f.dpToPx())
            setTextColor(WindowStyle.onFill(fill))
            setOnClickListener { read(book) }
        }, LayoutParams(0, 44.dpToPx(), 1f).apply { marginStart = 10.dpToPx() })
        body.addView(buttons, LayoutParams(full, wrap).apply { topMargin = 24.dpToPx() })
        chapters.forEach { chapter ->
            val current = chapter.index == book.durChapterIndex
            val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(label(chapter.title, 16, current).apply {
                if (current) setTextColor(ctx.accentColor)
            }, LayoutParams(0, wrap, 1f))
            if (current) row.addView(label(getString(R.string.reader_current_chapter), 12).apply { setTextColor(ctx.secondaryTextColor) })
            if (!chapter.isVolume) row.setOnClickListener { read(book, chapter) }
            body.addView(row, LayoutParams(full, 55.dpToPx()))
            body.addView(View(ctx).apply { setBackgroundResource(R.color.ui_hairline) }, LayoutParams(full, 1.dpToPx()))
        }
        if (book.simulatedTotalChapterNum() > chapters.size) {
            body.addView(label(getString(R.string.view_toc), 15).apply {
                gravity = Gravity.CENTER
                setTextColor(ctx.accentColor)
                setOnClickListener {
                    requireParentFragment().openShelfSheet(book, true)
                    dismiss()
                }
            }, LayoutParams(full, 48.dpToPx()))
        }
        return NestedScrollView(ctx).apply {
            background = GlassStyle.surface(ctx, 29, ctx.getColor(R.color.reader_paper_panel)).apply {
                val radius = 29f.dpToPx()
                cornerRadii = floatArrayOf(radius, radius, radius, radius, 0f, 0f, 0f, 0f)
            }
            clipToOutline = true
            addView(body)
        }
    }
}
