package io.wanjuan.app.help.config

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import androidx.annotation.Keep
import androidx.core.graphics.toColorInt
import io.wanjuan.app.R
import io.wanjuan.app.constant.AppLog
import io.wanjuan.app.constant.PageAnim
import io.wanjuan.app.constant.PreferKey
import io.wanjuan.app.help.DefaultData
import io.wanjuan.app.help.coroutine.Coroutine
import io.wanjuan.app.data.entities.Book
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.utils.BitmapUtils
import io.wanjuan.app.utils.FileUtils
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.compress.ZipUtils
import io.wanjuan.app.utils.createFolderReplace
import io.wanjuan.app.utils.externalCache
import io.wanjuan.app.utils.externalFiles
import io.wanjuan.app.utils.fromJsonArray
import io.wanjuan.app.utils.fromJsonObject
import io.wanjuan.app.utils.getCompatColor
import io.wanjuan.app.utils.getFile
import io.wanjuan.app.utils.getMeanColor
import io.wanjuan.app.utils.defaultSharedPreferences
import io.wanjuan.app.utils.getPrefBoolean
import io.wanjuan.app.utils.getPrefInt
import io.wanjuan.app.utils.hexString
import io.wanjuan.app.utils.printOnDebug
import io.wanjuan.app.utils.putPrefBoolean
import io.wanjuan.app.utils.putPrefInt
import io.wanjuan.app.utils.resizeAndRecycle
import splitties.init.appCtx
import java.io.File
import androidx.core.graphics.drawable.toDrawable

/**
 * 阅读界面配置
 */
@Suppress("ConstPropertyName")
@Keep
object ReadBookConfig {
    const val configFileName = "readConfig.json"
    const val shareConfigFileName = "shareReadConfig.json"
    val configFilePath = FileUtils.getPath(appCtx.filesDir, configFileName)
    val shareConfigFilePath = FileUtils.getPath(appCtx.filesDir, shareConfigFileName)
    val configList: ArrayList<Config> = arrayListOf()
    lateinit var shareConfig: Config
    private var appearanceBook: Book? = null
    private var appearanceJson: String? = null
    private var appearanceConfig: Config? = null

    val bookConfig: Config?
        get() {
            val book = ReadBook.book.takeUnless { isComic }
            val json = book?.readConfig?.readerAppearance
            if (appearanceBook !== book || appearanceJson != json) {
                appearanceBook = book
                appearanceJson = json
                appearanceConfig = json?.let {
                    GSON.fromJsonObject<Config>(it).getOrNull()
                }
            }
            return appearanceConfig
        }

    val hasBookAppearance: Boolean get() = bookConfig != null

    var systemTypeface: Int
        get() = bookConfig?.systemTypefaceOverride ?: AppConfig.systemTypefaces
        set(value) {
            val local = bookConfig
            if (local == null) AppConfig.systemTypefaces = value else local.systemTypefaceOverride = value
        }

    var animationSpeed: Int
        get() = (bookConfig?.animationSpeedOverride ?: AppConfig.pageAnimationSpeed).coerceIn(0, 2000)
        set(value) {
            val local = bookConfig
            if (local == null) AppConfig.pageAnimationSpeed = value else local.animationSpeedOverride = value.coerceIn(0, 2000)
        }

    /** The quick scope switch keeps the other profile intact, including across sessions. */
    fun switchAppearanceScope(bookOnly: Boolean) {
        val book = ReadBook.book ?: return
        if (bookOnly == hasBookAppearance || isComic) return
        if (!bookOnly) {
            book.config.savedReaderAppearance = book.config.readerAppearance
            useDefaultAppearance(keepSaved = true)
        } else {
            val saved = book.config.savedReaderAppearance
            if (saved == null) {
                useBookAppearance()
            } else {
                book.config.readerAppearance = saved
                book.config.savedReaderAppearance = null
                book.setPageAnim(null)
                ReadBook.saveRead()
            }
        }
    }

    fun useBookAppearance() {
        val book = ReadBook.book ?: return
        if (hasBookAppearance || isComic) return
        val local = config.withAppearanceFrom(durConfig).apply {
            systemTypefaceOverride = AppConfig.systemTypefaces
            animationSpeedOverride = AppConfig.pageAnimationSpeed
            justifyOverride = textFullJustify
            setCurPageAnim(book.getPageAnim())
        }
        book.config.readerAppearance = GSON.toJson(local)
        book.setPageAnim(null)
        ReadBook.saveRead()
    }

    fun useDefaultAppearance(promoteCurrent: Boolean = false, keepSaved: Boolean = false) {
        val book = ReadBook.book ?: return
        if (!keepSaved) book.config.savedReaderAppearance = null
        if (promoteCurrent) {
            val local = bookConfig?.copy() ?: return
            configList[validStyleIndex()] = local
            val typeface = local.systemTypefaceOverride
            val animationSpeed = local.animationSpeedOverride
            book.config.readerAppearance = null
            typeface?.let { AppConfig.systemTypefaces = it }
            animationSpeed?.let { AppConfig.pageAnimationSpeed = it }
            local.justifyOverride?.let { appCtx.putPrefBoolean(PreferKey.textFullJustify, it) }
            local.justifyOverride = null
            local.systemTypefaceOverride = null
            local.animationSpeedOverride = null
            if (shareLayout) shareConfig = local.copy()
        } else {
            book.config.readerAppearance = null
        }
        book.setPageAnim(null)
        ReadBook.saveRead()
        save()
    }

