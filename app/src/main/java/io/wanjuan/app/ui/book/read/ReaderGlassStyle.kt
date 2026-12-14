package io.wanjuan.app.ui.book.read

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.IdRes
import androidx.core.view.doOnLayout
import androidx.core.view.updateLayoutParams
import com.qmdeve.liquidglass.widget.LiquidGlassView
import io.wanjuan.app.R
import io.wanjuan.app.help.config.AppConfig
import io.wanjuan.app.utils.ColorUtils
import io.wanjuan.app.utils.activity
import io.wanjuan.app.utils.dpToPx
import kotlin.math.roundToInt

internal object ReaderGlassStyle {

    fun glassLevel(): Float {
        return (AppConfig.frostedGlassLevel / 100f).coerceIn(0.45f, 1f)
    }

    fun shell(baseColor: Int, glassLevel: Float, cornerRadius: Float): GradientDrawable {
        val surfaceColor = glassSurfaceColor(baseColor)
        val topAlpha = (0.24f + glassLevel * 0.18f).coerceIn(0f, 0.46f)
        val centerAlpha = (0.20f + glassLevel * 0.16f).coerceIn(0f, 0.40f)
        val bottomAlpha = (0.17f + glassLevel * 0.13f).coerceIn(0f, 0.34f)
        val strokeAlpha = (0.28f + glassLevel * 0.16f).coerceIn(0f, 0.48f)
        return GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(
                ColorUtils.withAlpha(surfaceColor, topAlpha),
                ColorUtils.withAlpha(surfaceColor, centerAlpha),
                ColorUtils.withAlpha(surfaceColor, bottomAlpha)
            )
        ).apply {
            this.cornerRadius = cornerRadius
            setStroke(1.dpToPx(), ColorUtils.withAlpha(surfaceColor, strokeAlpha))
        }
    }

    fun fallbackShell(baseColor: Int, glassLevel: Float, cornerRadius: Float): GradientDrawable {
        val surfaceColor = glassSurfaceColor(baseColor)
        val alpha = (0.14f + glassLevel * 0.10f).coerceIn(0f, 0.26f)
        val strokeAlpha = (0.28f + glassLevel * 0.16f).coerceIn(0f, 0.48f)
        return GradientDrawable().apply {
            this.cornerRadius = cornerRadius
            setColor(ColorUtils.withAlpha(surfaceColor, alpha))
            setStroke(1.dpToPx(), ColorUtils.withAlpha(surfaceColor, strokeAlpha))
        }
    }

    fun configureLiquidGlass(
        liquidGlassView: LiquidGlassView,
        target: ViewGroup,
        cornerRadius: Float,
        bindTarget: Boolean,
        glassLevel: Float = glassLevel()
    ): Boolean {
        if (!target.isLaidOut || !liquidGlassView.isLaidOut) {
            return false
        }
        if (bindTarget) {
            liquidGlassView.bind(target)
        }
        liquidGlassView.setCornerRadius(cornerRadius)
        liquidGlassView.setRefractionHeight((12f + glassLevel * 10f).dpToPx())
        liquidGlassView.setRefractionOffset((36f + glassLevel * 18f).dpToPx())
        liquidGlassView.setBlurRadius((3f + glassLevel * 5f).dpToPx())
        liquidGlassView.setDispersion((0.18f + glassLevel * 0.16f).coerceAtMost(0.42f))
        liquidGlassView.setTintAlpha(tintAlpha(glassLevel))
        tintColor().let { tintColor ->
            liquidGlassView.setTintColorRed(tintColor[0])
            liquidGlassView.setTintColorGreen(tintColor[1])
            liquidGlassView.setTintColorBlue(tintColor[2])
        }
        liquidGlassView.setDraggableEnabled(false)
        liquidGlassView.setElasticEnabled(false)
        liquidGlassView.setTouchEffectEnabled(false)
        liquidGlassView.isClickable = false
        liquidGlassView.isFocusable = false
        liquidGlassView.invalidate()
        return true
    }

    private fun glassSurfaceColor(baseColor: Int): Int {
        return if (ColorUtils.isColorLight(baseColor)) {
            ColorUtils.blendColors(baseColor, Color.BLACK, 0.84f)
        } else {
            ColorUtils.blendColors(baseColor, Color.BLACK, 0.44f)
        }
    }

    private fun tintAlpha(glassLevel: Float): Float {
        return 0.28f + glassLevel * 0.18f
    }

    private fun tintColor(): FloatArray {
        return floatArrayOf(0.02f, 0.028f, 0.04f)
    }
}

/** Bind once per layer. The editor is inflated on demand, so its view may not be laid out yet. */
internal class ReaderGlassLayer(
    private val menu: ViewGroup,
    private val glass: LiquidGlassView,
    @IdRes private val contentId: Int = R.id.read_content_container
) {
    private var boundTarget: ViewGroup? = null
    private var radius = 0f
    private val setup = Runnable { bindWhenReady() }

    fun configureToolbar(title: View, shell: View, overlay: View, baseColor: Int, opacity: Float = 1f) {
        val level = ReaderGlassStyle.glassLevel()
        glass.visibility = View.VISIBLE
        overlay.visibility = View.VISIBLE
        glass.alpha = opacity
        overlay.alpha = opacity
        shell.background = ReaderGlassStyle.fallbackShell(baseColor, level, 0f).apply {
            alpha = (opacity * 255).roundToInt()
        }
        overlay.background = ReaderGlassStyle.shell(baseColor, level, 0f)
        title.doOnLayout {
            val height = title.height
            if (height <= 0 || glass.visibility != View.VISIBLE) return@doOnLayout
            for (layer in listOf(glass, overlay)) {
                if (layer.layoutParams.height != height) {
                    layer.updateLayoutParams<FrameLayout.LayoutParams> { this.height = height }
                }
            }
            configure(0f)
        }
    }

    fun configure(cornerRadius: Float) {
        radius = cornerRadius
        glass.removeCallbacks(setup)
        bindWhenReady()
    }

    private fun bindWhenReady() {
        if (!glass.isAttachedToWindow || glass.visibility != View.VISIBLE) return
        val target = menu.activity?.findViewById<ViewGroup>(contentId)
            ?: menu.parent as? ViewGroup ?: return
        if (ReaderGlassStyle.configureLiquidGlass(glass, target, radius, boundTarget !== target)) {
            boundTarget = target
        } else if (glass.isShown) {
            glass.postOnAnimation(setup)
        }
    }
}
