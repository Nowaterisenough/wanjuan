package io.wanjuan.app.ui.book.read.config

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import io.wanjuan.app.lib.theme.bottomBackground
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.lib.theme.UiCorner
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
            get() = if (AppConfig.isNightTheme && !AppConfig.isEInkMode) 0xff80b6ff.toInt() else accentColor
    }

    fun resolve(context: Context, baseColor: Int = context.bottomBackground): Palette {
        val dark = AppConfig.isNightTheme
        if (AppConfig.isEInkMode) {
            return Palette(-1, -1, 0xffeeeeee.toInt(), 0xff666666.toInt(),
                0xff000000.toInt(), 0xff333333.toInt(), 0xff000000.toInt(), 0xff000000.toInt())
        }
        return Palette(
            surface = if (dark) 0xff282f35.toInt() else 0xfff8faf8.toInt(),
            panel = if (dark) 0xff333c43.toInt() else 0xffedf1ee.toInt(),
            panelStrong = if (dark) 0xff263e60.toInt() else 0xffe5efff.toInt(),
            stroke = if (dark) 0xff414a50.toInt() else 0xffdce1dd.toInt(),
            textColor = if (dark) 0xffe0e5e5.toInt() else 0xff303934.toInt(),
            secondaryTextColor = if (dark) 0xffa0abb0.toInt() else 0xff77817e.toInt(),
            primaryColor = 0xff006eff.toInt(),
            accentColor = 0xff006eff.toInt()
        )
    }

    /** Neutral text-reader surfaces. Comic controls keep the shared palette. */
    fun textReader(context: Context): Palette {
        if (AppConfig.isEInkMode) return resolve(context)
        return if (AppConfig.isNightTheme) Palette(
            0xff25282e.toInt(), 0xff30343b.toInt(), 0xff293e58.toInt(),
            0xff3b414b.toInt(), 0xffe6e8ed.toInt(), 0xffb0b7c2.toInt(),
            0xff3786ee.toInt(), 0xff93bdff.toInt()
        ) else Palette(
            Color.WHITE, 0xfff2f3f5.toInt(), 0xffeaf2ff.toInt(),
            0xffe2e6ed.toInt(), 0xff202226.toInt(), 0xff666e7a.toInt(),
            0xff296ee7.toInt(), 0xff1e64d9.toInt()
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

    fun blockDrawable(fillColor: Int, strokeColor: Int, radiusDp: Float = ReaderUiStyle.RADIUS_CONTROL.toFloat()): GradientDrawable {
        return GradientDrawable().apply {
            cornerRadius = UiCorner.scaledDp(radiusDp)
            setColor(fillColor)
            setStroke(1.dpToPx(), strokeColor)
        }
    }
}
