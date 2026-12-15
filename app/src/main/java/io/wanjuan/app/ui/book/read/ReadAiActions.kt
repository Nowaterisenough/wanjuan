package io.wanjuan.app.ui.book.read

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentDialog
import androidx.activity.addCallback
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.fragment.app.FragmentActivity
import io.wanjuan.app.R
import io.wanjuan.app.help.ai.AiReadingImages
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import io.wanjuan.app.lib.theme.uiTypeface
import io.wanjuan.app.lib.theme.view.ThemeRadioNoButton
import io.wanjuan.app.ui.config.ConfigActivity
import io.wanjuan.app.ui.config.ConfigTag
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.hideSoftInput
import io.wanjuan.app.utils.setLayout
import io.wanjuan.app.utils.showSoftInput

/** Both readers share the choice of task and the explicit consent step. */
object ReadAiActions {
    fun show(activity: FragmentActivity, manga: Boolean = false, open: (String, Boolean, Boolean) -> Unit) {
        if (checkConfig(activity, manga)) ReadingTaskDialog(activity, manga, open).show()
    }

    fun checkConfig(activity: FragmentActivity, manga: Boolean = false): Boolean {
        val (reason, key) = when {
            AppConfig.aiCurrentProvider == null -> R.string.ai_setup_provider to "aiAddProvider"
            AppConfig.aiCurrentModelConfig == null -> R.string.ai_setup_model to "aiAddModel"
            !AppConfig.aiAssistantEnabled -> R.string.ai_setup_enable to "aiAssistantEnabled"
            else -> return true
        }
        AlertDialog.Builder(activity).setTitle(R.string.ai_read_actions)
            .setMessage(activity.getString(reason) + if (manga) "\n\n" + activity.getString(R.string.ai_manga_note) else "")
            .setPositiveButton(R.string.ai_setting) { _, _ ->
                activity.startActivity(Intent(activity, ConfigActivity::class.java)
                    .putExtra("configTag", ConfigTag.AI_CONFIG)
                    .putExtra(ConfigActivity.EXTRA_FOCUS_PREFERENCE, key))
            }.setNegativeButton(R.string.dialog_cancel, null).show().applyTint()
        return false
    }

    fun confirm(activity: FragmentActivity, manga: Boolean, proceed: () -> Unit) {
        AlertDialog.Builder(activity).setTitle(R.string.ai_scope_confirm)
            .setMessage(scope(activity, manga, false) + "\n\n" + disclosure(activity, manga))
            .setPositiveButton(R.string.ai_scope_send) { _, _ -> proceed() }
            .setNegativeButton(R.string.dialog_cancel, null).show().applyTint()
    }

    private fun scope(context: Context, manga: Boolean, wholeChapter: Boolean): String = when {
        !manga -> context.getString(R.string.ai_scope_chapter)
        wholeChapter -> context.getString(R.string.ai_scope_images, AiReadingImages.MAX_PAGES)
        else -> context.getString(R.string.ai_scope_page)
    }

    private fun disclosure(context: Context, manga: Boolean): String =
        context.getString(R.string.ai_scope_notice) +
            if (manga) "\n" + context.getString(R.string.ai_manga_note) else ""

    private enum class Task(val title: Int, val description: Int, val icon: Int) {
        PAGE(R.string.ai_read_page_title, R.string.ai_read_page_desc, R.drawable.ic_lucide_layout_grid),
        IMAGES(R.string.ai_read_images_title, R.string.ai_read_images_desc, R.drawable.ic_lucide_book_open_text),
        TEXT(R.string.ai_read_chapter_title, R.string.ai_read_chapter_desc, R.drawable.ic_lucide_book_open_text),
        PERSON(R.string.ai_read_name_title, R.string.ai_read_name_desc, R.drawable.ic_lucide_user),
        CHAT(R.string.ai_read_custom, R.string.ai_read_custom_desc, R.drawable.ic_lucide_pencil)
    }

