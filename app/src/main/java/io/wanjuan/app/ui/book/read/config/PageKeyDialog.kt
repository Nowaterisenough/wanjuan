package io.wanjuan.app.ui.book.read.config

import android.app.Dialog
import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.TextView
import androidx.core.content.edit
import androidx.core.widget.doAfterTextChanged
import io.wanjuan.app.R
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.databinding.DialogPageKeyBinding
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.dialogSurfaceBackground
import io.wanjuan.app.utils.defaultSharedPreferences
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.hideSoftInput
import io.wanjuan.app.utils.setLayout

class PageKeyDialog(context: Context) : Dialog(context) {
    private val binding = DialogPageKeyBinding.inflate(layoutInflater)

    override fun onStart() {
        super.onStart()
        window?.setBackgroundDrawable(context.dialogSurfaceBackground)
        window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        setLayout(0.9f, ViewGroup.LayoutParams.WRAP_CONTENT)
    }

    init {
        setContentView(binding.root)
        binding.run {
            WindowStyle.action(tvReset, WindowStyle.Action.LINK)
            WindowStyle.action(tvCancel, WindowStyle.Action.SECONDARY)
            WindowStyle.action(tvOk, WindowStyle.Action.PRIMARY)
            etPrev.setText(context.getPrefString(PreferKey.prevKeys))
            etNext.setText(context.getPrefString(PreferKey.nextKeys))
            etPrev.doAfterTextChanged { validate() }
            etNext.doAfterTextChanged { validate() }
            tvCancel.setOnClickListener { dismiss() }
            tvReset.setOnClickListener {
                etPrev.text?.clear()
                etNext.text?.clear()
            }
            tvOk.setOnClickListener {
                val prev = parsePageKeys(etPrev.text) ?: return@setOnClickListener
                val next = parsePageKeys(etNext.text) ?: return@setOnClickListener
                if (prev.intersect(next).isNotEmpty()) return@setOnClickListener
                context.defaultSharedPreferences.edit {
                    putString(PreferKey.prevKeys, prev.joinToString(","))
                    putString(PreferKey.nextKeys, next.joinToString(","))
                }
                dismiss()
            }
            validate()
        }
    }

    private fun validate() = binding.run {
        val prev = parsePageKeys(etPrev.text)
        val next = parsePageKeys(etNext.text)
        val conflicts = prev.orEmpty().intersect(next.orEmpty())
        val conflictTarget = if (etPrev.hasFocus()) prevPreview else nextPreview
        fun preview(view: TextView, keys: List<Int>?) {
            val conflict = conflicts.isNotEmpty() && view == conflictTarget
            val error = keys == null || conflict
            view.setTextColor(context.getCompatColor(if (error) R.color.action_remove else R.color.secondaryText))
            view.text = when {
                keys == null -> context.getString(R.string.key_binding_invalid)
                conflict -> context.getString(R.string.key_binding_conflict, conflicts.joinToString())
                keys.isEmpty() -> context.getString(R.string.key_binding_empty)
                else -> keys.joinToString("  ·  ") { code ->
                    when (code) {
                        KeyEvent.KEYCODE_PAGE_UP -> context.getString(R.string.key_page_up)
                        KeyEvent.KEYCODE_PAGE_DOWN -> context.getString(R.string.key_page_down)
                        KeyEvent.KEYCODE_VOLUME_UP -> context.getString(R.string.key_volume_up)
                        KeyEvent.KEYCODE_VOLUME_DOWN -> context.getString(R.string.key_volume_down)
                        KeyEvent.KEYCODE_SPACE -> context.getString(R.string.key_space)
                        KeyEvent.KEYCODE_DPAD_LEFT -> context.getString(R.string.key_left)
                        KeyEvent.KEYCODE_DPAD_RIGHT -> context.getString(R.string.key_right)
                        else -> KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").replace('_', ' ')
                    }
                }
            }
        }
        preview(prevPreview, prev)
        preview(nextPreview, next)
        tvOk.isEnabled = prev != null && next != null && conflicts.isEmpty()
        tvReset.isEnabled = !etPrev.text.isNullOrEmpty() || !etNext.text.isNullOrEmpty()
    }

    // Capture hardware keys before EditText consumes printable keys. Keep IME input editable.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val editor = when (currentFocus) {
            binding.etPrev -> binding.etPrev
            binding.etNext -> binding.etNext
            else -> return super.dispatchKeyEvent(event)
        }
        val key = event.keyCode
        if (event.flags and KeyEvent.FLAG_SOFT_KEYBOARD != 0 || key == KeyEvent.KEYCODE_UNKNOWN ||
            key == KeyEvent.KEYCODE_BACK || key == KeyEvent.KEYCODE_DEL
        ) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
            val keys = parsePageKeys(editor.text)
            if (keys != null && key !in keys) {
                editor.setText((keys + key).joinToString(","))
                editor.setSelection(editor.length())
            }
        }
        return true
    }

    override fun dismiss() {
        currentFocus?.hideSoftInput()
        super.dismiss()
    }
}

internal fun parsePageKeys(input: CharSequence?): List<Int>? {
    val keys = linkedSetOf<Int>()
    for (part in input?.toString().orEmpty().split(',', '，')) {
        if (part.isBlank()) continue
        keys += part.trim().toIntOrNull()?.takeIf { it >= 0 } ?: return null
    }
    return keys.toList()
}
