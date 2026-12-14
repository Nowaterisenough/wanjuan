package io.wanjuan.app.ui.config

import androidx.preference.PreferenceScreen
import androidx.recyclerview.widget.RecyclerView
import io.wanjuan.app.lib.prefs.fragment.PreferenceFragment

/** Only app settings use the compact, grouped rows. Dialogs keep their own layout. */
abstract class SettingsPreferenceFragment : PreferenceFragment() {
    override fun onCreateAdapter(preferenceScreen: PreferenceScreen): RecyclerView.Adapter<*> {
        preferenceScreen.prepareSettingsLayout()
        return AppSettingsAdapter(preferenceScreen)
    }
}
