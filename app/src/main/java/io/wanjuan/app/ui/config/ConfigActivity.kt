package io.wanjuan.app.ui.config

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import androidx.activity.viewModels
import androidx.core.graphics.ColorUtils
import androidx.core.view.doOnPreDraw
import androidx.fragment.app.Fragment
import androidx.preference.Preference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.PreferenceGroup.PreferencePositionCallback
import androidx.recyclerview.widget.LinearLayoutManager
import io.wanjuan.app.R
import io.wanjuan.app.base.VMBaseActivity
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.databinding.ActivityConfigBinding
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.primaryTextColor
import io.wanjuan.app.ui.book.read.config.ReaderAdvancedSettingsFragment
import io.wanjuan.app.utils.observeEvent
import io.wanjuan.app.utils.viewbindingdelegate.viewBinding

class ConfigActivity : VMBaseActivity<ActivityConfigBinding, ConfigViewModel>() {

    override val binding by viewBinding(ActivityConfigBinding::inflate)
    override val viewModel by viewModels<ConfigViewModel>()

    override fun onActivityCreated(savedInstanceState: Bundle?) {
        applyHeaderColors()
        val tag = intent.getStringExtra("configTag")
        val page = AppSettingsPage.entries.firstOrNull { it.configTag == tag }
        if (page == null) {
            finish()
            return
        }
        setTitle(page.title)
        val fragment = when (page) {
            AppSettingsPage.READER -> ReaderAdvancedSettingsFragment::class.java
            AppSettingsPage.THEME -> ThemeConfigFragment::class.java
            AppSettingsPage.SYNC -> SyncConfigFragment::class.java
            AppSettingsPage.AI -> AiConfigFragment::class.java
            AppSettingsPage.COVER -> CoverConfigFragment::class.java
            else -> OtherConfigFragment::class.java
        }
        replaceFragment(page.configTag, fragment)
    }

    override fun setTitle(resId: Int) {
        super.setTitle(resId)
        binding.titleBar.setTitle(resId)
        applyHeaderColors()
    }

    override fun onResume() {
        super.onResume()
        applyHeaderColors()
    }

    override fun onPostResume() {
        super.onPostResume()
        val key = intent.getStringExtra(EXTRA_FOCUS_PREFERENCE) ?: return
        intent.removeExtra(EXTRA_FOCUS_PREFERENCE)
        val page = supportFragmentManager.findFragmentById(R.id.configFrameLayout)
            as? PreferenceFragmentCompat ?: return
        val list = page.listView
        // Search only locates a control. Opening a result must never execute it.
        list.post {
            if (!page.isAdded || page.view == null) return@post
            val target = page.findPreference<Preference>(key) ?: return@post
            val adapter = list.adapter as? PreferencePositionCallback ?: return@post
            val index = adapter.getPreferenceAdapterPosition(target)
            if (index < 0) return@post
            (list.layoutManager as? LinearLayoutManager)?.scrollToPositionWithOffset(index, 0)
            list.doOnPreDraw {
                val row = list.findViewHolderForAdapterPosition(index)?.itemView ?: return@doOnPreDraw
                row.sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_FOCUSED)
                val highlight = GradientDrawable().apply {
                    cornerRadius = UiCorner.panelRadius(row.context)
                    setColor(ColorUtils.setAlphaComponent(WindowStyle.accent(row.context), 38))
                    setBounds(0, 0, row.width, row.height)
                }
                row.overlay.add(highlight)
                row.postDelayed({ row.overlay.remove(highlight) }, 1300)
            }
        }
    }

    companion object {
        const val EXTRA_FOCUS_PREFERENCE = "focusPreference"
    }

    fun <T : Fragment> replaceFragment(configTag: String, fragmentClass: Class<T>) {
        intent.putExtra("configTag", configTag)
        val configFragment = supportFragmentManager.findFragmentByTag(configTag)
            ?: fragmentClass.newInstance()
        supportFragmentManager.beginTransaction()
            .replace(R.id.configFrameLayout, configFragment, configTag)
            .commit()
    }

    override fun observeLiveBus() {
        super.observeLiveBus()
        observeEvent<String>(EventBus.RECREATE) {
            recreate()
        }
    }

    private fun applyHeaderColors() {
        binding.titleBar.setTextColor(primaryTextColor)
        binding.titleBar.setColorFilter(primaryTextColor)
        binding.titleBar.setBackgroundColor(Color.TRANSPARENT)
        binding.titleBar.elevation = 0f
    }

}
