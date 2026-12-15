package io.wanjuan.app.ui.config

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import androidx.core.view.postDelayed
import androidx.fragment.app.activityViewModels
import androidx.preference.ListPreference
import androidx.preference.Preference
import com.jeremyliao.liveeventbus.LiveEventBus
import io.wanjuan.app.R
import io.wanjuan.app.base.BaseActivity
import io.wanjuan.app.constant.EventBus
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.data.appDb
import io.wanjuan.app.help.IntentHelp
import io.wanjuan.app.help.config.NavigationSettings
import io.wanjuan.app.lib.dialogs.SelectItem
import io.wanjuan.app.lib.prefs.SwitchPreference
import io.wanjuan.app.service.BaseReadAloudService
import io.wanjuan.app.ui.about.AboutActivity
import io.wanjuan.app.ui.book.cache.CacheManageActivity
import io.wanjuan.app.ui.book.read.config.SpeakEngineDialog
import io.wanjuan.app.ui.book.toc.rule.TxtTocRuleActivity
import io.wanjuan.app.ui.dict.rule.DictRuleActivity
import io.wanjuan.app.ui.file.FileManageActivity
import io.wanjuan.app.ui.replace.ReplaceRuleActivity
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.StringUtils
import io.wanjuan.app.utils.defaultSharedPreferences
import io.wanjuan.app.utils.fromJsonObject
import io.wanjuan.app.utils.observeEventSticky
import io.wanjuan.app.utils.openUrl
import io.wanjuan.app.utils.sendToClip
import io.wanjuan.app.utils.startActivity
import io.wanjuan.app.databinding.DialogEditCodeBinding
import io.wanjuan.app.databinding.DialogEditTextBinding
import io.wanjuan.app.help.AppFreezeMonitor
import io.wanjuan.app.help.DispatchersMonitor
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.LocalConfig
import io.wanjuan.app.help.http.Cronet
import io.wanjuan.app.lib.dialogs.alert
import io.wanjuan.app.lib.theme.primaryColor
import io.wanjuan.app.model.CheckSource
import io.wanjuan.app.model.ImageProvider
import io.wanjuan.app.receiver.SharedReceiverActivity
import io.wanjuan.app.service.WebService
import io.wanjuan.app.ui.file.HandleFileContract
import io.wanjuan.app.ui.video.config.SettingsDialog
import io.wanjuan.app.ui.widget.code.addJsonPattern
import io.wanjuan.app.ui.widget.number.NumberPickerDialog
import io.wanjuan.app.utils.LogUtils
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.isJsonObject
import io.wanjuan.app.utils.postEvent
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefString
import io.wanjuan.app.utils.removePref
import io.wanjuan.app.utils.restart
import io.wanjuan.app.utils.setEdgeEffectColor
import io.wanjuan.app.utils.showDialogFragment
import splitties.init.appCtx

/**
 * The section pages share the original preference handlers and storage keys.
 */