    var durConfig
        get() = bookConfig ?: getConfig(styleSelect)
        set(value) {
            if (hasBookAppearance) {
                appearanceConfig = value
                save()
                return
            }
            val index = validStyleIndex()
            configList[index] = value
            if (shareLayout) {
                shareConfig = value
            }
        }

    var isComic: Boolean = false

    val readerNight: Boolean
        get() = if (isComic || AppConfig.isEInkMode) AppConfig.isNightTheme else
            appCtx.getPrefBoolean("readerNightOverride", AppConfig.isNightTheme)

    fun setReaderNightOverride(night: Boolean?) {
        val edit = appCtx.defaultSharedPreferences.edit()
        if (night == null || night == AppConfig.isNightTheme) edit.remove("readerNightOverride")
        else edit.putBoolean("readerNightOverride", night)
        edit.apply()
    }

    var bg: Drawable? = null
    var bgMeanColor: Int = 0
    val textColor: Int get() = durConfig.curTextColor()
    val textAccentColor: Int get() = durConfig.curTextAccentColor()
    var isNineBgImg = false

    init {
        initConfigs()
        initShareConfig()
    }

    @Synchronized
    fun getConfig(index: Int): Config {
        if (configList.isEmpty()) {
            resetAll()
        }
        return configList.getOrNull(index) ?: configList[0]
    }

    fun initConfigs() {
        val configFile = File(configFilePath)
        var configs: List<Config>? = null
        if (configFile.exists()) {
            try {
                val json = configFile.readText()
                configs = GSON.fromJsonArray<Config>(json).getOrThrow()
            } catch (e: Exception) {
                AppLog.put("读取排版配置文件出错", e)
            }
        }
        val defaultConfigs = DefaultData.readConfigs
        val useBundledDefault = configs?.size != 1
        (configs?.takeIf { it.size == 1 } ?: defaultConfigs).let {
            configList.clear()
            configList.addAll(it.map(::upgradeOriginalPaper))
            configList.forEach(::normalizeDefaultTipSlots)
        }
        if (configList.size == 1) {
            appCtx.putPrefInt(PreferKey.readStyleSelect, 0)
            appCtx.putPrefInt(PreferKey.comicStyleSelect, 0)
            if (useBundledDefault) {
                appCtx.putPrefBoolean(PreferKey.shareLayout, false)
            }
        }
    }

    /** Upgrade only an untouched copy of the former bundled preset, including its normalized tip slots. */
    private fun upgradeOriginalPaper(saved: Config): Config {
        if (saved.bgType != 1 || saved.bgStr != "羊皮纸4.jpg") return saved
        val current = DefaultData.readConfigs.singleOrNull()?.copy() ?: return saved
        val old = current.copy(
            bgStr = "羊皮纸4.jpg", bgStrNight = "羊皮纸4.jpg", bgStrEInk = "羊皮纸4.jpg",
            bgType = 1, bgTypeNight = 1, bgTypeEInk = 1,
            bgAlpha = 90, bgBrightness = 45, bgSaturation = 45,
            darkStatusIconNight = true, textColor = "#3E3D3B", textColorNight = "#3E3D3B",
            textAccentColor = "#E53935", textAccentColorNight = "#FE4D55",
            pageAnim = 0, lineHeightPercent = null, textSize = 17, letterSpacing = 0f, lineSpacingExtra = 13, paragraphSpacing = 8,
            titleSize = 15, titleBottomSpacing = 0, paddingTop = 10, paddingBottom = 5,
            paddingLeft = 20, paddingRight = 20
        )
        normalizeDefaultTipSlots(old)
        normalizeDefaultTipSlots(saved)
        return if (old == saved) current else saved
    }

    private fun normalizeDefaultTipSlots(config: Config) {
        if (
            config.tipHeaderLeft == ReadTipConfig.chapterTitle &&
            config.tipHeaderMiddle == ReadTipConfig.none &&
            config.tipHeaderRight == ReadTipConfig.time &&
            config.tipFooterLeft == ReadTipConfig.bookName &&
            config.tipFooterMiddle == ReadTipConfig.none &&
            config.tipFooterRight == ReadTipConfig.pageAndTotal
        ) {
            config.tipHeaderLeft = ReadTipConfig.time
            config.tipHeaderRight = ReadTipConfig.battery
            config.tipFooterLeft = ReadTipConfig.chapterTitle
            config.tipFooterRight = ReadTipConfig.totalProgress
        }
    }

    fun initShareConfig() {
        val configFile = File(shareConfigFilePath)
        var c: Config? = null
        if (configFile.exists()) {
            try {
                val json = configFile.readText()
                c = GSON.fromJsonObject<Config>(json).getOrThrow()
            } catch (e: Exception) {
                e.printOnDebug()
            }
        }
        shareConfig = c?.let(::upgradeOriginalPaper) ?: configList.firstOrNull() ?: Config()
        normalizeDefaultTipSlots(shareConfig)
    }

