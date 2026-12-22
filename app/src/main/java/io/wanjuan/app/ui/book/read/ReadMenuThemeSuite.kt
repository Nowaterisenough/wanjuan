package io.wanjuan.app.ui.book.read

import io.wanjuan.app.R
import android.content.Context
import android.graphics.Color
import androidx.annotation.Keep
import com.google.gson.JsonParser
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.help.config.ReadTipConfig
import io.wanjuan.app.model.ReadBook
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.putPrefString
import kotlin.math.abs

internal enum class AppearanceReset(val title: Int, val message: Int) {
    TEXT(R.string.reset_text_only, R.string.reset_text_note),
    LAYOUT(R.string.reset_layout_only, R.string.reset_layout_note),
    PAPER(R.string.reset_paper_only, R.string.reset_paper_note),
    TURN(R.string.reset_turn_only, R.string.reset_turn_note),
    THEME(R.string.reset_theme_all, R.string.reset_all_note)
}

@Keep
data class ReadMenuThemeSuite(
    val name: String,
    val backgroundColor: Int,
    val textColor: Int,
    val bgType: Int,
    val bgValue: String,
    val textSize: Int,
    val textWeight: Int,
    val textBold: Int = 0,
    val textFont: String? = "",
    val systemTypeface: Int = 0,
    val letterSpacing: Float,
    val lineSpacingExtra: Int,
    val paragraphSpacing: Int,
    val paragraphIndent: String? = null,
    val paddingTop: Int = 0,
    val paddingBottom: Int = 0,
    val paddingLeft: Int = 0,
    val paddingRight: Int = 0,
    val titleTopSpacing: Int = 0,
    val titleBottomSpacing: Int = 0,
    val titleSize: Int = 0,
    val titleMode: Int = 0,
    val headerMode: Int = 0,
    val headerPaddingTop: Int = 0,
    val headerPaddingBottom: Int = 0,
    val headerPaddingLeft: Int = 0,
    val headerPaddingRight: Int = 0,
    val showHeaderLine: Boolean = false,
    val footerMode: Int = 0,
    val footerPaddingTop: Int = 0,
    val footerPaddingBottom: Int = 0,
    val footerPaddingLeft: Int = 0,
    val footerPaddingRight: Int = 0,
    val showFooterLine: Boolean = false,
    val pageAnim: Int,
    val pageAnimationSpeed: Int,
    val bgBrightness: Int,
    val bgSaturation: Int,
    val bgAlpha: Int,
    val paperInkStrength: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val includeTypography: Boolean? = null,
    val includeBackground: Boolean? = null,
    val includeTurning: Boolean? = null,
    val fullJustify: Boolean? = null,
    // Null means an older theme did not record these options. Leave the current values intact.
    val pageInfo: PageInfo? = null,
    val underlineMode: Int? = null,
    val textAccent: Int? = null,
    val scrollWithPaper: Boolean? = null,
    val darkStatusIcons: Boolean? = null,
    val lineHeightPercent: Int? = null
) {

    @Keep
    data class PageInfo(
        val headerLeft: Int, val headerMiddle: Int, val headerRight: Int,
        val footerLeft: Int, val footerMiddle: Int, val footerRight: Int,
        val color: Int, val dividerColor: Int
    ) {
        fun apply() = with(ReadTipConfig) {
            tipHeaderLeft = headerLeft
            tipHeaderMiddle = headerMiddle
            tipHeaderRight = headerRight
            tipFooterLeft = footerLeft
            tipFooterMiddle = footerMiddle
            tipFooterRight = footerRight
            tipColor = color
            tipDividerColor = dividerColor
        }
    }

    // Themes saved before paragraph indentation was configurable used two full-width spaces.
    private val resolvedParagraphIndent: String get() = paragraphIndent ?: "　　"

    fun matchesCurrentTheme(): Boolean {
        return matches(captureCurrent(name))
    }

    fun matches(other: ReadMenuThemeSuite): Boolean {
        return (includeBackground == false || (textColor == other.textColor &&
                (textAccent == null || textAccent == other.textAccent) &&
                (scrollWithPaper == null || scrollWithPaper == other.scrollWithPaper) &&
                (darkStatusIcons == null || darkStatusIcons == other.darkStatusIcons) &&
                bgType == other.bgType &&
                bgValue.equals(other.bgValue, ignoreCase = true) &&
                bgBrightness == other.bgBrightness && bgSaturation == other.bgSaturation &&
                bgAlpha == other.bgAlpha && paperInkStrength == other.paperInkStrength)) &&
                (includeTypography == false || (
                (pageInfo == null || pageInfo == other.pageInfo) &&
                (underlineMode == null || underlineMode == other.underlineMode) &&
                (fullJustify == null || fullJustify == other.fullJustify) &&
                textSize == other.textSize &&
                textWeight == other.textWeight &&
                textBold == other.textBold &&
                textFont.orEmpty() == other.textFont.orEmpty() &&
                systemTypeface == other.systemTypeface &&
                abs(letterSpacing - other.letterSpacing) < 0.0001f &&
                (lineHeightPercent ?: lineSpacingExtra * 10) == (other.lineHeightPercent ?: other.lineSpacingExtra * 10) &&
                paragraphSpacing == other.paragraphSpacing &&
                resolvedParagraphIndent == other.resolvedParagraphIndent &&
                paddingTop == other.paddingTop &&
                paddingBottom == other.paddingBottom &&
                paddingLeft == other.paddingLeft &&
                paddingRight == other.paddingRight &&
                titleTopSpacing == other.titleTopSpacing &&
                titleBottomSpacing == other.titleBottomSpacing &&
                titleSize == other.titleSize &&
                titleMode == other.titleMode &&
                headerMode == other.headerMode &&
                headerPaddingTop == other.headerPaddingTop &&
                headerPaddingBottom == other.headerPaddingBottom &&
                headerPaddingLeft == other.headerPaddingLeft &&
                headerPaddingRight == other.headerPaddingRight &&
                showHeaderLine == other.showHeaderLine &&
                footerMode == other.footerMode &&
                footerPaddingTop == other.footerPaddingTop &&
                footerPaddingBottom == other.footerPaddingBottom &&
                footerPaddingLeft == other.footerPaddingLeft &&
                footerPaddingRight == other.footerPaddingRight &&
                showFooterLine == other.showFooterLine)) &&
                (includeTurning == false || (
                pageAnim == other.pageAnim &&
                pageAnimationSpeed == other.pageAnimationSpeed))
    }

    fun applyToReader() = applySection(AppearanceReset.THEME)

    internal fun applySection(section: AppearanceReset) {
        val entire = section == AppearanceReset.THEME
        if ((entire || section == AppearanceReset.PAPER) && includeBackground != false) {
            ReadBookConfig.durConfig.setCurBg(bgType, bgValue)
            ReadBookConfig.durConfig.setCurTextColor(textColor)
            textAccent?.let { ReadBookConfig.durConfig.setCurTextAccentColor(it) }
            scrollWithPaper?.let { ReadBookConfig.durConfig.setCurReadScrollFollowBackground(it) }
            darkStatusIcons?.let { ReadBookConfig.durConfig.setCurStatusIconDark(it) }
            ReadBookConfig.bgBrightness = bgBrightness
            ReadBookConfig.bgSaturation = bgSaturation
            ReadBookConfig.bgAlpha = bgAlpha
            ReadBookConfig.paperInkStrength = paperInkStrength
        }
        if ((entire || section == AppearanceReset.TEXT) && includeTypography != false) {
            val originalTitleSize = ReadBookConfig.textSize + ReadBookConfig.titleSize
            ReadBookConfig.textSize = textSize
            if (!entire) ReadBookConfig.titleSize = originalTitleSize - textSize
            underlineMode?.let { ReadBookConfig.underlineMode = it }
            ReadBookConfig.textWeight = textWeight
            ReadBookConfig.textBold = textBold
            ReadBookConfig.textFont = textFont.orEmpty()
            ReadBookConfig.systemTypeface = systemTypeface
            ReadBookConfig.letterSpacing = letterSpacing
            ReadBookConfig.lineHeightPercent = lineHeightPercent ?: (lineSpacingExtra * 10)
        }
        if ((entire || section == AppearanceReset.LAYOUT) && includeTypography != false) {
            fullJustify?.let { ReadBookConfig.textFullJustify = it }
            ReadBookConfig.paragraphSpacing = paragraphSpacing
            ReadBookConfig.paragraphIndent = resolvedParagraphIndent
            ReadBookConfig.paddingTop = paddingTop
            ReadBookConfig.paddingBottom = paddingBottom
            ReadBookConfig.paddingLeft = paddingLeft
            ReadBookConfig.paddingRight = paddingRight
            ReadBookConfig.titleTopSpacing = titleTopSpacing
            ReadBookConfig.titleBottomSpacing = titleBottomSpacing
            ReadBookConfig.titleSize = titleSize + textSize - ReadBookConfig.textSize
            ReadBookConfig.titleMode = titleMode
            pageInfo?.apply()
            ReadTipConfig.headerMode = headerMode
            ReadBookConfig.headerPaddingTop = headerPaddingTop
            ReadBookConfig.headerPaddingBottom = headerPaddingBottom
            ReadBookConfig.headerPaddingLeft = headerPaddingLeft
            ReadBookConfig.headerPaddingRight = headerPaddingRight
            ReadBookConfig.showHeaderLine = showHeaderLine
            ReadTipConfig.footerMode = footerMode
            ReadBookConfig.footerPaddingTop = footerPaddingTop
            ReadBookConfig.footerPaddingBottom = footerPaddingBottom
            ReadBookConfig.footerPaddingLeft = footerPaddingLeft
            ReadBookConfig.footerPaddingRight = footerPaddingRight
            ReadBookConfig.showFooterLine = showFooterLine
        }
        if ((entire || section == AppearanceReset.TURN) && includeTurning != false) {
            ReadBookConfig.pageAnim = pageAnim
            if (entire) {
                ReadBook.book?.setPageAnim(null)
                ReadBook.saveRead()
            }
            ReadBookConfig.animationSpeed = pageAnimationSpeed
        }
        ReadBookConfig.save()
    }

    companion object {
        fun captureCurrent(name: String): ReadMenuThemeSuite {
            val bgType = ReadBookConfig.durConfig.curBgType()
            val bgValue = ReadBookConfig.durConfig.curBgStr()
            val backgroundColor = if (bgType == 0) {
                runCatching { Color.parseColor(bgValue) }
                    .getOrDefault(ReadBookConfig.bgMeanColor)
            } else {
                ReadBookConfig.bgMeanColor.takeIf { it != 0 } ?: Color.TRANSPARENT
            }
            return ReadMenuThemeSuite(
                name = name,
                backgroundColor = backgroundColor,
                textColor = ReadBookConfig.durConfig.curTextColor(),
                textAccent = ReadBookConfig.durConfig.curTextAccentColor(),
                scrollWithPaper = ReadBookConfig.durConfig.curReadScrollFollowBackground(),
                darkStatusIcons = ReadBookConfig.durConfig.curStatusIconDark(),
                underlineMode = ReadBookConfig.underlineMode,
                pageInfo = with(ReadTipConfig) {
                    PageInfo(tipHeaderLeft, tipHeaderMiddle, tipHeaderRight,
                        tipFooterLeft, tipFooterMiddle, tipFooterRight, tipColor, tipDividerColor)
                },
                bgType = bgType,
                bgValue = bgValue,
                fullJustify = ReadBookConfig.textFullJustify,
                textSize = ReadBookConfig.textSize,
                textWeight = ReadBookConfig.textWeight,
                textBold = ReadBookConfig.textBold,
                textFont = ReadBookConfig.textFont,
                systemTypeface = ReadBookConfig.systemTypeface,
                letterSpacing = ReadBookConfig.letterSpacing,
                lineSpacingExtra = ReadBookConfig.lineSpacingExtra,
                lineHeightPercent = ReadBookConfig.lineHeightPercent,
                paragraphSpacing = ReadBookConfig.paragraphSpacing,
                paragraphIndent = ReadBookConfig.paragraphIndent,
                paddingTop = ReadBookConfig.paddingTop,
                paddingBottom = ReadBookConfig.paddingBottom,
                paddingLeft = ReadBookConfig.paddingLeft,
                paddingRight = ReadBookConfig.paddingRight,
                titleTopSpacing = ReadBookConfig.titleTopSpacing,
                titleBottomSpacing = ReadBookConfig.titleBottomSpacing,
                titleSize = ReadBookConfig.titleSize,
                titleMode = ReadBookConfig.titleMode,
                headerMode = ReadTipConfig.headerMode,
                headerPaddingTop = ReadBookConfig.headerPaddingTop,
                headerPaddingBottom = ReadBookConfig.headerPaddingBottom,
                headerPaddingLeft = ReadBookConfig.headerPaddingLeft,
                headerPaddingRight = ReadBookConfig.headerPaddingRight,
                showHeaderLine = ReadBookConfig.showHeaderLine,
                footerMode = ReadTipConfig.footerMode,
                footerPaddingTop = ReadBookConfig.footerPaddingTop,
                footerPaddingBottom = ReadBookConfig.footerPaddingBottom,
                footerPaddingLeft = ReadBookConfig.footerPaddingLeft,
                footerPaddingRight = ReadBookConfig.footerPaddingRight,
                showFooterLine = ReadBookConfig.showFooterLine,
                pageAnim = ReadBook.pageAnim(),
                pageAnimationSpeed = ReadBookConfig.animationSpeed,
                bgBrightness = ReadBookConfig.bgBrightness,
                bgSaturation = ReadBookConfig.bgSaturation,
                bgAlpha = ReadBookConfig.bgAlpha,
                paperInkStrength = ReadBookConfig.paperInkStrength
            )
        }

        fun fromPreset(name: String, preset: ReadMenuThemePreset): ReadMenuThemeSuite {
            return ReadMenuThemeSuite(
                name = name,
                backgroundColor = preset.backgroundColor,
                textColor = preset.textColor,
                bgType = preset.bgType,
                bgValue = preset.bgValue,
                fullJustify = true,
                pageInfo = PageInfo(ReadTipConfig.time, ReadTipConfig.none, ReadTipConfig.battery,
                    ReadTipConfig.chapterTitle, ReadTipConfig.none, ReadTipConfig.totalProgress, 0, -1),
                underlineMode = 0,
                textSize = preset.textSize,
                textWeight = preset.textWeight,
                textBold = preset.textBold,
                textFont = preset.textFont,
                systemTypeface = preset.systemTypeface,
                letterSpacing = preset.letterSpacing,
                lineSpacingExtra = preset.lineSpacingExtra,
                lineHeightPercent = preset.lineHeightPercent,
                paragraphSpacing = preset.paragraphSpacing,
                paragraphIndent = preset.paragraphIndent,
                paddingTop = preset.paddingTop,
                paddingBottom = preset.paddingBottom,
                paddingLeft = preset.paddingLeft,
                paddingRight = preset.paddingRight,
                titleTopSpacing = preset.titleTopSpacing,
                titleBottomSpacing = preset.titleBottomSpacing,
                titleSize = preset.titleSize,
                titleMode = preset.titleMode,
                headerMode = preset.headerMode,
                headerPaddingTop = preset.headerPaddingTop,
                headerPaddingBottom = preset.headerPaddingBottom,
                headerPaddingLeft = preset.headerPaddingLeft,
                headerPaddingRight = preset.headerPaddingRight,
                showHeaderLine = preset.showHeaderLine,
                footerMode = preset.footerMode,
                footerPaddingTop = preset.footerPaddingTop,
                footerPaddingBottom = preset.footerPaddingBottom,
                footerPaddingLeft = preset.footerPaddingLeft,
                footerPaddingRight = preset.footerPaddingRight,
                showFooterLine = preset.showFooterLine,
                pageAnim = preset.pageAnim,
                pageAnimationSpeed = preset.pageAnimationSpeed,
                bgBrightness = preset.bgBrightness,
                bgSaturation = preset.bgSaturation,
                bgAlpha = preset.bgAlpha,
                paperInkStrength = preset.paperInkStrength
            )
        }
    }
}