    private class ReadingTaskDialog(
        activity: FragmentActivity,
        private val manga: Boolean,
        private val open: (String, Boolean, Boolean) -> Unit
    ) : ComponentDialog(activity) {
        private val header = label(18f, bold = true)
        private val body = column()
        private val scroll = ScrollView(context).apply { addView(body, -1, -2) }
        private val back = TextView(context).apply {
            setText(R.string.back)
            WindowStyle.action(this, WindowStyle.Action.SECONDARY)
            setOnClickListener { menu() }
        }
        private val send = TextView(context).apply { WindowStyle.action(this, WindowStyle.Action.PRIMARY) }
        private val footer = LinearLayout(context).apply {
            gravity = Gravity.END or Gravity.CENTER_VERTICAL
            addView(back)
            addView(send)
        }
        private val name = EditText(context).apply {
            setSingleLine()
            setHint(R.string.ai_scope_name)
            WindowStyle.field(this)
            doAfterTextChanged { send.isEnabled = !it.isNullOrBlank() }
        }
        private var online = false

        init {
            val root = column().apply {
                setPadding(16.dpToPx(), 8.dpToPx(), 16.dpToPx(), 12.dpToPx())
                addView(LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    addView(header, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(ImageButton(context).apply {
                        contentDescription = context.getString(R.string.close)
                        setImageResource(R.drawable.ic_close_x)
                        imageTintList = ColorStateList.valueOf(context.getCompatColor(R.color.secondaryText))
                        background = selectable()
                        setOnClickListener { dismiss() }
                    }, 44.dpToPx(), 44.dpToPx())
                }, -1, -2)
                addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
                addView(footer, -1, -2)
            }
            setContentView(root)
            menu()
        }

        override fun onStart() {
            super.onStart()
            window?.setBackgroundDrawable(context.dialogSurfaceBackground)
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            setLayout(0.9f, ViewGroup.LayoutParams.WRAP_CONTENT)
            onBackPressedDispatcher.addCallback(this) { if (footer.isVisible) menu() else dismiss() }
        }

        private fun column() = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        private fun label(size: Float, secondary: Boolean = false, bold: Boolean = false) = TextView(context).apply {
            setTextColor(context.getCompatColor(if (secondary) R.color.secondaryText else R.color.primaryText))
            textSize = size
            typeface = Typeface.create(context.uiTypeface(), if (bold) Typeface.BOLD else Typeface.NORMAL)
            setPadding(0, 3.dpToPx(), 0, 3.dpToPx())
        }

        private fun selectable() = UiCorner.actionSelector(Color.TRANSPARENT,
            context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context))

