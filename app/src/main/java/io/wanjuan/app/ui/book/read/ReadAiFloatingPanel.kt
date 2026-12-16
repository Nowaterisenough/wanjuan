package io.wanjuan.app.ui.book.read

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.AttributeSet
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.inputmethod.EditorInfo
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.PopupMenu
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import androidx.core.view.doOnLayout
import androidx.core.view.isGone
import androidx.core.view.isVisible
import androidx.core.widget.doAfterTextChanged
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import io.noties.markwon.Markwon
import io.noties.markwon.ext.tables.TablePlugin
import io.noties.markwon.html.HtmlPlugin
import io.wanjuan.app.R
import io.wanjuan.app.databinding.ItemReadAiMessageBinding
import io.wanjuan.app.databinding.ViewReadAiFloatingPanelBinding
import io.wanjuan.app.help.ai.AiChatService
import io.wanjuan.app.help.ai.AiReadingImages
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.accentColor
import io.wanjuan.app.lib.theme.backgroundColor
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.lib.theme.secondaryTextColor
import io.wanjuan.app.ui.main.ai.AiChatMessage
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.applyTint
import io.wanjuan.app.utils.dpToPx
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.hideSoftInput
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.setMarkdown
import io.wanjuan.app.utils.showSoftInput
import io.wanjuan.app.utils.toastOnUi
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ReadAiFloatingPanel @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : LinearLayout(context, attrs) {

    data class ReadContext(
        val bookUrl: String,
        val bookName: String,
        val author: String,
        val sourceName: String,
        val chapterTitle: String,
        val chapterIndex: Int,
        val selectedText: String,
        val chapterContent: String = "",
        val contentScope: String = "",
        val imageUrls: List<String> = emptyList(),
        val sourceOrigin: String? = null,
        val webSearch: Boolean = false
    )

    data class Anchor(
        val centerX: Int,
        val topY: Int,
        val bottomY: Int
    )

    private val binding = ViewReadAiFloatingPanelBinding.inflate(LayoutInflater.from(context), this, true)
    private val markwon: Markwon by lazy {
        Markwon.builder(context)
            .usePlugin(HtmlPlugin.create())
            .usePlugin(TablePlugin.create(context))
            .build()
    }
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm", Locale.getDefault())
    private val messageAdapter = MessageAdapter()
    private var lifecycleOwner: LifecycleOwner? = null
    private var readContext: ReadContext? = null
    private var currentSessionId: String = ""
    private var draftSession: ReadAiSession? = null
    private var answerJob: Job? = null
    private var requestGeneration = 0
    private var preparedImages: List<String>? = null
    private var showingHistory = false
    private var streamingAssistantContent: String? = null
    private var streamingAssistantMessageId: String? = null
    private var downRawX = 0f
    private var downRawY = 0f
    private var startX = 0f
    private var startY = 0f
    private val viewport = Rect()
    private val parentOrigin = IntArray(2)
    private var visibleTop = 0
    private var visibleBottom = 0
    private var followReply = true
    private val fitListener = ViewTreeObserver.OnGlobalLayoutListener { fitVisibleArea() }

    init {
        orientation = VERTICAL
        binding.answerContainer.layoutManager = LinearLayoutManager(context).apply {
            stackFromEnd = true
        }
        binding.answerContainer.adapter = messageAdapter
        binding.answerContainer.itemAnimator = null
        binding.answerContainer.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(list: RecyclerView, dx: Int, dy: Int) {
                if (list.scrollState != RecyclerView.SCROLL_STATE_IDLE || dy < 0) {
                    followReply = !list.canScrollVertically(1)
                } else if (!list.canScrollVertically(1)) followReply = true
                binding.latestAnswer.isVisible = !showingHistory && !followReply && list.canScrollVertically(1)
            }
        })
        binding.latestAnswer.setTextColor(WindowStyle.accent(context))
        binding.latestAnswer.setOnClickListener {
            followReply = true
            scrollToReply()
        }
        binding.emptyPrompt.setOnClickListener { binding.etQuestion.showSoftInput() }
        binding.etQuestion.doAfterTextChanged { updateSendButtonState() }
        binding.btnClose.setOnClickListener { close() }
        binding.btnNewChat.setOnClickListener { startNewChat() }
        binding.btnHistory.setOnClickListener { toggleHistory() }
        binding.btnSend.setOnClickListener {
            if (answerJob?.isActive == true) {
                stopAnswer()
            } else {
                askFromInput()
            }
        }
        binding.etQuestion.setOnEditorActionListener { _, actionId, _ ->
            if (AppConfig.aiEnterToSend && actionId == EditorInfo.IME_ACTION_SEND && answerJob?.isActive != true) {
                askFromInput()
                true
            } else {
                false
            }
        }
        binding.dragHandle.setOnTouchListener { _, event -> handleDrag(event) }
        applyTheme()
    }

    fun attach(lifecycleOwner: LifecycleOwner) {
        this.lifecycleOwner = lifecycleOwner
    }

    fun open(readContext: ReadContext, anchor: Anchor? = null) {
        stopAnswer()
        this.readContext = readContext
        preparedImages = null
        currentSessionId = ensureSession(readContext, createNew = true).id
        showingHistory = false
        showMessages()
        binding.tvContext.text = buildContextLabel(readContext)
        binding.etQuestion.setText("")
        animate().cancel()
        translationY = 0f
        if (visibility != VISIBLE) {
            alpha = 0f
            visibility = VISIBLE
        } else {
            visibility = VISIBLE
        }
        bringToFront()
        viewTreeObserver.removeOnGlobalLayoutListener(fitListener)
        viewTreeObserver.addOnGlobalLayoutListener(fitListener)
        doOnLayout {
            if (anchor != null) {
                placeNearAnchor(anchor)
            }
            ensureInsideParent()
            if (alpha < 1f) {
                animate()
                    .alpha(1f)
                    .setDuration(160L)
                    .start()
            }
        }
        if (readContext.selectedText.isNotBlank()) {
            ask(readContext.selectedText)
        }
    }

    fun handleBack() {
        if (showingHistory) toggleHistory() else close()
    }

    fun close() {
        viewTreeObserver.removeOnGlobalLayoutListener(fitListener)
        binding.etQuestion.hideSoftInput()
        binding.etQuestion.clearFocus()
        stopAnswer()
        preparedImages = null
        updateSendButtonState()
        visibility = GONE
    }

    private fun stopAnswer() {
        val context = readContext
        val partial = streamingAssistantContent
        requestGeneration++
        answerJob?.cancel()
        answerJob = null
        streamingAssistantContent = null
        streamingAssistantMessageId = null
        if (context != null) {
            val pending = currentBookHistory(context).sessions
                .firstOrNull { it.id == currentSessionId }
                ?.messages
                ?.lastOrNull()
            if (pending?.role == ReadAiMessage.Role.ASSISTANT &&
                pending.content == resources.getString(R.string.ai_chat_thinking)
            ) {
                replaceMessage(context, pending.id, listOfNotNull(
                    partial?.takeIf { it.isNotBlank() }, resources.getString(R.string.ai_chat_cancelled)
                ).joinToString("\n\n"))
            }
        }
        updateSendButtonState()
        if (!showingHistory) renderCurrentSession()
    }

    private fun startNewChat() {
        val context = readContext ?: return
        stopAnswer()
        currentSessionId = ensureSession(context, createNew = true).id
        showingHistory = false
        showMessages()
        binding.tvContext.text = buildContextLabel(context)
    }

    private fun askFromInput() {
        val question = binding.etQuestion.text?.toString().orEmpty().trim()
        if (question.isBlank() || answerJob?.isActive == true) return
        binding.etQuestion.setText("")
        showingHistory = false
        showMessages()
        ask(question)
    }

    private fun ask(question: String) {
        val context = readContext ?: return
        val owner = lifecycleOwner ?: return
        stopAnswer()
        val generation = ++requestGeneration
        val requestSessionId = currentSessionId
        appendMessage(context, ReadAiMessage.Role.USER, question)
        val pendingAssistantId = appendMessage(
            context, ReadAiMessage.Role.ASSISTANT, resources.getString(R.string.ai_chat_thinking)
        )
        val requestMessages = buildRequestMessages(context, question)
        streamingAssistantMessageId = pendingAssistantId
        answerJob = owner.lifecycleScope.launch {
            try {
                val images = preparedImages ?: withContext(IO) {
                    AiReadingImages.load(context.imageUrls, context.sourceOrigin)
                }
                preparedImages = images
                val result = withContext(IO) {
                    val messages = requestMessages.dropLast(1) + requestMessages.last().copy(imageDataUrls = images)
                    AiChatService.chatStream(
                        messages = messages,
                        onPartial = { partial ->
                            post {
                                if (generation == requestGeneration) {
                                    streamingAssistantContent = partial
                                    if (!showingHistory) renderCurrentSession()
                                }
                            }
                        },
                        includeStructuredBlocks = false,
                        reading = true,
                        webSearch = context.webSearch
                    )
                }
                if (generation == requestGeneration) {
                    replaceMessage(context, pendingAssistantId, result, requestSessionId)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (generation == requestGeneration) {
                    replaceMessage(context, pendingAssistantId,
                        resources.getString(R.string.ai_request_failed, e.localizedMessage.orEmpty()), requestSessionId)
                }
            } finally {
                if (generation == requestGeneration) {
                    streamingAssistantContent = null
                    streamingAssistantMessageId = null
                    answerJob = null
                    updateSendButtonState()
                    if (!showingHistory) renderCurrentSession()
                }
            }
        }
        updateSendButtonState()
    }

    override fun onDetachedFromWindow() {
        if (viewTreeObserver.isAlive) viewTreeObserver.removeOnGlobalLayoutListener(fitListener)
        stopAnswer()
        preparedImages = null
        super.onDetachedFromWindow()
    }

    private fun showMessages() = with(binding) {
        showingHistory = false
        followReply = true
        btnHistory.setImageResource(R.drawable.ic_history)
        btnHistory.contentDescription = resources.getString(R.string.history)
        tvTitle.setText(R.string.ask_ai)
        historyContainer.isGone = true
        answerContainer.isVisible = true
        inputContainer.isVisible = true
        latestAnswer.isGone = true
        renderCurrentSession()
    }

    private fun renderCurrentSession() {
        val context = readContext ?: return
        val session = currentBookHistory(context).sessions.firstOrNull { it.id == currentSessionId }
        val messages = session?.messages.orEmpty()
        val displayMessages = streamingAssistantContent?.let { partial ->
            messages.dropLast(1) + (messages.lastOrNull()?.copy(content = partial)
                ?: ReadAiMessage(role = ReadAiMessage.Role.ASSISTANT, content = partial))
        } ?: messages
        binding.emptyPrompt.isVisible = displayMessages.isEmpty() && !showingHistory
        messageAdapter.streamingMessageId = streamingAssistantMessageId
        messageAdapter.submit(displayMessages)
        if (followReply) scrollToReply()
    }

    private fun scrollToReply() = with(binding) {
        latestAnswer.isGone = true
        answerContainer.post {
            if (followReply && !showingHistory && messageAdapter.itemCount > 0) {
                answerContainer.scrollToPosition(messageAdapter.itemCount - 1)
            }
        }
    }

    private fun toggleHistory() {
        if (showingHistory) {
            showMessages()
            return
        }
        showingHistory = true
        binding.run {
            etQuestion.hideSoftInput()
            etQuestion.clearFocus()
            btnHistory.setImageResource(R.drawable.ic_lucide_arrow_left)
            btnHistory.contentDescription = resources.getString(R.string.ai_scope_back)
            tvTitle.setText(R.string.ai_session_history)
            inputContainer.isGone = true
            answerContainer.isGone = true
            latestAnswer.isGone = true
            emptyPrompt.isGone = true
            historyContainer.isVisible = true
        }
        renderHistory()
    }

    private fun renderHistory() {
        val context = readContext ?: return
        val sessions = currentBookHistory(context).sessions
        binding.historyList.removeAllViews()
        if (sessions.isEmpty()) {
            binding.historyList.addView(makeHistoryEmptyView())
            return
        }
        sessions.forEach { session ->
            binding.historyList.addView(makeHistoryItem(session))
        }
        binding.historyList.addView(makeClearAllView())
    }

    private fun makeHistoryEmptyView(): View {
        return TextView(context).apply {
            text = resources.getString(R.string.ai_read_history_empty)
            setTextColor(context.secondaryTextColor)
            textSize = 14f
            setPadding(12.dpToPx(), 18.dpToPx(), 12.dpToPx(), 18.dpToPx())
        }
    }

    private fun makeHistoryItem(session: ReadAiSession): View {
        val row = LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val active = session.id == currentSessionId
            isSelected = active
            val radius = UiCorner.actionRadius(context)
            background = if (active) WindowStyle.filledBackground(WindowStyle.selectionFill(context), radius)
                else UiCorner.actionSelector(context.getCompatColor(R.color.background_menu),
                    context.getCompatColor(R.color.divider), radius)
            setPadding(12.dpToPx(), 10.dpToPx(), 8.dpToPx(), 10.dpToPx())
            val lp = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT)
            lp.setMargins(0, 0, 0, 8.dpToPx())
            layoutParams = lp
        }
        val titleView = TextView(context).apply {
            text = buildString {
                append(session.title.ifBlank { resources.getString(R.string.ai_new_chat) })
                if (session.chapterTitle.isNotBlank()) append("\n").append(session.chapterTitle)
                append(" · ").append(timeFormat.format(Date(session.updatedAt)))
            }
            setTextColor(if (row.isSelected) WindowStyle.selectionContent(context) else context.primaryTextColor)
            textSize = 13f
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        row.addView(titleView, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        val deleteView = TextView(context).apply {
            setText(R.string.delete)
            WindowStyle.action(this, WindowStyle.Action.REMOVE)
            if (row.isSelected) setTextColor(WindowStyle.selectionContent(context))
            contentDescription = resources.getString(R.string.delete) + " · " + session.title
            setOnClickListener { confirmDelete(R.string.ai_session_delete) { deleteSession(session.id) } }
        }
        row.addView(deleteView, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        row.setOnClickListener {
            stopAnswer()
            currentSessionId = session.id
            setCurrentSession(readContext ?: return@setOnClickListener, session.id)
            showingHistory = false
            showMessages()
        }
        row.setOnLongClickListener {
            confirmDelete(R.string.ai_session_delete) { deleteSession(session.id) }
            true
        }
        return row
    }

    private fun makeClearAllView(): View {
        return TextView(context).apply {
            text = resources.getString(R.string.ai_read_clear_history)
            WindowStyle.action(this, WindowStyle.Action.REMOVE)
            setOnClickListener { confirmClearHistory() }
        }
    }

    private fun ensureSession(context: ReadContext, createNew: Boolean): ReadAiSession {
        val history = currentBookHistory(context)
        if (!createNew) {
            val current = history.sessions.firstOrNull { it.id == history.currentSessionId }
                ?: history.sessions.firstOrNull()
            if (current != null) return current
        }
        val session = ReadAiSession(
            title = context.selectedText.lineSequence().firstOrNull()?.take(24).orEmpty()
                .ifBlank { resources.getString(R.string.ai_new_chat) },
            chapterTitle = context.chapterTitle,
            chapterIndex = context.chapterIndex
        )
        // Empty sessions are intentionally excluded from persisted history by AppConfig.
        draftSession = session
        return session
    }

    private fun appendMessage(context: ReadContext, role: ReadAiMessage.Role, content: String): String {
        val message = ReadAiMessage(role = role, content = content)
        updateCurrentSession(context) { session ->
            val title = if (session.messages.none { it.role == ReadAiMessage.Role.USER } && role == ReadAiMessage.Role.USER) {
                content.lineSequence().firstOrNull().orEmpty().take(24)
            } else {
                session.title
            }
            session.copy(
                title = title,
                updatedAt = System.currentTimeMillis(),
                messages = session.messages + message
            )
        }
        if (!showingHistory) renderCurrentSession()
        return message.id
    }

    private fun replaceMessage(
        context: ReadContext,
        messageId: String,
        content: String,
        sessionId: String = currentSessionId
    ) {
        updateSession(context, sessionId) { session ->
            session.copy(
                updatedAt = System.currentTimeMillis(),
                messages = session.messages.map {
                    if (it.id == messageId) it.copy(content = content) else it
                }
            )
        }
    }

    private fun deleteMessage(context: ReadContext, messageId: String) {
        stopAnswer()
        updateSession(context, currentSessionId) { session ->
            session.copy(
                updatedAt = System.currentTimeMillis(),
                messages = session.messages.filterNot { it.id == messageId }
            )
        }
        renderCurrentSession()
    }

    private fun deleteSession(sessionId: String) {
        stopAnswer()
        val context = readContext ?: return
        val history = currentBookHistory(context)
        val sessions = history.sessions.filterNot { it.id == sessionId }
        if (sessions.isEmpty()) {
            AppConfig.aiReadHistoryList = AppConfig.aiReadHistoryList.filterNot { it.bookUrl == context.bookUrl }
            currentSessionId = ""
        } else {
            val nextId = if (currentSessionId == sessionId) sessions.first().id else currentSessionId
            currentSessionId = nextId
            saveBookHistory(
                context,
                history.copy(
                    updatedAt = System.currentTimeMillis(),
                    currentSessionId = nextId,
                    sessions = sessions
                )
            )
        }
        if (showingHistory) renderHistory() else renderCurrentSession()
    }

    private fun confirmDelete(message: Int, onDelete: () -> Unit) {
        AlertDialog.Builder(context).setMessage(message)
            .setNegativeButton(R.string.cancel, null)
            .setPositiveButton(R.string.delete) { _, _ -> onDelete() }
            .show().applyTint()
    }

    private fun confirmClearHistory() {
        val context = readContext ?: return
        AlertDialog.Builder(this.context)
            .setMessage(R.string.ai_read_clear_history_confirm)
            .setNegativeButton(R.string.dialog_cancel, null)
            .setPositiveButton(R.string.dialog_confirm) { _, _ ->
                stopAnswer()
                AppConfig.aiReadHistoryList =
                    AppConfig.aiReadHistoryList.filterNot { it.bookUrl == context.bookUrl }
                currentSessionId = ""
                if (showingHistory) renderHistory() else renderCurrentSession()
            }
            .show().applyTint()
    }

    private fun updateCurrentSession(context: ReadContext, mapper: (ReadAiSession) -> ReadAiSession) {
        updateSession(context, currentSessionId, mapper)
    }

    private fun updateSession(
        context: ReadContext,
        sessionId: String,
        mapper: (ReadAiSession) -> ReadAiSession
    ) {
        val history = currentBookHistory(context)
        val session = history.sessions.firstOrNull { it.id == sessionId }
            ?: draftSession?.takeIf { it.id == sessionId }
            ?: ensureSession(context, createNew = true)
        val mapped = mapper(session)
        draftSession = null
        saveBookHistory(
            context,
            history.copy(
                updatedAt = System.currentTimeMillis(),
                currentSessionId = mapped.id,
                sessions = listOf(mapped) + history.sessions.filterNot { it.id == mapped.id }
            )
        )
    }

    private fun setCurrentSession(context: ReadContext, sessionId: String) {
        saveBookHistory(context, currentBookHistory(context).copy(currentSessionId = sessionId))
    }

    private fun currentBookHistory(context: ReadContext): ReadAiBookHistory {
        return AppConfig.aiReadHistoryList.firstOrNull { it.bookUrl == context.bookUrl }
            ?: ReadAiBookHistory(bookUrl = context.bookUrl, bookName = context.bookName)
    }

    private fun saveBookHistory(context: ReadContext, history: ReadAiBookHistory) {
        val list = AppConfig.aiReadHistoryList.toMutableList()
        val index = list.indexOfFirst { it.bookUrl == context.bookUrl }
        val normalized = history.copy(
            bookUrl = context.bookUrl,
            bookName = context.bookName,
            updatedAt = System.currentTimeMillis()
        )
        if (index >= 0) {
            list[index] = normalized
        } else {
            list.add(0, normalized)
        }
        AppConfig.aiReadHistoryList = list
        currentSessionId = normalized.currentSessionId
    }

    // The reader can extend behind the system bars and the IME. Use parent-local coordinates.
    private fun fitVisibleArea() {
        val host = parent as? ViewGroup ?: return
        if (!isVisible || host.height == 0) return
        getWindowVisibleDisplayFrame(viewport)
        host.getLocationOnScreen(parentOrigin)
        val top = (viewport.top - parentOrigin[1]).coerceAtLeast(0)
        val bottom = (viewport.bottom - parentOrigin[1]).coerceAtMost(host.height)
        if (bottom <= top) return
        if (top != visibleTop || bottom != visibleBottom) {
            visibleTop = top
            visibleBottom = bottom
            val compact = bottom - top < 320.dpToPx()
            binding.etQuestion.maxLines = if (compact) 1 else 4
            binding.tvContext.maxLines = if (compact) 1 else 2
            requestLayout()
        }
        ensureInsideParent()
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val widthLimit = MeasureSpec.getSize(widthMeasureSpec)
        val heightLimit = MeasureSpec.getSize(heightMeasureSpec)
        val visible = (visibleBottom - visibleTop).takeIf { it > 0 } ?: heightLimit
        val available = min(visible, heightLimit) - 16.dpToPx()
        val panelWidth = min(420.dpToPx(), widthLimit - 24.dpToPx()).coerceAtLeast(0)
        val preferred = if (!showingHistory && binding.emptyPrompt.isVisible) 294 else 440
        val panelHeight = min(preferred.dpToPx(), available).coerceAtLeast(0)
        super.onMeasure(MeasureSpec.makeMeasureSpec(panelWidth, MeasureSpec.EXACTLY),
            MeasureSpec.makeMeasureSpec(panelHeight, MeasureSpec.EXACTLY))
    }

    private fun boundedY(position: Float, parentHeight: Int): Float {
        val bottom = if (visibleBottom > 0) min(visibleBottom, parentHeight) else parentHeight
        val top = visibleTop + 8.dpToPx()
        return position.coerceIn(top.toFloat(), max(top, bottom - height - 8.dpToPx()).toFloat())
    }

    private fun handleDrag(event: MotionEvent): Boolean {
        val parentView = parent as? ViewGroup ?: return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                startX = x
                startY = y
                parentView.requestDisallowInterceptTouchEvent(true)
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val targetX = startX + event.rawX - downRawX
                val targetY = startY + event.rawY - downRawY
                x = targetX.coerceIn(0f, max(0, parentView.width - width).toFloat())
                y = boundedY(targetY, parentView.height)
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                ensureInsideParent()
                parentView.requestDisallowInterceptTouchEvent(false)
                return true
            }
        }
        return false
    }

    private fun ensureInsideParent() {
        val parentView = parent as? ViewGroup ?: return
        if (width <= 0 || height <= 0 || parentView.width <= 0 || parentView.height <= 0) return
        x = min(max(0f, x), max(0, parentView.width - width).toFloat())
        y = boundedY(y, parentView.height)
    }

    private fun placeNearAnchor(anchor: Anchor) {
        val parentView = parent as? ViewGroup ?: return
        if (width <= 0 || height <= 0 || parentView.width <= 0 || parentView.height <= 0) return
        val margin = 10.dpToPx()
        val preferredX = anchor.centerX - width / 2
        val maxX = (parentView.width - width - margin).coerceAtLeast(margin)
        x = preferredX.toFloat().coerceIn(margin.toFloat(), maxX.toFloat())
        val spaceAbove = anchor.topY - margin
        val spaceBelow = parentView.height - anchor.bottomY - margin
        y = if (spaceBelow >= height || spaceBelow >= spaceAbove) {
            (anchor.bottomY + margin).toFloat()
                .coerceAtMost((parentView.height - height - margin).toFloat())
        } else {
            (anchor.topY - height - margin).toFloat()
                .coerceAtLeast(margin.toFloat())
        }
    }

    private fun applyTheme() {
        binding.root.background = UiCorner.opaqueRoundedStroke(
            context.getCompatColor(R.color.background_card), UiCorner.scaledDp(16f), 1.dpToPx(),
            context.getCompatColor(R.color.ui_hairline)
        )
        binding.btnSend.backgroundTintList = ColorStateList.valueOf(WindowStyle.accent(context))
        binding.btnSend.setColorFilter(if (ColorUtils.isColorLight(WindowStyle.accent(context))) Color.BLACK else Color.WHITE)
        binding.btnClose.imageTintList = ColorStateList.valueOf(context.secondaryTextColor)
        binding.btnHistory.imageTintList = ColorStateList.valueOf(context.secondaryTextColor)
        binding.btnNewChat.imageTintList = ColorStateList.valueOf(context.secondaryTextColor)
        binding.inputContainer.background = UiCorner.opaqueRounded(
            context.getCompatColor(R.color.background_menu), UiCorner.actionRadius(context)
        )
        updateSendButtonState()
    }

    private fun updateSendButtonState() {
        val requesting = answerJob?.isActive == true
        binding.btnSend.isEnabled = requesting || !binding.etQuestion.text.isNullOrBlank()
        binding.btnSend.alpha = if (binding.btnSend.isEnabled) 1f else 0.38f
        binding.btnSend.contentDescription = resources.getString(
            if (requesting) R.string.ai_chat_stop else R.string.ai_chat_send
        )
        binding.btnSend.setImageResource(
            if (requesting) R.drawable.ic_stop_black_24dp else R.drawable.ic_arrow_right
        )
    }

    private fun buildContextLabel(context: ReadContext): String {
        return buildString {
            append(context.bookName.ifBlank { resources.getString(R.string.book_name) })
            if (context.chapterTitle.isNotBlank()) append(" · ").append(context.chapterTitle)
            if (context.contentScope.isNotBlank()) append("\n").append(context.contentScope)
            append(" · ").append(resources.getString(if (context.webSearch) R.string.ai_scope_online else R.string.ai_free_local))
        }
    }

    private fun buildPrompt(context: ReadContext, question: String): String = buildString {
        append("书名：").append(context.bookName).append("；作者：").append(context.author)
        append("\n当前章节：").append(context.chapterIndex + 1).append(" ").append(context.chapterTitle)
        append("\n资料范围：").append(context.contentScope)
        if (context.chapterContent.length > 60000) append("（正文过长，本次仅提供前 60000 字，不代表整章）")
        if (context.imageUrls.isNotEmpty()) append("；附图按阅读顺序排列，共 ${context.imageUrls.size} 页，不得推断未提供页面")
        append("\n<chapter_data>\n").append(context.chapterContent.take(60000)).append("\n</chapter_data>")
        append("\n用户问题：").append(question)
        append(if (context.webSearch) "\n本轮允许联网；必须实际检索并提供来源，不能把记忆当检索结果。"
            else "\n本轮不联网，仅依据提供的正文、图像和对话回答，不编造未提供的人物生平或情节。")
    }

    private fun buildRequestMessages(context: ReadContext, question: String): List<AiChatMessage> {
        val historyMessages = currentBookHistory(context).sessions
            .firstOrNull { it.id == currentSessionId }
            ?.messages
            .orEmpty()
            .dropLast(2)
            .takeLast(12)
            .mapNotNull { message ->
                val content = message.content.trim()
                if (content.isBlank()) return@mapNotNull null
                AiChatMessage(
                    role = when (message.role) {
                        ReadAiMessage.Role.USER -> AiChatMessage.Role.USER
                        ReadAiMessage.Role.ASSISTANT -> AiChatMessage.Role.ASSISTANT
                    },
                    content = content
                )
            }
        return historyMessages + AiChatMessage(
            role = AiChatMessage.Role.USER,
            content = buildPrompt(context, question)
        )
    }

    private fun createBubble(fillColor: Int, strokeColor: Int, isUser: Boolean): GradientDrawable {
        val large = 18f.dpToPx()
        val small = 7f.dpToPx()
        return GradientDrawable().apply {
            cornerRadii = if (isUser) {
                floatArrayOf(
                    large, large,
                    large, large,
                    small, small,
                    large, large
                )
            } else {
                floatArrayOf(
                    large, large,
                    large, large,
                    large, large,
                    small, small
                )
            }
            setColor(fillColor)
            setStroke(1.dpToPx(), strokeColor)
        }
    }

    private fun showMessageActions(anchor: View, message: ReadAiMessage) {
        PopupMenu(context, anchor).apply {
            menu.add(0, actionCopyMessage, 0, R.string.copy_text)
            if (message.id.isNotBlank()) {
                menu.add(0, actionDeleteMessage, 1, R.string.delete)
            }
            setOnMenuItemClickListener { item ->
                when (item.itemId) {
                    actionCopyMessage -> {
                        context.sendToClip(message.content)
                        context.toastOnUi(R.string.copy_complete)
                        true
                    }
                    actionDeleteMessage -> {
                        confirmDelete(R.string.ai_message_delete) {
                            readContext?.let { deleteMessage(it, message.id) }
                        }
                        true
                    }
                    else -> false
                }
            }
        }.show()
    }

    private inner class MessageAdapter : RecyclerView.Adapter<MessageAdapter.Holder>() {
        private val messages = arrayListOf<ReadAiMessage>()
        var streamingMessageId: String? = null

        fun submit(items: List<ReadAiMessage>) {
            val last = items.lastIndex
            if (last >= 0 && messages.size == items.size && messages[last].id == items[last].id &&
                (0 until last).all { items[it] == messages[it] }) {
                messages[last] = items[last]
                notifyItemChanged(last)
            } else {
                messages.clear()
                messages.addAll(items)
                notifyDataSetChanged()
            }
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            return Holder(
                ItemReadAiMessageBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false
                )
            )
        }

        override fun onBindViewHolder(holder: Holder, position: Int) {
            holder.bind(messages[position])
        }

        override fun getItemCount(): Int = messages.size

        inner class Holder(private val itemBinding: ItemReadAiMessageBinding) :
            RecyclerView.ViewHolder(itemBinding.root) {

            fun bind(message: ReadAiMessage) = itemBinding.run {
                val isUser = message.role == ReadAiMessage.Role.USER
                val params = tvMessage.layoutParams as FrameLayout.LayoutParams
                params.gravity = if (isUser) Gravity.END else Gravity.START
                tvMessage.layoutParams = params
                val backgroundColor = context.backgroundColor
                val bubbleColor = if (isUser) {
                    ColorUtils.blendColors(backgroundColor, context.accentColor, 0.18f)
                } else if (ColorUtils.isColorLight(backgroundColor)) {
                    ColorUtils.blendColors(
                        backgroundColor,
                        ContextCompat.getColor(context, R.color.background_card),
                        0.68f
                    )
                } else {
                    ColorUtils.blendColors(
                        backgroundColor,
                        ContextCompat.getColor(context, R.color.white),
                        0.12f
                    )
                }
                val strokeColor = if (isUser) {
                    ColorUtils.adjustAlpha(context.accentColor, 0.18f)
                } else {
                    ColorUtils.adjustAlpha(context.secondaryTextColor, 0.08f)
                }
                tvMessage.background = createBubble(bubbleColor, strokeColor, isUser)
                tvMessage.ellipsize = null
                tvMessage.maxLines = Int.MAX_VALUE
                tvMessage.setTextColor(context.primaryTextColor)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    tvMessage.setTextClassifier(android.view.textclassifier.TextClassifier.NO_OP)
                }
                if (message.id == streamingMessageId) {
                    tvMessage.text = message.content
                } else {
                    tvMessage.setMarkdown(markwon, markwon.toMarkdown(message.content), imgOnLongClickListener = {})
                }
                tvMessage.setOnLongClickListener {
                    showMessageActions(tvMessage, message)
                    true
                }
            }
        }
    }

    companion object {
        private const val actionCopyMessage = 1
        private const val actionDeleteMessage = 2
    }
}