object ReadMenuThemeSuiteStore {
    private const val PREF_KEY = "readMenuThemeSuites"

    fun load(context: Context): List<ReadMenuThemeSuite> {
        val raw = context.getPrefString(PREF_KEY).orEmpty()
        if (raw.isBlank()) {
            return emptyList()
        }
        return decode(raw)
    }

    internal fun decode(raw: String): List<ReadMenuThemeSuite> {
        val records = runCatching { JsonParser.parseString(raw).asJsonArray }.getOrNull() ?: return emptyList()
        return records.mapNotNull { record ->
            runCatching {
                val obj = record.asJsonObject
                require(obj["name"]?.asString?.isNotBlank() == true)
                require(obj["bgValue"]?.asString?.isNotBlank() == true)
                GSON.fromJson(obj, ReadMenuThemeSuite::class.java).also {
                    require(it.textSize in 5..70 && it.textWeight in 0..100 && it.bgType in 0..2)
                }
            }.getOrNull()
        }
    }

    fun save(context: Context, suite: ReadMenuThemeSuite) {
        // Retain the previous payload when upgrading from an incompatible serialized format.
        val previous = context.getPrefString(PREF_KEY).orEmpty()
        if (previous.isNotBlank() && context.getPrefString("${PREF_KEY}Backup").isNullOrBlank()) {
            context.putPrefString("${PREF_KEY}Backup", previous)
        }
        val suites = if (previous.isBlank()) emptyList() else decode(previous)
        val updatedSuites = if (suites.any { it.createdAt == suite.createdAt }) {
            suites.map {
                if (it.createdAt == suite.createdAt) suite else it
            }
        } else {
            suites + suite
        }
        context.putPrefString(PREF_KEY, GSON.toJson(updatedSuites))
    }

    fun rename(context: Context, suite: ReadMenuThemeSuite, name: String): ReadMenuThemeSuite? {
        var renamed: ReadMenuThemeSuite? = null
        val suites = load(context).map {
            if (it.createdAt == suite.createdAt) {
                it.copy(name = name).also { newSuite -> renamed = newSuite }
            } else {
                it
            }
        }
        context.putPrefString(PREF_KEY, GSON.toJson(suites))
        return renamed
    }

    fun delete(context: Context, suite: ReadMenuThemeSuite) {
        val suites = load(context).filterNot { it.createdAt == suite.createdAt }
        context.putPrefString(PREF_KEY, GSON.toJson(suites))
    }
}
