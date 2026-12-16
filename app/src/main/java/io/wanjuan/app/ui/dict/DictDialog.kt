package io.wanjuan.app.ui.dict

import android.content.Intent
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.os.Bundle
import android.text.method.LinkMovementMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.textclassifier.TextClassifier
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.view.doOnLayout
import androidx.core.view.isVisible
import androidx.fragment.app.viewModels
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.request.RequestOptions
import com.google.android.material.tabs.TabLayout
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin
import io.noties.markwon.image.glide.GlideImagesPlugin
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseDialogFragment
import io.wanjuan.app.data.entities.DictRule
import io.wanjuan.app.databinding.DialogDictBinding
import io.wanjuan.app.help.GlideImageGetter
import io.wanjuan.app.help.TextViewTagHandler
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.ui.dict.rule.DictRuleActivity
import io.wanjuan.app.ui.widget.dialog.PhotoDialog
import io.wanjuan.app.ui.widget.segmentSelection
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.setHtml
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.setMarkdown
import io.wanjuan.app.utils.showDialogFragment
import io.wanjuan.app.utils.toastOnUi
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 词典
 */
class DictDialog() : BaseDialogFragment(R.layout.dialog_dict) {

    constructor(word: String) : this() {
        arguments = Bundle().apply {
            putString("word", word)
        }
    }