    fun upBg(width: Int, height: Int) {
        isNineBgImg = durConfig.curBgStr().endsWith(".9.png")
        val drawable = durConfig.curBgDrawable(width, height)
        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            bgMeanColor = drawable.bitmap.getMeanColor()
        } else if (drawable is ColorDrawable) {
            bgMeanColor = drawable.color
        }
        val tmp = bg
        bg = drawable
        if (tmp is BitmapDrawable) { //太快执行，可能还正在被使用，延时防崩溃
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                tmp.bitmap?.recycle()
            }
        }
    }

    fun save() {
        val book = ReadBook.book
        bookConfig?.let { local ->
            val json = GSON.toJson(local)
            book?.config?.readerAppearance = json
            appearanceJson = json
            ReadBook.saveRead()
        }
        Coroutine.async {
            synchronized(this) {
                GSON.toJson(configList).let {
                    FileUtils.delete(configFilePath)
                    FileUtils.createFileIfNotExist(configFilePath).writeText(it)
                }
                GSON.toJson(shareConfig).let {
                    FileUtils.delete(shareConfigFilePath)
                    FileUtils.createFileIfNotExist(shareConfigFilePath).writeText(it)
                }
            }
        }
    }

    fun getAllPicBgStr(): ArrayList<String> {
        val list = arrayListOf<String>()
        configList.forEach {
            if (it.bgType == 2) {
                list.add(it.bgStr)
            }
            if (it.bgTypeNight == 2) {
                list.add(it.bgStrNight)
            }
            if (it.bgTypeEInk == 2) {
                list.add(it.bgStrEInk)
            }
        }
        return list
    }

    fun deleteDur(): Boolean {
        if (configList.size > 1) {
            val removeIndex = styleSelect
            configList.removeAt(removeIndex)
            if (removeIndex <= readStyleSelect) {
                readStyleSelect -= 1
            }
            if (removeIndex <= comicStyleSelect) {
                comicStyleSelect -= 1
            }
            return true
        }
        return false
    }

    fun clearBgAndCache() {
        // The background library is shared by saved themes and inactive per-book profiles.
        // Only exported temporary files can be discarded without consulting those owners.
        FileUtils.delete(appCtx.externalCache.getFile("readConfig"))
        val configZipPath = FileUtils.getPath(appCtx.externalCache, "readConfig.zip")
        FileUtils.delete(configZipPath)
    }

    private fun resetAll() {
        DefaultData.readConfigs.let {
            configList.clear()
            configList.addAll(it)
            save()
        }
    }

    private fun validStyleIndex(): Int {
        return styleSelect.coerceIn(0, (configList.size - 1).coerceAtLeast(0))
    }

    //配置写入读取
    var readBodyToLh = appCtx.getPrefBoolean(PreferKey.readBodyToLh, true)
    var autoReadSpeed = appCtx.getPrefInt(PreferKey.autoReadSpeed, 10)
        set(value) {
            field = value
            appCtx.putPrefInt(PreferKey.autoReadSpeed, value)
        }
    var autoReadMode = appCtx.getPrefInt(PreferKey.autoReadMode, AUTO_READ_MODE_SCROLL)
        set(value) {
            field = value
            appCtx.putPrefInt(PreferKey.autoReadMode, value)
        }
    var styleSelect: Int
        get() = if (isComic) comicStyleSelect else readStyleSelect
        set(value) {
            if (isComic) {
                comicStyleSelect = value
            } else {
                readStyleSelect = value
            }
        }
    var readStyleSelect = appCtx.getPrefInt(PreferKey.readStyleSelect)
        set(value) {
            field = value
            if (appCtx.getPrefInt(PreferKey.readStyleSelect) != value) {
                appCtx.putPrefInt(PreferKey.readStyleSelect, value)
            }
        }
    var comicStyleSelect = appCtx.getPrefInt(PreferKey.comicStyleSelect, readStyleSelect)
        set(value) {
            field = value
            if (appCtx.getPrefInt(PreferKey.comicStyleSelect) != value) {
                appCtx.putPrefInt(PreferKey.comicStyleSelect, value)
            }
        }
    var shareLayout = appCtx.getPrefBoolean(PreferKey.shareLayout)
        set(value) {
            field = value
            if (appCtx.getPrefBoolean(PreferKey.shareLayout) != value) {
                appCtx.putPrefBoolean(PreferKey.shareLayout, value)
            }
        }

    /**
     * 两端对齐
     */
    var textFullJustify: Boolean
        get() = bookConfig?.justifyOverride ?: appCtx.getPrefBoolean(PreferKey.textFullJustify, true)
        set(value) {
            val local = bookConfig
            if (local == null) appCtx.putPrefBoolean(PreferKey.textFullJustify, value)
            else local.justifyOverride = value
        }

    /**
     * 底部对齐
     */
    val textBottomJustify get() = appCtx.getPrefBoolean(PreferKey.textBottomJustify, true)

    var hideStatusBar = appCtx.getPrefBoolean(PreferKey.hideStatusBar)
    var hideNavigationBar = appCtx.getPrefBoolean(PreferKey.hideNavigationBar)
    var useZhLayout = appCtx.getPrefBoolean(PreferKey.useZhLayout)

    val config get() = bookConfig ?: if (shareLayout) shareConfig else durConfig

    data class AppearanceSnapshot(
        val bookUrl: String?,
        val local: Config?,
        val defaults: List<Config>,
        val shared: Config,
        val typeface: Int,
        val animationSpeed: Int,
        val bookPageAnim: Int?,
        val savedReaderAppearance: String?,
        val justify: Boolean
    )

    fun captureAppearance() = AppearanceSnapshot(
        ReadBook.book?.bookUrl, bookConfig?.copy(), configList.map { it.copy() },
        shareConfig.copy(), AppConfig.systemTypefaces,
        appCtx.getPrefInt(PreferKey.pageAnimationSpeed, 300), ReadBook.book?.readConfig?.pageAnim,
        ReadBook.book?.readConfig?.savedReaderAppearance,
        appCtx.getPrefBoolean(PreferKey.textFullJustify, true)
    )

    fun restoreAppearance(snapshot: AppearanceSnapshot) {
        val book = ReadBook.book ?: return
        if (snapshot.bookUrl != book.bookUrl) return
        book.config.readerAppearance = snapshot.local?.let(GSON::toJson)
        book.config.savedReaderAppearance = snapshot.savedReaderAppearance
        book.setPageAnim(snapshot.bookPageAnim)
        configList.clear()
        configList.addAll(snapshot.defaults.map { it.copy() })
        shareConfig = snapshot.shared.copy()
        appCtx.putPrefBoolean(PreferKey.textFullJustify, snapshot.justify)
        appCtx.putPrefInt(PreferKey.systemTypefaces, snapshot.typeface)
        appCtx.putPrefInt(PreferKey.pageAnimationSpeed, snapshot.animationSpeed)
        save()
        ReadBook.saveRead()
    }

    var bgAlpha: Int
        get() = durConfig.bgAlpha
        set(value) {
            durConfig.bgAlpha = value
        }

    var bgBrightness: Int
        get() = durConfig.bgBrightness
        set(value) {
            durConfig.bgBrightness = value.coerceIn(0, 100)
        }

    var bgSaturation: Int
        get() = durConfig.bgSaturation
        set(value) {
            durConfig.bgSaturation = value.coerceIn(0, 100)
        }

    var pageAnim: Int
        get() = config.curPageAnim()
        set(@PageAnim.Anim value) {
            setGlobalPageAnim(value)
        }

    private fun setGlobalPageAnim(@PageAnim.Anim value: Int) {
        bookConfig?.let {
            it.setCurPageAnim(value)
            return
        }
        configList.forEach { it.setCurPageAnim(value) }
        shareConfig.setCurPageAnim(value)
    }

    const val AUTO_READ_MODE_SCROLL = 0
    const val AUTO_READ_MODE_TIMED = 1

    var textFont: String
        get() = config.textFont
        set(value) {
            config.textFont = value
        }

    var textBold: Int
        get() = config.textBold
        set(value) {
            config.textBold = value
        }

    var textWeight: Int
        get() = when {
            config.textWeight != 50 -> config.textWeight
            config.textBold == 1 -> 80
            config.textBold == 2 -> 20
            else -> config.textWeight
        }
        set(value) {
            config.textWeight = value.coerceIn(0, 100)
        }

    var textSize: Int
        get() = config.textSize
        set(value) {
            config.textSize = value
        }

    var letterSpacing: Float
        get() = config.letterSpacing
        set(value) {
            config.letterSpacing = value
        }

    // Older profiles store line height in tenths. Retain their value until it is edited.
    var lineHeightPercent: Int
        get() = config.lineHeightPercent ?: (config.lineSpacingExtra * 10)
        set(value) {
            config.lineHeightPercent = value
            config.lineSpacingExtra = value / 10
        }

    fun changeBodySize(size: Int) {
        val oldSize = textSize
        if (oldSize == size) return
        val title = oldSize + titleSize
        val spacing = oldSize * letterSpacing
        textSize = size
        titleSize = title - size
        letterSpacing = spacing / size.coerceAtLeast(1)
    }

    var lineSpacingExtra: Int
        get() = config.lineSpacingExtra
        set(value) {
            config.lineSpacingExtra = value
            config.lineHeightPercent = null
        }

    var paragraphSpacing: Int
        get() = config.paragraphSpacing
        set(value) {
            config.paragraphSpacing = value
        }

    var paperInkStrength: Int
        get() = config.curPaperInkStrength()
        set(value) {
            config.paperInkStrength = value.coerceIn(0, 100)
            config.paperEffect = false
        }

    /**
     * 标题位置 0:居左 1:居中 2:隐藏
     */
    var titleMode: Int
        get() = config.titleMode
        set(value) {
            config.titleMode = value
        }
    var titleSize: Int
        get() = config.titleSize
        set(value) {
            config.titleSize = value
        }

    /**
     * 是否标题居中
     */
    val isMiddleTitle get() = titleMode == 1

    var titleTopSpacing: Int
        get() = config.titleTopSpacing
        set(value) {
            config.titleTopSpacing = value
        }

    var titleBottomSpacing: Int
        get() = config.titleBottomSpacing
        set(value) {
            config.titleBottomSpacing = value
        }

    var paragraphIndent: String
        get() = config.paragraphIndent
        set(value) {
            config.paragraphIndent = value
        }

    var paragraphIndentSize: Int
        get() = paragraphIndent.length
        set(value) {
            paragraphIndent = "　".repeat(value.coerceIn(0, 8))
        }

    var underlineMode: Int
        get() = config.underlineMode
        set(value) {
            config.underlineMode = value
        }

    var paddingBottom: Int
        get() = config.paddingBottom
        set(value) {
            config.paddingBottom = value
        }

    var paddingLeft: Int
        get() = config.paddingLeft
        set(value) {
            config.paddingLeft = value
        }

    var paddingRight: Int
        get() = config.paddingRight
        set(value) {
            config.paddingRight = value
        }

    var paddingTop: Int
        get() = config.paddingTop
        set(value) {
            config.paddingTop = value
        }

    var headerPaddingBottom: Int
        get() = config.headerPaddingBottom
        set(value) {
            config.headerPaddingBottom = value
        }

    var headerPaddingLeft: Int
        get() = config.headerPaddingLeft
        set(value) {
            config.headerPaddingLeft = value
        }

    var headerPaddingRight: Int
        get() = config.headerPaddingRight
        set(value) {
            config.headerPaddingRight = value
        }

    var headerPaddingTop: Int
        get() = config.headerPaddingTop
        set(value) {
            config.headerPaddingTop = value
        }

    var footerPaddingBottom: Int
        get() = config.footerPaddingBottom
        set(value) {
            config.footerPaddingBottom = value
        }

    var footerPaddingLeft: Int
        get() = config.footerPaddingLeft
        set(value) {
            config.footerPaddingLeft = value
        }

    var footerPaddingRight: Int
        get() = config.footerPaddingRight
        set(value) {
            config.footerPaddingRight = value
        }

    var footerPaddingTop: Int
        get() = config.footerPaddingTop
        set(value) {
            config.footerPaddingTop = value
        }

    var showHeaderLine: Boolean
        get() = config.showHeaderLine
        set(value) {
            config.showHeaderLine = value
        }

    var showFooterLine: Boolean
        get() = config.showFooterLine
        set(value) {
            config.showFooterLine = value
        }

    fun getExportConfig(): Config {
        val exportConfig = durConfig.copy()
        if (shareLayout && !hasBookAppearance) {
            exportConfig.textFont = shareConfig.textFont
            exportConfig.textBold = shareConfig.textBold
            exportConfig.textWeight = shareConfig.textWeight
            exportConfig.textSize = shareConfig.textSize
            exportConfig.letterSpacing = shareConfig.letterSpacing
            exportConfig.lineSpacingExtra = shareConfig.lineSpacingExtra
            exportConfig.lineHeightPercent = shareConfig.lineHeightPercent
            exportConfig.paragraphSpacing = shareConfig.paragraphSpacing
            exportConfig.paragraphIndent = paragraphIndent
            exportConfig.paperEffect = shareConfig.paperEffect
            exportConfig.paperInkStrength = shareConfig.paperInkStrength
            exportConfig.titleMode = shareConfig.titleMode
            exportConfig.titleSize = shareConfig.titleSize
            exportConfig.titleTopSpacing = shareConfig.titleTopSpacing
            exportConfig.titleBottomSpacing = shareConfig.titleBottomSpacing
            exportConfig.paddingBottom = shareConfig.paddingBottom
            exportConfig.paddingLeft = shareConfig.paddingLeft
            exportConfig.paddingRight = shareConfig.paddingRight
            exportConfig.paddingTop = shareConfig.paddingTop
            exportConfig.headerPaddingBottom = shareConfig.headerPaddingBottom
            exportConfig.headerPaddingLeft = shareConfig.headerPaddingLeft
            exportConfig.headerPaddingRight = shareConfig.headerPaddingRight
            exportConfig.headerPaddingTop = shareConfig.headerPaddingTop
            exportConfig.footerPaddingBottom = shareConfig.footerPaddingBottom
            exportConfig.footerPaddingLeft = shareConfig.footerPaddingLeft
            exportConfig.footerPaddingRight = shareConfig.footerPaddingRight
            exportConfig.footerPaddingTop = shareConfig.footerPaddingTop
            exportConfig.showHeaderLine = shareConfig.showHeaderLine
            exportConfig.showFooterLine = shareConfig.showFooterLine
            exportConfig.tipHeaderLeft = shareConfig.tipHeaderLeft
            exportConfig.tipHeaderMiddle = shareConfig.tipHeaderMiddle
            exportConfig.tipHeaderRight = shareConfig.tipHeaderRight
            exportConfig.tipFooterLeft = shareConfig.tipFooterLeft
            exportConfig.tipFooterMiddle = shareConfig.tipFooterMiddle
            exportConfig.tipFooterRight = shareConfig.tipFooterRight
            exportConfig.tipColor = shareConfig.tipColor
            exportConfig.tipDividerColor = shareConfig.tipDividerColor
            exportConfig.underlineMode = shareConfig.underlineMode
            exportConfig.headerMode = shareConfig.headerMode
            exportConfig.footerMode = shareConfig.footerMode
        }
        return exportConfig
    }

    fun import(byteArray: ByteArray): Config {
        val configZipPath = FileUtils.getPath(appCtx.externalCache, "readConfig.zip")
        FileUtils.delete(configZipPath)
        val zipFile = FileUtils.createFileIfNotExist(configZipPath)
        zipFile.writeBytes(byteArray)
        val configDir = appCtx.externalCache.getFile("readConfig")
        configDir.createFolderReplace()
        ZipUtils.unZipToPath(zipFile, configDir)
        val configFile = configDir.getFile(configFileName)
        val config: Config = GSON.fromJsonObject<Config>(configFile.readText()).getOrThrow()
        if (config.textFont.isNotEmpty() && BuiltInReadFonts.assetPath(config.textFont) == null) {
            val fontName = config.textFont
            val fontPath =
                FileUtils.getPath(appCtx.externalFiles, "font", fontName)
            val fontFile = configDir.getFile(fontName)
            if (fontFile.exists()) {
                if (!FileUtils.exist(fontPath)) {
                    fontFile.copyTo(File(fontPath))
                }
                config.textFont = fontPath
            } else {
                config.textFont = ""
            }
        }
        if (config.bgType == 2) {
            val bgName = FileUtils.getName(config.bgStr)
            config.bgStr = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStr = bgPath
        } else if (config.bgType == 0) {
            config.bgStr.toColorInt()
        }
        if (config.bgTypeNight == 2) {
            val bgName = FileUtils.getName(config.bgStrNight)
            config.bgStrNight = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStrNight = bgPath
        } else if (config.bgTypeNight == 0) {
            config.bgStrNight.toColorInt()
        }
        if (config.bgTypeEInk == 2) {
            val bgName = FileUtils.getName(config.bgStrEInk)
            config.bgStrEInk = bgName
            val bgPath = FileUtils.getPath(appCtx.externalFiles, "bg", bgName)
            if (!FileUtils.exist(bgPath)) {
                val bgFile = configDir.getFile(bgName)
                if (bgFile.exists()) {
                    bgFile.copyTo(File(bgPath))
                }
            }
            config.bgStrEInk = bgPath
        } else if (config.bgTypeEInk == 0) {
            config.bgStrEInk.toColorInt()
        }
        config.curTextColor()
        config.curTextAccentColor()
        return config
    }

    @Keep
    data class Config(
        var name: String = "",
        var bgStr: String = "#EEEEEE",//白天背景
        var bgStrNight: String = "#000000",//夜间背景
        var bgStrEInk: String = "#FFFFFF",//EInk背景
        var bgAlpha: Int = 100,//背景透明度
        var bgBrightness: Int = 50,
        var bgSaturation: Int = 50,
        var bgType: Int = 0,//白天背景类型 0:颜色, 1:assets图片, 2其它图片
        var bgTypeNight: Int = 0,//夜间背景类型
        var bgTypeEInk: Int = 0,//EInk背景类型
        private var darkStatusIcon: Boolean = true,//白天是否暗色状态栏
        private var darkStatusIconNight: Boolean = false,//晚上是否暗色状态栏
        private var darkStatusIconEInk: Boolean = true,
        private var textColor: String = "#3E3D3B",//白天文字颜色
        private var textColorNight: String = "#ADADAD",//夜间文字颜色
        private var textColorEInk: String = "#000000",
        private var textAccentColor: String = "#E53935",//白天强调文字颜色
        private var textAccentColorNight: String = "#FE4D55",//夜间强调文字颜色
        private var textAccentColorEInk: String = "#000000",
        private var readScrollFollowBackground: Boolean = false,
        private var readScrollFollowBackgroundNight: Boolean = false,
        private var readScrollFollowBackgroundEInk: Boolean = false,
        private var pageAnim: Int = 0,//翻页动画
        private var pageAnimEInk: Int = 4,
        var textFont: String = "",//字体
        var textBold: Int = 0,//是否粗体字 0:正常, 1:粗体, 2:细体
        var textWeight: Int = 50,
        var textSize: Int = 20,//文字大小
        var letterSpacing: Float = 0.1f,//字间距
        var lineSpacingExtra: Int = 12,//行间距
        var paragraphSpacing: Int = 2,//段距
        var paperEffect: Boolean = false,//纸质化
        var paperInkStrength: Int = 0,//纸墨融合强度
        var titleMode: Int = 0,//标题位置 0:居左 1:居中 2:隐藏
        var titleSize: Int = 0,
        var titleTopSpacing: Int = 0,
        var titleBottomSpacing: Int = 0,
        var paragraphIndent: String = "　　",//段落缩进
        var underlineMode: Int = 0, //下划线
        var paddingBottom: Int = 6,
        var paddingLeft: Int = 16,
        var paddingRight: Int = 16,
        var paddingTop: Int = 6,
        var headerPaddingBottom: Int = 0,
        var headerPaddingLeft: Int = 16,
        var headerPaddingRight: Int = 16,
        var headerPaddingTop: Int = 0,
        var footerPaddingBottom: Int = 6,
        var footerPaddingLeft: Int = 16,
        var footerPaddingRight: Int = 16,
        var footerPaddingTop: Int = 6,
        var showHeaderLine: Boolean = false,
        var showFooterLine: Boolean = true,
        var tipHeaderLeft: Int = ReadTipConfig.time,
        var tipHeaderMiddle: Int = ReadTipConfig.none,
        var tipHeaderRight: Int = ReadTipConfig.battery,
        var tipFooterLeft: Int = ReadTipConfig.chapterTitle,
        var tipFooterMiddle: Int = ReadTipConfig.none,
        var tipFooterRight: Int = ReadTipConfig.totalProgress,
        var tipColor: Int = 0,
        var tipDividerColor: Int = -1,
        var headerMode: Int = 0,
        var footerMode: Int = 0,
        var systemTypefaceOverride: Int? = null,
        var animationSpeedOverride: Int? = null,
        var justifyOverride: Boolean? = null,
        var lineHeightPercent: Int? = null
    ) {

        // Shared layout and per-style day/night colors must both survive scope changes.
        fun withAppearanceFrom(source: Config): Config = copy(
            bgStr = source.bgStr, bgStrNight = source.bgStrNight, bgStrEInk = source.bgStrEInk,
            bgType = source.bgType, bgTypeNight = source.bgTypeNight, bgTypeEInk = source.bgTypeEInk,
            textColor = source.textColor, textColorNight = source.textColorNight,
            textColorEInk = source.textColorEInk, textAccentColor = source.textAccentColor,
            textAccentColorNight = source.textAccentColorNight, textAccentColorEInk = source.textAccentColorEInk,
            darkStatusIcon = source.darkStatusIcon, darkStatusIconNight = source.darkStatusIconNight,
            darkStatusIconEInk = source.darkStatusIconEInk
        )

        @Transient
        private var textColorIntEInk = -1

        @Transient
        private var textColorIntNight = -1

        @Transient
        private var textColorInt = -1

        @Transient
        private var initColorInt = false

        private fun initColorInt() {
            textColorIntEInk = textColorEInk.toColorInt()
            textColorIntNight = textColorNight.toColorInt()
            textColorInt = textColor.toColorInt()
            initColorInt = true
        }

        @Transient
        private var textAccentColorIntEInk = -1

        @Transient
        private var textAccentColorIntNight = -1

        @Transient
        private var textAccentColorInt = -1

        @Transient
        private var initAccentColorInt = false

        private fun initAccentColorInt() {
            textAccentColorIntEInk = textAccentColorEInk.toColorInt()
            textAccentColorIntNight = textAccentColorNight.toColorInt()
            textAccentColorInt = textAccentColor.toColorInt()
            initAccentColorInt = true
        }

        fun setCurTextColor(color: Int) {
            when {
                AppConfig.isEInkMode -> {
                    textColorEInk = "#${color.hexString}"
                    textColorIntEInk = color
                }

                readerNight -> {
                    textColorNight = "#${color.hexString}"
                    textColorIntNight = color
                }

                else -> {
                    textColor = "#${color.hexString}"
                    textColorInt = color
                }
            }
        }

        fun curTextColor(): Int {
            if (!initColorInt) {
                initColorInt()
            }
            return when {
                AppConfig.isEInkMode -> textColorIntEInk
                readerNight -> textColorIntNight
                else -> textColorInt
            }
        }

        fun setCurTextAccentColor(color: Int) {
            when {
                AppConfig.isEInkMode -> {
                    textAccentColorEInk = "#${color.hexString}"
                    textAccentColorIntEInk = color
                }

                readerNight -> {
                    textAccentColorNight = "#${color.hexString}"
                    textAccentColorIntNight = color
                }

                else -> {
                    textAccentColor = "#${color.hexString}"
                    textAccentColorInt = color
                }
            }
        }

        fun curTextAccentColor(): Int {
            if (!initAccentColorInt) {
                initAccentColorInt()
            }
            return when {
                AppConfig.isEInkMode -> textAccentColorIntEInk
                readerNight -> textAccentColorIntNight
                else -> textAccentColorInt
            }
        }

        fun setCurStatusIconDark(isDark: Boolean) {
            when {
                AppConfig.isEInkMode -> darkStatusIconEInk = isDark
                readerNight -> darkStatusIconNight = isDark
                else -> darkStatusIcon = isDark
            }
        }

        fun curStatusIconDark(): Boolean {
            return when {
                AppConfig.isEInkMode -> darkStatusIconEInk
                readerNight -> darkStatusIconNight
                else -> darkStatusIcon
            }
        }

        fun setCurPageAnim(@PageAnim.Anim anim: Int) {
            when {
                AppConfig.isEInkMode -> pageAnimEInk = anim
                else -> pageAnim = anim
            }
        }

        fun curPageAnim(): Int {
            return when {
                AppConfig.isEInkMode -> pageAnimEInk
                else -> pageAnim
            }
        }

        fun setCurBg(bgType: Int, bg: String) {
            when {
                AppConfig.isEInkMode -> {
                    bgTypeEInk = bgType
                    bgStrEInk = bg
                }

                readerNight -> {
                    bgTypeNight = bgType
                    bgStrNight = bg
                }

                else -> {
                    this.bgType = bgType
                    bgStr = bg
                }
            }
        }

        fun curBgStr(): String {
            return when {
                AppConfig.isEInkMode -> bgStrEInk
                readerNight -> bgStrNight
                else -> bgStr
            }
        }

        fun curBgType(): Int {
            return when {
                AppConfig.isEInkMode -> bgTypeEInk
                readerNight -> bgTypeNight
                else -> bgType
            }
        }

        fun curReadScrollFollowBackground(): Boolean {
            return when {
                AppConfig.isEInkMode -> readScrollFollowBackgroundEInk
                readerNight -> readScrollFollowBackgroundNight
                else -> readScrollFollowBackground
            }
        }

        fun setCurReadScrollFollowBackground(value: Boolean) {
            when {
                AppConfig.isEInkMode -> readScrollFollowBackgroundEInk = value
                readerNight -> readScrollFollowBackgroundNight = value
                else -> readScrollFollowBackground = value
            }
        }

        fun curPaperInkStrength(): Int {
            return paperInkStrength.takeIf { it > 0 } ?: if (paperEffect) 60 else 0
        }

        fun curBgDrawable(width: Int, height: Int): Drawable {
            val curBgStr = curBgStr()
            val isNineBgImg = curBgStr.endsWith(".9.png")
            if (width == 0 || height == 0) {
                return appCtx.getCompatColor(R.color.background).toDrawable()
            }
            var bgDrawable: Drawable? = null
            val resources = appCtx.resources
            try {
                bgDrawable = when (curBgType()) {
                    0 -> curBgStr.toColorInt().toDrawable()
                    1 -> {
                        val path = "bg" + File.separator + curBgStr
                        val bitmap = BitmapUtils.decodeAssetsBitmap(appCtx, path, width, height)
                        bitmap?.resizeAndRecycle(width, height)?.toDrawable(resources)
                    }

                    else -> {
                        val path = curBgStr.let {
                            if (it.contains(File.separator)) it
                            else FileUtils.getPath(appCtx.externalFiles, "bg", it)
                        }
                        if (isNineBgImg) {
                            BitmapUtils.decodeNinePatchDrawable(path)
                        } else {
                            val bitmap = BitmapUtils.decodeBitmap(path, width, height)
                            bitmap?.resizeAndRecycle(width, height)?.toDrawable(resources)
                        }
                    }
                }
            } catch (e: OutOfMemoryError) {
                e.printOnDebug()
            } catch (e: Exception) {
                e.printOnDebug()
            }
            return applyBackgroundTone(
                bgDrawable ?: appCtx.getCompatColor(R.color.background).toDrawable()
            )
        }

        private fun applyBackgroundTone(drawable: Drawable): Drawable {
            if (bgBrightness == 50 && bgSaturation == 50) {
                return drawable
            }
            val saturation = (bgSaturation / 50f).coerceIn(0f, 2f)
            val brightnessOffset = ((bgBrightness - 50) * 2.55f).coerceIn(-127.5f, 127.5f)
            val matrix = ColorMatrix().apply {
                setSaturation(saturation)
                postConcat(
                    ColorMatrix(
                        floatArrayOf(
                            1f, 0f, 0f, 0f, brightnessOffset,
                            0f, 1f, 0f, 0f, brightnessOffset,
                            0f, 0f, 1f, 0f, brightnessOffset,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            return drawable.mutate().apply {
                colorFilter = ColorMatrixColorFilter(matrix)
            }
        }

        fun getBgPath(bgIndex: Int): String? {
            val bgType = when (bgIndex) {
                0 -> bgType
                1 -> bgTypeNight
                2 -> bgTypeEInk
                else -> error("unknown bgIndex: $bgIndex")
            }
            if (bgType != 2) {
                return null
            }
            val bgStr = when (bgIndex) {
                0 -> bgStr
                1 -> bgStrNight
                2 -> bgStrEInk
                else -> error("unknown bgIndex: $bgIndex")
            }
            val path = if (bgStr.contains(File.separator)) {
                bgStr
            } else {
                FileUtils.getPath(appCtx.externalFiles, "bg", bgStr)
            }
            return path
        }

        fun toMap() = mapOf(
            "name" to name,
            "bgStr" to bgStr,
            "bgStrNight" to bgStrNight,
            "bgStrEInk" to bgStrEInk,
            "bgAlpha" to bgAlpha,
            "bgBrightness" to bgBrightness,
            "bgSaturation" to bgSaturation,
            "bgType" to bgType,
            "bgTypeNight" to bgTypeNight,
            "bgTypeEInk" to bgTypeEInk,
            "darkStatusIcon" to darkStatusIcon,
            "darkStatusIconNight" to darkStatusIconNight,
            "darkStatusIconEInk" to darkStatusIconEInk,
            "textColor" to textColor,
            "textColorNight" to textColorNight,
            "textColorEInk" to textColorEInk,
            "textColorInt" to textColorInt,
            "textColorIntNight" to textColorIntNight,
            "textColorIntEInk" to textColorIntEInk,
            "textAccentColor" to textAccentColor,
            "textAccentColorNight" to textAccentColorNight,
            "textAccentColorEInk" to textAccentColorEInk,
            "readScrollFollowBackground" to readScrollFollowBackground,
            "readScrollFollowBackgroundNight" to readScrollFollowBackgroundNight,
            "readScrollFollowBackgroundEInk" to readScrollFollowBackgroundEInk,
            "textAccentColorInt" to textAccentColorInt,
            "textAccentColorIntNight" to textAccentColorIntNight,
            "textAccentColorIntEInk" to textAccentColorIntEInk,
            "pageAnim" to pageAnim,
            "pageAnimEInk" to pageAnimEInk,
            "textFont" to textFont,
            "textBold" to textBold,
            "textWeight" to textWeight,
            "textSize" to textSize,
            "letterSpacing" to letterSpacing,
            "lineSpacingExtra" to lineSpacingExtra,
            "paragraphSpacing" to paragraphSpacing,
            "paperEffect" to paperEffect,
            "paperInkStrength" to paperInkStrength,
            "titleMode" to titleMode,
            "titleSize" to titleSize,
            "titleTopSpacing" to titleTopSpacing,
            "titleBottomSpacing" to titleBottomSpacing,
            "paragraphIndent" to paragraphIndent,
            "underlineMode" to underlineMode,
            "paddingBottom" to paddingBottom,
            "paddingLeft" to paddingLeft,
            "paddingRight" to paddingRight,
            "paddingTop" to paddingTop,
            "headerPaddingBottom" to headerPaddingBottom,
            "headerPaddingLeft" to headerPaddingLeft,
            "headerPaddingRight" to headerPaddingRight,
            "headerPaddingTop" to headerPaddingTop,
            "footerPaddingBottom" to footerPaddingBottom,
            "footerPaddingLeft" to footerPaddingLeft,
            "footerPaddingRight" to footerPaddingRight,
            "footerPaddingTop" to footerPaddingTop,
            "showHeaderLine" to showHeaderLine,
            "showFooterLine" to showFooterLine,
            "tipHeaderLeft" to tipHeaderLeft,
            "tipHeaderMiddle" to tipHeaderMiddle,
            "tipHeaderRight" to tipHeaderRight,
            "tipFooterLeft" to tipFooterLeft,
            "tipFooterMiddle" to tipFooterMiddle,
            "tipFooterRight" to tipFooterRight,
            "tipColor" to tipColor,
            "tipDividerColor" to tipDividerColor,
            "headerMode" to headerMode,
            "footerMode" to footerMode
        )

    }

}
