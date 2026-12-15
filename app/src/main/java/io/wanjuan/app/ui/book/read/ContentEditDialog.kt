package io.wanjuan.app.ui.book.read

import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.lifecycleScope
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.data.appDb
import io.wanjuan.app.data.entities.BookChapter
import io.wanjuan.app.databinding.DialogContentEditBinding
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.help.book.BookHelp
import io.wanjuan.app.help.book.ContentProcessor
import io.wanjuan.app.help.book.isLocal
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.model.localBook.LocalBook
import io.wanjuan.app.model.webBook.WebBook
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ContentEditDialog : BaseDialogFragment(R.layout.dialog_content_edit) {
    private val binding by viewBinding(DialogContentEditBinding::bind)
    private val model by viewModels<ContentEditViewModel>()
    private var busy = false
    private var changed = false

    override fun onStart() {
        super.onStart()
        setLayout(1f, ViewGroup.LayoutParams.MATCH_PARENT)
        dialog?.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) = with(binding) {
        val window = requireDialog()
        window.setCanceledOnTouchOutside(false)
        (window as? ComponentDialog)?.onBackPressedDispatcher?.addCallback(viewLifecycleOwner) { saveAndClose() }
        toolBar.inflateMenu(R.menu.content_edit)
        toolBar.menu.applyTint(requireContext())
        toolBar.setNavigationOnClickListener { saveAndClose() }
        toolBar.setOnMenuItemClickListener {
            when (it.itemId) {
                R.id.menu_save -> saveAndClose()
                R.id.menu_reset -> confirm(R.string.edit_restore, R.string.edit_restore_hint) { load(true) }
                R.id.menu_copy_all -> requireContext().sendToClip("${chapterName.text}\n${contentView.text}")
                R.id.menu_discard_body -> confirm(R.string.edit_discard, R.string.edit_discard_hint) { dismiss() }
                else -> return@setOnMenuItemClickListener false
            }
            true
        }
        chapterName.text = model.chapter?.getDisplayTitle() ?: ReadBook.curTextChapter?.title
        chapterName.setOnClickListener { editTitle() }
        toolBar.setOnClickListener { if (chapterName.isEnabled) editTitle() }
        WindowStyle.action(retry, WindowStyle.Action.LINK)
        retry.setOnClickListener { load() }
        contentView.doAfterTextChanged {
            if (busy || model.original == null) return@doAfterTextChanged
            changed = true
            updateActions()
        }
        load()
    }

    override fun onDestroyView() {
        if (model.original != null && changed) {
            model.draft = binding.contentView.text.toString()
            model.selection = binding.contentView.selectionStart
        }
        super.onDestroyView()
    }

    private fun updateActions() = with(binding) {
        val ready = !busy && model.original != null
        chapterName.isEnabled = ready
        contentView.isEnabled = ready
        retry.isVisible = !busy && model.original == null
        toolBar.menu.findItem(R.id.menu_save).isEnabled = ready && contentView.length() > 0
        toolBar.menu.findItem(R.id.menu_reset).isEnabled = !busy && model.chapter != null
        toolBar.menu.findItem(R.id.menu_copy_all).isEnabled = ready
        toolBar.menu.findItem(R.id.menu_discard_body).isVisible = ready && changed
        toolBar.subtitle = when {
            !ready -> null
            contentView.length() == 0 -> getString(R.string.edit_empty)
            else -> getString(if (changed) R.string.edit_pending else R.string.edit_count, contentView.length())
        }
    }

    private fun runEditorTask(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        updateActions()
        binding.rlLoading.visible()
        viewLifecycleOwner.lifecycleScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (model.original != null) requireContext().toastOnUi(R.string.edit_fail)
            } finally {
                busy = false
                if (view != null) {
                    binding.rlLoading.gone()
                    updateActions()
                }
            }
        }
    }

    private fun load(reset: Boolean = false) = runEditorTask {
        val text = withContext(IO) { model.load(reset) }
        binding.chapterName.text = model.chapter?.getDisplayTitle()
        binding.contentView.apply {
            if (reset) model.draft = null
            setText(model.draft ?: text)
            changed = model.draft != null && model.draft != text
            if (changed) setSelection(model.selection.coerceIn(0, length()))
            post {
                if (!isAttachedToWindow || layout == null) return@post
                val position = if (changed) selectionStart else model.offset
                val line = layout.getLineForOffset(position.coerceIn(0, length()))
                scrollTo(0, layout.getLineTop(line))
            }
        }
        if (reset) model.reload()
    }

    private fun saveAndClose() {
        if (busy) {
            if (model.original == null) dismiss()
            return
        }
        val text = binding.contentView.text.toString()
        if (!changed || text == model.original) return dismiss()
        if (text.isEmpty()) {
            requireContext().toastOnUi(R.string.edit_empty)
            return
        }
        runEditorTask {
            withContext(IO) { BookHelp.saveText(checkNotNull(model.book), checkNotNull(model.chapter), text) }
            model.reload()
            dismiss()
        }
    }

    private fun editTitle() {
        val chapter = model.chapter ?: return
        val input = DialogEditTextBinding.inflate(layoutInflater)
        input.editView.setText(chapter.title)
        input.editView.setSingleLine()
        val editor = AlertDialog.Builder(requireContext())
            .setTitle(R.string.edit_chapter_name).setView(input.root)
            .setNegativeButton(R.string.cancel, null).setPositiveButton(R.string.action_save, null)
            .show().applyTint()
        editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val title = input.editView.text.toString().trim()
            if (title.isBlank()) {
                input.editView.error = getString(R.string.edit_name_empty)
                return@setOnClickListener
            }
            editor.dismiss()
            if (title == chapter.title) return@setOnClickListener
            runEditorTask {
                val updated = chapter.copy(title = title)
                withContext(IO) { updated.update() }
                model.chapter = updated
                binding.chapterName.text = updated.getDisplayTitle()
                model.reload()
            }
        }
    }

    private fun confirm(title: Int, message: Int, action: () -> Unit) {
        AlertDialog.Builder(requireContext()).setTitle(title).setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(title) { _, _ -> action() }
            .show().applyTint()
    }

    class ContentEditViewModel : ViewModel() {
        val book = ReadBook.book
        private val index = ReadBook.durChapterIndex
        private val source = ReadBook.bookSource
        val offset = ReadBook.durChapterPos
        var chapter: BookChapter? = null
        var draft: String? = null
        var selection = 0
        var original: String? = null
            private set

        suspend fun load(reset: Boolean): String {
            if (!reset) original?.let { return it }
            val target = checkNotNull(book)
            val entry = checkNotNull(appDb.bookChapterDao.getChapter(target.bookUrl, index))
            chapter = entry
            val raw = when {
                !reset -> BookHelp.getContent(target, entry)
                target.isLocal -> LocalBook.getContent(target, entry, throwOnError = true)
                else -> WebBook.getContentAwait(checkNotNull(source), target, entry, needSave = false)
            }
            check(!raw.isNullOrEmpty())
            val text = ContentProcessor.get(target.name, target.origin)
                .getContent(target, entry, raw, includeTitle = false).toString()
            // Never clear an edited chapter until the replacement has been read successfully.
            if (reset) {
                if (target.isLocal) BookHelp.delContent(target, entry)
                else BookHelp.saveText(target, entry, raw)
            }
            original = text
            return text
        }

        fun reload() {
            if (ReadBook.book?.bookUrl == book?.bookUrl) ReadBook.loadContent(index, resetPageOffset = false)
        }
    }
}
