package io.wanjuan.app.ui.book.read.config

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Bundle
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ImageSpan
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.fragment.app.DialogFragment
import androidx.fragment.app.Fragment
import androidx.fragment.app.FragmentManager
import androidx.preference.PreferenceGroupAdapter
import androidx.preference.ListPreference
import androidx.preference.PreferenceScreen
import androidx.preference.PreferenceViewHolder
import androidx.preference.TwoStatePreference
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.R
import io.wanjuan.app.lib.prefs.fragment.PreferenceFragment
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.ui.book.read.Diagram
import io.wanjuan.app.ui.book.read.ReaderDiagram

/** Apply the reader's presentation after each preference bind, including recycled rows. */
abstract class ReaderPreferenceFragment : PreferenceFragment() {
    private val dialogStyle = object : FragmentManager.FragmentLifecycleCallbacks() {
        override fun onFragmentStarted(manager: FragmentManager, fragment: Fragment) {
            @Suppress("DEPRECATION")
            if (fragment is DialogFragment && fragment.targetFragment === this@ReaderPreferenceFragment) {
                (fragment.dialog as? AlertDialog)?.let(ReaderUiStyle::styleDialog)
            }
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        listView.setPadding(0, 0, 0, ReaderUiStyle.dp(requireContext(), ReaderUiStyle.INSET))
        listView.clipToPadding = false
        parentFragmentManager.registerFragmentLifecycleCallbacks(dialogStyle, false)
    }

    override fun onDestroyView() {
        parentFragmentManager.unregisterFragmentLifecycleCallbacks(dialogStyle)
        super.onDestroyView()
    }

    @SuppressLint("RestrictedApi")
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> =
        object : PreferenceGroupAdapter(preferenceScreen) {
            override fun onBindViewHolder(holder: PreferenceViewHolder, position: Int) {
                super.onBindViewHolder(holder, position)
                val item = holder.itemView
                val pref = getItem(position)
                val colors = ReaderSheetStyle.textReader(item.context)
                val dp = { value: Int -> ReaderUiStyle.dp(item.context, value) }
                val hasSummary = !pref?.summary.isNullOrEmpty()
                item.minimumHeight = dp(if (hasSummary) ReaderUiStyle.CONTROL_LARGE else ReaderUiStyle.CONTROL_NORMAL)
                val verticalPadding = if (hasSummary) dp(ReaderUiStyle.GAP) else 0
                item.setPadding(0, verticalPadding, 0, verticalPadding)
                item.background = ReaderUiStyle.rounded(item.context, colors.surface)
                (item.layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                    setMargins(dp(ReaderUiStyle.INSET), 0, dp(ReaderUiStyle.INSET), 0)
                    item.layoutParams = this
                }
                (holder.findViewById(R.id.preference_title) as? TextView)?.apply {
                    textSize = ReaderUiStyle.TEXT_BODY.toFloat()
                    setTextColor(colors.textColor)
                    isSingleLine = false
                    maxLines = 3
                }
                (holder.findViewById(R.id.preference_desc) as? TextView)?.apply {
                    textSize = ReaderUiStyle.TEXT_CAPTION.toFloat()
                    setTextColor(colors.secondaryTextColor)
                    (layoutParams as? ViewGroup.MarginLayoutParams)?.let {
                        it.topMargin = dp(4)
                        layoutParams = it
                    }
                }
                (holder.findViewById(R.id.preference_icon) as? ImageView)?.apply {
                    val kind = if (pref is ListPreference && pref.key == PreferKey.doublePageHorizontal)
                        pageDiagram(pref.value) else displayDiagrams[pref?.key]
                    if (kind != null) {
                        val enabled = when (pref) {
                            is TwoStatePreference -> pref.isChecked
                            is ListPreference -> pref.findIndexOfValue(pref.value) > 0
                            else -> false
                        }
                        clearColorFilter()
                        visibility = View.VISIBLE
                        setImageDrawable(ReaderDiagram(context, kind, if (enabled) 1f else 0f, enabled))
                    } else {
                        setColorFilter(colors.secondaryTextColor)
                    }
                    layoutParams = layoutParams.apply {
                        width = dp(if (kind != null) 33 else ReaderUiStyle.ICON_NORMAL)
                        height = dp(if (kind != null) 22 else ReaderUiStyle.ICON_NORMAL)
                    }
                }
                (holder.findViewById(R.id.text_view) as? TextView)?.apply {
                    textSize = ReaderUiStyle.TEXT_BODY.toFloat()
                    setTextColor(colors.selectedTextColor)
                    minHeight = dp(ReaderUiStyle.CONTROL_COMPACT)
                    maxWidth = dp(160)
                    background = ReaderUiStyle.rounded(context, colors.panelStrong)
                    if (pref is ListPreference) {
                        // The row already has a leading diagram. The dialog uses the illustrated entries.
                        if (pref.key == PreferKey.doublePageHorizontal) text = pref.entry?.toString()?.trimStart()
                        ReaderUiStyle.disclosure(this, dropdown = true)
                    }
                }
                (holder.findViewById(R.id.preference_widget)?.layoutParams as? ViewGroup.MarginLayoutParams)?.apply {
                    topMargin = 0
                    bottomMargin = 0
                }
                (holder.findViewById(androidx.preference.R.id.switchWidget) as? SwitchCompat)?.let(ReaderUiStyle::tintSwitch)
            }
        }
}

private fun pageDiagram(value: String?) = when (value) {
    "2" -> Diagram.Landscape
    "3" -> Diagram.Tablet
    else -> Diagram.Pages
}

internal fun ListPreference.illustratePageModes() {
    entries = entries.mapIndexed { index, label ->
        val mode = entryValues[index].toString()
        val sample = ReaderDiagram(context, pageDiagram(mode), if (mode == "0") 0f else 1f, width = 36)
        SpannableString("    $label").apply {
            // Use the row's checked text color against the selected fill, including in e-ink mode.
            val icon = object : ImageSpan(sample, ImageSpan.ALIGN_BOTTOM) {
                override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int,
                    x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
                    sample.colorFilter = PorterDuffColorFilter(paint.color, PorterDuff.Mode.SRC_IN)
                    super.draw(canvas, text, start, end, x, top, y, bottom, paint)
                }
            }
            setSpan(icon, 0, 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }.toTypedArray()
}

private val displayDiagrams = mapOf(
    PreferKey.useZhLayout to Diagram.ChineseBreak,
    PreferKey.textBottomJustify to Diagram.Bottom,
    PreferKey.adaptSpecialStyle to Diagram.SpecialStyle,
    PreferKey.hideNavigationBar to Diagram.Navigation,
    PreferKey.readBodyToLh to Diagram.Cutout,
    PreferKey.paddingDisplayCutouts to Diagram.SafeArea
)