    private val viewModel by viewModels<DictViewModel>()
    private val binding by viewBinding(DialogDictBinding::bind)
    private val word get() = requireArguments().getString("word").orEmpty()
    private var images: GlideImageGetter? = null
    private var loadingRules: Job? = null
    private var lookup: Job? = null
    private var current: DictRule? = null
    private val manage = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        loadRules(current?.name)
    }

    override fun onStart() {
        super.onStart()
        binding.tvDict.maxHeight = (resources.displayMetrics.heightPixels * .52f).toInt()
        setLayout(0.92f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString("dictionary", current?.name)
    }

    override fun onFragmentCreated(view: View, savedInstanceState: Bundle?) {
        if (word.isEmpty()) {
            toastOnUi(R.string.cannot_empty)
            dismiss()
            return
        }
        binding.word.text = word
        binding.close.setOnClickListener { dismiss() }
        binding.rules.setOnClickListener { openRules() }
        WindowStyle.action(binding.retry, WindowStyle.Action.PRIMARY)
        if (!AppConfig.isEInkMode) with(binding.tabLayout) {
            val fill = WindowStyle.selectionFill(context)
            val indicator = UiCorner.opaqueRounded(fill, UiCorner.actionRadius(context))
            setSelectedTabIndicator(InsetDrawable(indicator, 3.dpToPx()))
            setSelectedTabIndicatorColor(fill)
            setSelectedTabIndicatorGravity(TabLayout.INDICATOR_GRAVITY_STRETCH)
        }
        binding.tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabReselected(tab: TabLayout.Tab) {
                if (binding.notice.isVisible) search(tab.tag as DictRule)
                else binding.tvDict.scrollTo(0, 0)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit

            override fun onTabSelected(tab: TabLayout.Tab) {
                updateDictTabs()
                search(tab.tag as DictRule)
            }
        })
        binding.root.doOnLayout { loadRules(savedInstanceState?.getString("dictionary")) }
    }

    private fun openRules() {
        manage.launch(Intent(requireContext(), DictRuleActivity::class.java))
    }

    private fun loadRules(preferred: String?) {
        loadingRules?.cancel()
        lookup?.cancel()
        binding.notice.isVisible = false
        binding.rotateLoading.visible()
        loadingRules = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val rules = viewModel.enabledRules()
                val tabs = binding.tabLayout
                tabs.segmentSelection.reset()
                tabs.removeAllTabs()
                tabs.isVisible = rules.isNotEmpty()
                if (rules.isEmpty()) {
                    current = null
                    notice(getString(R.string.dict_disabled), R.string.dict_open_rules, ::openRules)
                    return@launch
                }
                rules.forEach { rule ->
                    tabs.addTab(tabs.newTab().apply {
                        customView = TextView(requireContext()).apply {
                            text = rule.name
                            gravity = Gravity.CENTER
                            textSize = 14f
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.END
                            setPadding(12.dpToPx(), 8.dpToPx(), 12.dpToPx(), 8.dpToPx())
                        }
                        contentDescription = rule.name
                        tag = rule
                    }, false)
                }
                tabs.getTabAt(rules.indexOfFirst { it.name == preferred }.coerceAtLeast(0))?.select()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(e.localizedMessage ?: getString(R.string.dict_lookup_failed)) { loadRules(preferred) }
            }
        }
    }

    private fun updateDictTabs() = with(binding.tabLayout) {
        val selected = WindowStyle.selectionContent(context)
        val secondary = context.getCompatColor(R.color.secondaryText)
        val selection = segmentSelection
        selection.moveTo(tabCount, selectedTabPosition, isShown && isLaidOut) {
            for (index in 0 until tabCount) {
                val label = getTabAt(index)?.customView as? TextView ?: continue
                label.setTextColor(selection.labelColor(index, selected, secondary))
                if (AppConfig.isEInkMode) {
                    label.background = if (index == selectedTabPosition) UiCorner.opaqueRounded(
                        context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context)) else null
                }
            }
        }
    }

    private fun notice(message: String, label: Int = R.string.dict_again, action: () -> Unit) = with(binding) {
        rotateLoading.inVisible()
        notice.isVisible = true
        status.text = message
        retry.setText(label)
        retry.setOnClickListener { action() }
        tvDict.minimumHeight = 0
        tvDict.isVisible = false
    }

    private fun search(rule: DictRule) {
        lookup?.cancel()
        current = rule
        images?.clear()
        images = null
        binding.run {
            // Hold the previous height while the next definition is loading.
            tvDict.minimumHeight = tvDict.height
            tvDict.text = ""
            tvDict.scrollTo(0, 0)
            tvDict.movementMethod = LinkMovementMethod.getInstance()
            tvDict.isVisible = true
            notice.isVisible = false
            rotateLoading.visible()
        }
        // Cancelling the entire job also cancels Markdown parsing for the previous tab.
        lookup = viewLifecycleOwner.lifecycleScope.launch {
            try {
                val content = viewModel.search(rule, word)
                if (content.isBlank()) {
                    notice(getString(R.string.dict_empty_result)) { search(rule) }
                    return@launch
                }
                render(rule, content)
                binding.tvDict.minimumHeight = 0
                binding.rotateLoading.inVisible()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val details = e.localizedMessage.orEmpty()
                notice(listOf(getString(R.string.dict_lookup_failed), details)
                    .filter { it.isNotBlank() }.joinToString("\n")) { search(rule) }
            }
        }
    }

    private suspend fun render(rule: DictRule, content: String) {
        val text = binding.tvDict
        val available = (text.width - text.paddingLeft - text.paddingRight).coerceAtLeast(1)
        val trimmed = content.trimStart()
        if (trimmed.startsWith("<md>")) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) text.setTextClassifier(TextClassifier.NO_OP)
            val markwon = Markwon.builder(requireContext())
                .usePlugin(GlideImagesPlugin.create(Glide.with(this)
                    .applyDefaultRequestOptions(RequestOptions().override(available).encodeQuality(88))))
                .usePlugin(HtmlPlugin.create())
                .usePlugin(TablePlugin.create(requireContext()))
                .build()
            val source = trimmed.substring(4).trimEnd().removeSuffix("</md>")
            val markdown = withContext(IO) { markwon.toMarkdown(source) }
            text.setMarkdown(markwon, markdown) { showDialogFragment(PhotoDialog(it)) }
            return
        }
        val handler = TextViewTagHandler(object : TextViewTagHandler.OnButtonClickListener {
            override fun onButtonClick(name: String, click: String) {
                viewModel.onButtonClick(rule, "button $name", click)
            }
        })
        images = GlideImageGetter(requireContext(), text, viewLifecycleOwner.lifecycle, available)
        text.setHtml(content, images, handler,
            imgOnLongClickListener = { showDialogFragment(PhotoDialog(it)) },
            imgOnClickListener = { viewModel.onButtonClick(rule, "image", it) })
    }

    override fun onDestroyView() {
        lookup?.cancel()
        lookup = null
        loadingRules?.cancel()
        loadingRules = null
        images?.clear()
        images = null
        super.onDestroyView()
    }
}
