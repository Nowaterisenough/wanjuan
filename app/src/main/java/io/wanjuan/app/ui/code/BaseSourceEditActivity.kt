package io.wanjuan.app.ui.code

import android.content.Intent
import android.os.Bundle
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.os.bundleOf
import androidx.core.view.isVisible
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import androidx.viewbinding.ViewBinding
import com.google.android.material.tabs.TabLayout
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.applyUiTabTypeface
import io.wanjuan.app.lib.theme.backgroundColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.ui.widget.dialog.UrlOptionDialog
import io.wanjuan.app.ui.widget.keyboard.KeyboardToolPop
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.imeHeight
import io.wanjuan.app.utils.isContentScheme
import io.wanjuan.app.utils.launch
import io.wanjuan.app.utils.navigationBarHeight
import io.wanjuan.app.utils.setOnApplyWindowInsetsListenerCompat
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.showHelp
import io.wanjuan.app.utils.toastOnUi
import java.util.UUID

abstract class BaseSourceEditActivity<VB : ViewBinding, VM : SourceEditViewModel>(
    private val helpPage: String
) : VMBaseActivity<VB, VM>(), KeyboardToolPop.CallBack {
    protected abstract val editorTabs: TabLayout
    protected abstract val editorList: RecyclerView
    protected abstract fun initView()
    protected abstract fun formJson(): String
    protected abstract fun showForm(draft: String?)

    protected val adapter by lazy { SourceEditAdapter() }
    private val softKeyboardTool by lazy { KeyboardToolPop(this, lifecycleScope, binding.root, this) }
    private var draftId = UUID.randomUUID().toString()
    private var formReady = false
    private var returnedField: Intent? = null

    private val selectDoc = registerForActivityResult(HandleFileContract()) { result ->
        result.uri?.let { uri -> sendText(if (uri.isContentScheme()) uri.toString() else uri.path.toString()) }
    }
    private val textEditLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            result.data?.let { if (formReady) applyReturnedField(it) else returnedField = it }
        }
    }

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        savedInstanceState?.getString("formId")?.let { draftId = UUID.fromString(it).toString() }
        softKeyboardTool.attachToWindow(window)
        initView()
        prepareForm(savedInstanceState?.getBoolean("optionsOpen") == true)
        viewModel.initData(intent) {
            showForm(SourceEditSession.readForm(draftId))
            editorTabs.getTabAt(savedInstanceState?.getInt("editTab") ?: 0)?.select()
            formReady = true
            supportFragmentManager.setFragmentResultListener(UrlOptionDialog.RESULT, this) { _, data ->
                applyReturnedField(Intent().putExtras(data))
            }
            returnedField?.let(::applyReturnedField)
            returnedField = null
        }
    }

    private fun prepareForm(optionsOpen: Boolean) {
        val header = binding.root.findViewById<View>(R.id.source_header)
        val options = header.findViewById<View>(R.id.source_options)
        val more = header.findViewById<TextView>(R.id.more_options)
        WindowStyle.action(more, WindowStyle.Action.LINK)
        val config = resources.configuration
        val compact = config.screenWidthDp < 380 || config.fontScale > 1.15f
        fun showOptions(open: Boolean) {
            options.isVisible = open
            more.setText(when {
                open && compact -> R.string.editor_collapse
                compact -> R.string.editor_options
                open -> R.string.source_less_options
                else -> R.string.source_more_options
            })
            val icon = if (open) R.drawable.ic_lucide_chevron_up else R.drawable.ic_lucide_chevron_down
            more.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, icon, 0)
            more.compoundDrawablesRelative[2]?.mutate()?.setTint(more.currentTextColor)
        }
        showOptions(optionsOpen)
        more.setOnClickListener { showOptions(!options.isVisible) }
        editorTabs.apply {
            setBackgroundColor(this@BaseSourceEditActivity.backgroundColor)
            val accent = WindowStyle.accent(context)
            setSelectedTabIndicatorColor(accent)
            setTabTextColors(context.secondaryTextColor, accent)
            applyUiTabTypeface()
        }
        editorList.adapter = adapter
        editorList.viewTreeObserver.addOnGlobalFocusChangeListener { _, next ->
            if (next is EditText) next.postDelayed({ sendText("") }, 120)
        }
        editorList.setOnApplyWindowInsetsListenerCompat { view, insets ->
            header.isVisible = insets.imeHeight == 0
            view.updatePadding(bottom = insets.navigationBarHeight + 12.dpToPx())
            softKeyboardTool.initialPadding = insets.imeHeight
            insets
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        if (formReady) SourceEditSession.saveForm(draftId, formJson())
        outState.putString("formId", draftId)
        outState.putInt("editTab", editorTabs.selectedTabPosition)
        outState.putBoolean("optionsOpen", binding.root.findViewById<View>(R.id.source_options).isVisible)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        if (isFinishing) SourceEditSession.removeForm(draftId)
        super.onDestroy()
        softKeyboardTool.dismiss()
    }

    override fun onPostCreate(savedInstanceState: Bundle?) {
        super.onPostCreate(savedInstanceState)
        if (!LocalConfig.ruleHelpVersionIsLast) showHelp(helpPage)
    }

    override fun onCompatCreateOptionsMenu(menu: Menu): Boolean {
        menuInflater.inflate(R.menu.source_edit, menu)
        return super.onCompatCreateOptionsMenu(menu)
    }

    override fun onMenuOpened(featureId: Int, menu: Menu): Boolean {
        menu.findItem(R.id.menu_auto_complete)?.isChecked = viewModel.autoComplete
        return super.onMenuOpened(featureId, menu)
    }

    override fun onCompatOptionsItemSelected(item: MenuItem): Boolean {
        when (item.itemId) {
            R.id.menu_fullscreen_edit -> editFocusedField()
            R.id.menu_auto_complete -> viewModel.autoComplete = !viewModel.autoComplete
            R.id.menu_help -> showHelp(helpPage)
            else -> return super.onCompatOptionsItemSelected(item)
        }
        return true
    }

    private fun editFocusedField() {
        val edit = currentFocus as? EditText
        val key = edit?.getTag(R.id.tag) as? String
        if (edit == null || key == null) {
            toastOnUi(R.string.please_focus_cursor_on_textbox)
            return
        }
        textEditLauncher.launch(Intent(this, CodeEditActivity::class.java).apply {
            putExtra("fieldKey", key)
            putExtra("fieldTab", editorTabs.selectedTabPosition)
            SourceEditSession.start(this, edit.text.toString())
            putExtra("title", findParentTextInputLayout(edit)?.hint?.toString())
            putExtra("cursorPosition", edit.selectionStart)
        })
    }

    private fun applyReturnedField(data: Intent) {
        val tab = data.getIntExtra("fieldTab", editorTabs.selectedTabPosition)
        editorTabs.getTabAt(tab)?.select()
        val key = data.getStringExtra("fieldKey") ?: return
        val position = adapter.editEntities.indexOfFirst { it.key == key }
        if (position < 0) return
        var cursor = data.getIntExtra("cursorPosition", 0)
        val insertion = data.getStringExtra(UrlOptionDialog.RESULT)
        val field = adapter.editEntities[position]
        if (insertion != null) {
            val text = field.value.orEmpty()
            val start = cursor.coerceIn(0, text.length)
            val end = data.getIntExtra("end", start).coerceIn(start, text.length)
            val edit = editorList.findViewHolderForAdapterPosition(position)?.itemView
                ?.findViewById<EditText>(R.id.editText)
            if (edit?.getTag(R.id.tag) == key) {
                edit.requestFocus()
                edit.setSelection(start, end)
                sendText(insertion)
                return
            }
            field.value = text.replaceRange(start, end, insertion)
            cursor = start + insertion.length
            adapter.notifyItemChanged(position)
        } else SourceEditSession.consume(data)?.let { value ->
            field.value = value
            adapter.notifyItemChanged(position)
        }
        editorList.scrollToPosition(position)
        editorList.post {
            val row = editorList.findViewHolderForAdapterPosition(position)?.itemView ?: return@post
            val edit = row.findViewById<EditText>(R.id.editText) ?: return@post
            if (edit.getTag(R.id.tag) != key) return@post
            edit.requestFocus()
            edit.setSelection(cursor.coerceIn(0, edit.length()))
        }
    }

    override fun onHelpActionSelect(action: String) {
        when (action) {
            "urlOption" -> {
                val edit = currentFocus as? EditText ?: return
                val key = edit.getTag(R.id.tag) as? String ?: return
                val start = minOf(edit.selectionStart, edit.selectionEnd).takeIf { it >= 0 } ?: edit.length()
                showDialogFragment(UrlOptionDialog().apply {
                    arguments = bundleOf(
                        "fieldKey" to key, "fieldTab" to editorTabs.selectedTabPosition,
                        "cursorPosition" to start, "end" to maxOf(start, edit.selectionStart, edit.selectionEnd)
                    )
                })
            }
            "ruleHelp" -> showHelp(helpPage)
            "jsHelp", "regexHelp" -> showHelp(action)
            "selectFile" -> selectDoc.launch { mode = HandleFileContract.FILE }
        }
    }

    override fun sendText(text: String) {
        val edit = currentFocus as? EditText ?: return
        if (text.isNotEmpty()) {
            val start = minOf(edit.selectionStart, edit.selectionEnd)
            val end = maxOf(edit.selectionStart, edit.selectionEnd)
            if (start < 0) edit.append(text) else edit.editableText.replace(start, end, text)
        }
        if (adapter.editEntityMaxLine < 999) return
        edit.post {
            if (!edit.hasFocus() || edit.selectionEnd < 0) return@post
            val layout = edit.layout ?: return@post
            val position = IntArray(2)
            edit.getLocationOnScreen(position)
            val cursorY = position[1] + layout.getLineTop(layout.getLineForOffset(edit.selectionEnd))
            editorList.getLocationOnScreen(position)
            val relativeY = cursorY - position[1]
            val bottom = editorList.height - 120
            if (relativeY !in 0..bottom) {
                val distance = relativeY - bottom / 3
                if (distance != 0 && editorList.canScrollVertically(distance)) {
                    editorList.smoothScrollBy(0, distance)
                }
            }
        }
    }

    override fun onUndoClicked() {
        (currentFocus as? EditText)?.onTextContextMenuItem(android.R.id.undo)
    }

    override fun onRedoClicked() {
        (currentFocus as? EditText)?.onTextContextMenuItem(android.R.id.redo)
    }
}