class OtherConfigFragment : SettingsPreferenceFragment(),
    SharedPreferences.OnSharedPreferenceChangeListener, SpeakEngineDialog.CallBack {

    private val viewModel by activityViewModels<ConfigViewModel>()
    private val packageManager = appCtx.packageManager
    private val componentName = ComponentName(
        appCtx,
        SharedReceiverActivity::class.java.name
    )
    private val localBookTreeSelect = registerForActivityResult(HandleFileContract()) {
        it.uri?.let { treeUri ->
            AppConfig.defaultBookTreeUri = treeUri.toString()
        }
    }

    private var onlyUpdateReadPref: Preference? = null
    private val page by lazy {
        AppSettingsPage.entries.firstOrNull { it.configTag == tag } ?: AppSettingsPage.GENERAL
    }

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        if (page == AppSettingsPage.GENERAL) putPrefBoolean(PreferKey.processText, isProcessTextEnabled())
        addPreferencesFromResource(page.resource)
        when (page) {
            AppSettingsPage.LIBRARY -> {
                upPreferenceSummary(PreferKey.preDownloadNum, AppConfig.preDownloadNum.toString())
                AppConfig.defaultBookTreeUri?.let { upPreferenceSummary(PreferKey.defaultBookTreeUri, it) }
                onlyUpdateReadPref = findPreference<Preference>(PreferKey.onlyUpdateRead)?.also {
                    it.isVisible = AppConfig.autoRefreshBook
                }
            }
            AppSettingsPage.NETWORK -> {
                upPreferenceSummary(PreferKey.userAgent, AppConfig.userAgent)
                upPreferenceSummary(PreferKey.threadCount, AppConfig.threadCount.toString())
                upPreferenceSummary(PreferKey.webPort, AppConfig.webPort.toString())
                findPreference<SwitchPreference>(PreferKey.webService)?.setOnPreferenceChangeListener { _, enabled ->
                    if (enabled == true) WebService.start(requireContext()) else WebService.stop(requireContext())
                    true
                }
                updateWebService()
            }
            AppSettingsPage.SOURCE_TOOLS -> {
                upPreferenceSummary(PreferKey.checkSource, CheckSource.summary)
                upPreferenceSummary(PreferKey.sourceEditMaxLine, AppConfig.sourceEditMaxLine.toString())
            }
            AppSettingsPage.MEDIA -> {
                upPreferenceSummary(PreferKey.imageRetainNum, AppConfig.imageRetainNum.toString())
                updateAudio()
            }
            AppSettingsPage.GENERAL -> upPreferenceSummary(PreferKey.bitmapCacheSize, AppConfig.bitmapCacheSize.toString())
            else -> Unit
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        activity?.setTitle(page.title)
        listView.setEdgeEffectColor(primaryColor)
        if (page == AppSettingsPage.NETWORK) observeEventSticky<String>(EventBus.WEB_SERVICE) {
            if (viewLifecycleOwnerLiveData.value != null) updateWebService()
        }
    }

    override fun onResume() {
        super.onResume()
        preferenceManager.sharedPreferences?.registerOnSharedPreferenceChangeListener(this)
        when (page) {
            AppSettingsPage.DISCOVERY, AppSettingsPage.LIBRARY -> updateNavigation()
            AppSettingsPage.MEDIA -> updateAudio()
            AppSettingsPage.NETWORK -> updateWebService()
            else -> Unit
        }
    }

    override fun onPause() {
        preferenceManager.sharedPreferences?.unregisterOnSharedPreferenceChangeListener(this)
        super.onPause()
    }

    private fun updateNavigation() {
        val prefs = requireContext().defaultSharedPreferences
        findPreference<ListPreference>(PreferKey.defaultHomePage)?.apply {
            val labels = resources.getStringArray(R.array.default_home_page_value)
                .zip(resources.getStringArray(R.array.default_home_page)).toMap()
            val pages = NavigationSettings.available(prefs)
            entries = pages.map { labels.getValue(it) }.toTypedArray()
            entryValues = pages.toTypedArray()
            value = NavigationSettings.home(prefs)
        }
        findPreference<SwitchPreference>(PreferKey.mergeDiscoveryRss)?.apply {
            isEnabled = NavigationSettings.canMerge(prefs)
            summary = getString(if (isEnabled) R.string.merge_discovery_rss_summary else R.string.settings_merge_disabled)
        }
    }

    private fun updateWebService() {
        val address = WebService.hostAddress.takeIf { WebService.isRun && it.startsWith("http") }
        findPreference<SwitchPreference>(PreferKey.webService)?.apply {
            isChecked = WebService.isRun
            summary = if (isChecked) WebService.hostAddress else getString(R.string.web_service_desc)
        }
        for (key in listOf("copyWebAddress", "openWebAddress")) {
            findPreference<Preference>(key)?.isVisible = address != null
        }
    }

    private fun updateAudio() {
        findPreference<Preference>(PreferKey.pauseReadAloudWhilePhoneCalls)?.isEnabled = AppConfig.ignoreAudioFocus
        findPreference<Preference>(PreferKey.ttsTimer)?.summary = if (AppConfig.ttsTimer > 0)
            getString(R.string.settings_timer_value, AppConfig.ttsTimer) else getString(R.string.settings_timer_off)
        upSpeakEngineSummary()
    }

    override fun upSpeakEngineSummary() {
        val engine = AppConfig.ttsEngine
        findPreference<Preference>(PreferKey.ttsEngine)?.summary = when {
            engine.isNullOrBlank() -> null
            StringUtils.isNumeric(engine) -> appDb.httpTTSDao.getName(engine.toLong())
            else -> GSON.fromJsonObject<SelectItem<String>>(engine).getOrNull()?.title
        } ?: getString(R.string.system_tts)
    }

    override fun onPreferenceTreeClick(preference: Preference): Boolean {
        when (preference.key) {
            "txtTocRuleManage" -> startActivity<TxtTocRuleActivity>()
            "replaceManage" -> startActivity<ReplaceRuleActivity>()
            "dictRuleManage" -> startActivity<DictRuleActivity>()
            "cacheManage" -> startActivity<CacheManageActivity>()
            "fileManage" -> startActivity<FileManageActivity>()
            "about" -> startActivity<AboutActivity>()
            "exit" -> activity?.finishAffinity()
            "copyWebAddress" -> if (WebService.isRun) requireContext().sendToClip(WebService.hostAddress)
            "openWebAddress" -> if (WebService.isRun) requireContext().openUrl(WebService.hostAddress)
            PreferKey.ttsEngine -> showDialogFragment(SpeakEngineDialog())
            "sysTtsConfig" -> IntentHelp.openTTSSetting()
            PreferKey.ttsTimer -> NumberPickerDialog(requireContext())
                .setTitle(getString(R.string.settings_speech_timer))
                .setMinValue(0).setMaxValue(180).setValue(AppConfig.ttsTimer)
                .show { AppConfig.ttsTimer = it }
            PreferKey.userAgent -> showUserAgentDialog()
            PreferKey.customHosts -> showCustomHostsDialog()
            PreferKey.videoSetting -> showDialogFragment(SettingsDialog(requireActivity()))
            PreferKey.defaultBookTreeUri -> localBookTreeSelect.launch {
                title = getString(R.string.select_book_folder)
                mode = HandleFileContract.DIR_SYS
            }

            PreferKey.preDownloadNum -> NumberPickerDialog(requireContext())
                .setTitle(getString(R.string.pre_download))
                .setMaxValue(9999)
                .setMinValue(0)
                .setValue(AppConfig.preDownloadNum)
                .show {
                    AppConfig.preDownloadNum = it
                }

            PreferKey.threadCount -> NumberPickerDialog(requireContext())
                .setTitle(getString(R.string.threads_num_title))
                .setMaxValue(999)
                .setMinValue(1)
                .setValue(AppConfig.threadCount)
                .show {
                    AppConfig.threadCount = it
                }

            PreferKey.webPort -> NumberPickerDialog(requireContext())
                .setTitle(getString(R.string.web_port_title))
                .setMaxValue(60000)
                .setMinValue(1024)
                .setValue(AppConfig.webPort)
                .show {
                    AppConfig.webPort = it
                }

            "cleanTemp" -> clearCache(false)
            PreferKey.cleanCache -> clearCache(true)
            PreferKey.uploadRule -> showDialogFragment<DirectLinkUploadConfig>()
            PreferKey.checkSource -> showDialogFragment<CheckSourceConfig>()
            PreferKey.bitmapCacheSize -> {
                NumberPickerDialog(requireContext())
                    .setTitle(getString(R.string.bitmap_cache_size))
                    .setMaxValue(1024)
                    .setMinValue(1)
                    .setValue(AppConfig.bitmapCacheSize)
                    .show {
                        AppConfig.bitmapCacheSize = it
                        ImageProvider.bitmapLruCache.resize(ImageProvider.cacheSize)
                    }
            }
            PreferKey.imageRetainNum -> NumberPickerDialog(requireContext())
                .setTitle(getString(R.string.image_retain_number))
                .setMaxValue(999)
                .setMinValue(0)
                .setValue(AppConfig.imageRetainNum)
                .show {
                    AppConfig.imageRetainNum = it
                }

            PreferKey.sourceEditMaxLine -> {
                NumberPickerDialog(requireContext())
                    .setTitle(getString(R.string.source_edit_text_max_line))
                    .setMaxValue(Int.MAX_VALUE)
                    .setMinValue(10)
                    .setValue(AppConfig.sourceEditMaxLine)
                    .show {
                        AppConfig.sourceEditMaxLine = it
                    }
            }

            PreferKey.clearWebViewData -> clearWebViewData()
            "localPassword" -> alertLocalPassword()
            PreferKey.shrinkDatabase -> shrinkDatabase()
        }
        return super.onPreferenceTreeClick(preference)
    }

    override fun onSharedPreferenceChanged(sharedPreferences: SharedPreferences?, key: String?) {
        when (key) {
            PreferKey.showDiscovery, PreferKey.showRss, PreferKey.bottomBarLayoutMode -> updateNavigation()
            PreferKey.ignoreAudioFocus, PreferKey.ttsTimer, PreferKey.ttsEngine -> if (page == AppSettingsPage.MEDIA) updateAudio()
            PreferKey.readAloudByPage, PreferKey.streamReadAloudAudio -> {
                if (BaseReadAloudService.isRun) postEvent(EventBus.MEDIA_BUTTON, false)
            }

            PreferKey.cronet -> if (AppConfig.isCronet) Cronet.preDownload()

            PreferKey.preDownloadNum -> {
                upPreferenceSummary(key, AppConfig.preDownloadNum.toString())
            }

            PreferKey.threadCount -> {
                upPreferenceSummary(key, AppConfig.threadCount.toString())
                postEvent(PreferKey.threadCount, "")
            }

            PreferKey.webPort -> {
                upPreferenceSummary(key, AppConfig.webPort.toString())
                if (WebService.isRun) {
                    WebService.stop(requireContext())
                    WebService.start(requireContext())
                }
            }

            PreferKey.defaultBookTreeUri -> {
                upPreferenceSummary(key, AppConfig.defaultBookTreeUri)
            }

            PreferKey.recordLog -> {
                AppConfig.recordLog = appCtx.getPrefBoolean(PreferKey.recordLog)
                LogUtils.upLevel()
                LogUtils.logDeviceInfo()
                LiveEventBus.config().enableLogger(AppConfig.recordLog)
                AppFreezeMonitor.init(appCtx)
                DispatchersMonitor.init()
            }

            PreferKey.processText -> sharedPreferences?.let {
                setProcessTextEnable(it.getBoolean(key, true))
            }

            PreferKey.language -> listView.postDelayed(1000) {
                appCtx.restart()
            }

            PreferKey.userAgent -> listView.post {
                upPreferenceSummary(PreferKey.userAgent, AppConfig.userAgent)
            }

            PreferKey.checkSource -> listView.post {
                upPreferenceSummary(PreferKey.checkSource, CheckSource.summary)
            }

            PreferKey.bitmapCacheSize -> {
                upPreferenceSummary(key, AppConfig.bitmapCacheSize.toString())
            }

            PreferKey.imageRetainNum -> {
                upPreferenceSummary(key, AppConfig.imageRetainNum.toString())
            }

            PreferKey.sourceEditMaxLine -> {
                upPreferenceSummary(key, AppConfig.sourceEditMaxLine.toString())
            }

            PreferKey.autoRefresh -> {
                val isEnabled = sharedPreferences?.getBoolean(key, false) ?: false
                onlyUpdateReadPref?.isVisible = isEnabled
            }

            PreferKey.highBrush -> {
                (activity as? BaseActivity<*>)?.applyPreferredRefreshRate()
            }
        }
    }

    private fun upPreferenceSummary(preferenceKey: String, value: String?) {
        val preference = findPreference<Preference>(preferenceKey) ?: return
        when (preferenceKey) {
            PreferKey.preDownloadNum -> preference.summary =
                getString(R.string.pre_download_s, value)

            PreferKey.threadCount -> preference.summary = getString(R.string.threads_num, value)
            PreferKey.webPort -> preference.summary = getString(R.string.web_port_summary, value)
            PreferKey.bitmapCacheSize -> preference.summary =
                getString(R.string.bitmap_cache_size_summary, value)
            PreferKey.imageRetainNum -> preference.summary =
                getString(R.string.image_retain_number_summary, value)

            PreferKey.sourceEditMaxLine -> preference.summary =
                getString(R.string.source_edit_max_line_summary, value)

            else -> if (preference is ListPreference) {
                val index = preference.findIndexOfValue(value)
                // Set the summary to reflect the new value.
                preference.summary = if (index >= 0) preference.entries[index] else null
            } else {
                preference.summary = value
            }
        }
    }

    @SuppressLint("InflateParams")
    private fun showUserAgentDialog() {
        alert(getString(R.string.user_agent)) {
            val alertBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = getString(R.string.user_agent)
                editView.setText(AppConfig.userAgent)
            }
            customView { alertBinding.root }
            okButton {
                val userAgent = alertBinding.editView.text?.toString()
                if (userAgent.isNullOrBlank()) {
                    removePref(PreferKey.userAgent)
                } else {
                    putPrefString(PreferKey.userAgent, userAgent)
                }
            }
            cancelButton()
        }
    }

    @SuppressLint("InflateParams")
    private fun showCustomHostsDialog() {
        alert(getString(R.string.custom_hosts)) {
            val alertBinding = DialogEditCodeBinding.inflate(layoutInflater).apply {
                editViewC.hint = getString(R.string.json_format)
                editView.addJsonPattern()
                editView.setText(AppConfig.customHosts)
            }
            customView { alertBinding.root }
            okButton {
                val customHosts = alertBinding.editView.text?.toString()
                if (customHosts.isJsonObject()) {
                    putPrefString(PreferKey.customHosts, customHosts!!)
                } else {
                    removePref(PreferKey.customHosts)
                }
            }
            cancelButton()
        }
    }

    private fun clearCache(includeDownloads: Boolean) {
        requireContext().alert(
            titleResource = if (includeDownloads) R.string.settings_clear_all else R.string.settings_clear_temp,
            messageResource = if (includeDownloads) R.string.settings_clear_confirm else R.string.settings_clear_temp_confirm
        ) {
            okButton {
                viewModel.clearCache(includeDownloads)
            }
            noButton()
        }
    }

    private fun shrinkDatabase() {
        alert(R.string.sure, R.string.shrink_database) {
            okButton {
                viewModel.shrinkDatabase()
            }
            noButton()
        }
    }

    private fun clearWebViewData() {
        alert(R.string.clear_webview_data, R.string.settings_clear_browser_confirm) {
            okButton {
                viewModel.clearWebViewData()
            }
            noButton()
        }
    }

    private fun isProcessTextEnabled(): Boolean {
        return packageManager.getComponentEnabledSetting(componentName) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED
    }

    private fun setProcessTextEnable(enable: Boolean) {
        if (enable) {
            packageManager.setComponentEnabledSetting(
                componentName,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
            )
        } else {
            packageManager.setComponentEnabledSetting(
                componentName,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
            )
        }
    }

    private fun alertLocalPassword() {
        context?.alert(R.string.set_local_password, R.string.set_local_password_summary) {
            val editTextBinding = DialogEditTextBinding.inflate(layoutInflater).apply {
                editView.hint = "password"
            }
            customView {
                editTextBinding.root
            }
            okButton {
                LocalConfig.password = editTextBinding.editView.text.toString()
            }
            cancelButton()
        }
    }

}
