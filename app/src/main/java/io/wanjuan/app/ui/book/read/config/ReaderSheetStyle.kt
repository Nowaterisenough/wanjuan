package io.wanjuan.app.ui.book.read.config

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.lib.theme.UiCorner
import io.wanjuan.app.lib.theme.WindowStyle
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.utils.dpToPx

object ReaderSheetStyle {

    /** Apply opacity to backgrounds only, keeping controls and labels at full contrast. */
    val menuOpacity: Float
        get() = if (AppConfig.isEInkMode) 1f else AppConfig.readMenuAlpha / 100f

    data class Palette(
        val surface: Int,
        val panel: Int,
        val panelStrong: Int,
        val stroke: Int,
        val textColor: Int,
        val secondaryTextColor: Int,
        val primaryColor: Int,
        val accentColor: Int
    ) {
        val accentTextColor: Int
            get() = accentColor
        val selectedTextColor: Int = WindowStyle.onFill(panelStrong)
    }

    fun resolve(context: Context, baseColor: Int = context.bottomBackground): Palette {
        val dark = AppConfig.isNightTheme
        if (AppConfig.isEInkMode) {
            return Palette(-1, -1, 0xffeeeeee.toInt(), 0xff666666.toInt(),
                0xff000000.toInt(), 0xff333333.toInt(), 0xff000000.toInt(), 0xff000000.toInt())
        }
        val accent = WindowStyle.accent(context)
        return Palette(
            surface = if (dark) 0xff282f35.toInt() else 0xfff8faf8.toInt(),
            panel = if (dark) 0xff333c43.toInt() else 0xffedf1ee.toInt(),
            panelStrong = WindowStyle.selectionFill(context),
            stroke = if (dark) 0xff414a50.toInt() else 0xffdce1dd.toInt(),
            textColor = if (dark) 0xffe0e5e5.toInt() else 0xff303934.toInt(),
            secondaryTextColor = if (dark) 0xffa0abb0.toInt() else 0xff77817e.toInt(),
            primaryColor = accent,
            accentColor = accent
        )
    }

    fun manga(context: Context): Palette {
        val colors = resolve(context)
        if (AppConfig.isEInkMode) return colors
        return colors.copy(
            surface = 0xff16282e.toInt(), stroke = 0x50ffffff,
            textColor = Color.WHITE, secondaryTextColor = 0xffc1cfce.toInt(),
            accentColor = 0xff9eeacd.toInt()
        )
    }

    /** Neutral surfaces for the text reader. */
    fun textReader(context: Context): Palette {
        if (AppConfig.isEInkMode) return resolve(context)
        val dark = ReadBookConfig.readerNight
        val accent = if (dark == AppConfig.isNightTheme) WindowStyle.accent(context)
            else if (dark) 0xff8cdeca.toInt() else 0xff176457.toInt()
        val selected = if (dark) 0xff33584e.toInt() else 0xffdce8e2.toInt()
        return if (dark) Palette(
            0xff25282e.toInt(), 0xff30343b.toInt(), selected,
            0xff3b414b.toInt(), 0xffe6e8ed.toInt(), 0xffb0b7c2.toInt(),
            accent, accent
        ) else Palette(
            0xfffcfaf6.toInt(), 0xfff1f1ee.toInt(), selected,
            0xffe1e3de.toInt(), 0xff1c302b.toInt(), 0xff6b746e.toInt(),
            accent, accent
        )
    }

    fun topSheetDrawable(palette: Palette, radiusDp: Float = ReaderUiStyle.RADIUS_SHEET.toFloat()): GradientDrawable {
        val radius = UiCorner.scaledDp(radiusDp)
        return GradientDrawable().apply {
            cornerRadii = floatArrayOf(
                radius, radius,
                radius, radius,
                0f, 0f,
                0f, 0f
            )
            setColor(palette.surface)
            setStroke(1.dpToPx(), palette.stroke)
        }
    }
}