        private fun menu() {
            if (name.isAttachedToWindow) name.hideSoftInput()
            header.setText(R.string.ai_read_actions)
            footer.isVisible = false
            body.removeAllViews()
            val options = if (manga) listOf(Task.PAGE, Task.IMAGES, Task.PERSON, Task.CHAT)
                else listOf(Task.TEXT, Task.PERSON, Task.CHAT)
            for (task in options) {
                val row = LinearLayout(context).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(6.dpToPx(), 8.dpToPx(), 4.dpToPx(), 8.dpToPx())
                    isFocusable = true
                    background = selectable()
                    addView(ImageView(context).apply {
                        setImageResource(task.icon)
                        imageTintList = ColorStateList.valueOf(WindowStyle.accent(context))
                    }, 22.dpToPx(), 22.dpToPx())
                    addView(column().apply {
                        setPadding(12.dpToPx(), 0, 6.dpToPx(), 0)
                        addView(label(15f, bold = true).apply { setText(task.title) })
                        addView(label(13f, secondary = true).apply {
                            text = context.getString(task.description, AiReadingImages.MAX_PAGES)
                        })
                    }, LinearLayout.LayoutParams(0, -2, 1f))
                    addView(ImageView(context).apply {
                        setImageResource(R.drawable.ic_lucide_chevron_right)
                        imageTintList = ColorStateList.valueOf(context.getCompatColor(R.color.secondaryText))
                    }, 18.dpToPx(), 18.dpToPx())
                    setOnClickListener { details(task) }
                }
                body.addView(row, -1, -2)
            }
            scroll.scrollTo(0, 0)
        }

        private fun details(task: Task) {
            header.setText(task.title)
            body.removeAllViews()
            footer.isVisible = true
            send.isEnabled = task != Task.PERSON || !name.text.isNullOrBlank()
            send.setText(if (task == Task.CHAT) R.string.ai_scope_open else R.string.ai_scope_send)
            val isChapter = task == Task.IMAGES
            if (task == Task.PERSON) addCharacterFields()
            val model = listOfNotNull(AppConfig.aiCurrentProvider?.name, AppConfig.aiCurrentModelConfig?.modelId)
                .joinToString(" · ")
            body.addView(label(14f, bold = true).apply {
                text = scope(context, manga, isChapter)
            })
            body.addView(label(13f, secondary = true).apply { text = model })
            body.addView(label(14f, secondary = true).apply {
                text = disclosure(context, manga)
                setPadding(0, 8.dpToPx(), 0, 16.dpToPx())
            })
            send.setOnClickListener {
                val web = task == Task.PERSON && online
                val person = name.text.toString().trim()
                if (task == Task.PERSON && person.isBlank()) return@setOnClickListener
                val question = when (task) {
                    Task.PAGE -> "请分析当前漫画页的主要内容、人物关系、关键对白和画面细节；看不清的文字请说明，不要猜测。"
                    Task.TEXT, Task.IMAGES -> "请分析所提供章节的主要内容，按情节梗概、关键事件、人物关系、主题与伏笔组织回答，并给出原文或画面依据。不要泄露后续章节。"
                    Task.CHAT -> ""
                    Task.PERSON -> if (web) "请联网检索人物「$person」的生平、主要事迹、人物关系和时间线。先核对其属于本书角色还是同名真实人物，区分原著设定与历史事实。提供可点击来源；查不到请明确说明。涉及后续剧情请放在单独标记的剧透部分。"
                        else "仅依据提供的章节内容，梳理人物「$person」的生平线索、主要事迹和人物关系。缺少的信息请明确说明，不推测后续剧情。"
                }
                if (name.isAttachedToWindow) name.hideSoftInput()
                dismiss()
                open(question, web, isChapter)
            }
            scroll.scrollTo(0, 0)
        }

        private fun addCharacterFields() {
            body.addView(name, -1, -2)
            val warning = label(13f, secondary = true).apply {
                setText(R.string.ai_scope_web_alert)
                isVisible = online
            }
            val choices = RadioGroup(context).apply {
                orientation = LinearLayout.HORIZONTAL
                background = UiCorner.opaqueRounded(context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context))
                for (option in listOf(R.string.ai_scope_local, R.string.ai_scope_online)) {
                    addView(ThemeRadioNoButton(context, null).apply {
                        id = View.generateViewId()
                        buttonDrawable = null
                        gravity = Gravity.CENTER
                        setText(option)
                    }, RadioGroup.LayoutParams(0, -2, 1f).apply {
                        val gap = 3.dpToPx()
                        setMargins(gap, gap, gap, gap)
                    })
                }
                check(getChildAt(if (online) 1 else 0).id)
                setOnCheckedChangeListener { group, checkedId ->
                    online = group.getChildAt(1).id == checkedId
                    warning.isVisible = online
                }
            }
            body.addView(choices, LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = 10.dpToPx()
                bottomMargin = 10.dpToPx()
            })
            body.addView(warning)
            name.setSelection(name.length())
            name.requestFocus()
            name.post { if (name.isAttachedToWindow) name.showSoftInput() }
        }
    }
}
