package io.wanjuan.app.ui.book.read.page

import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import com.airbnb.lottie.FontAssetDelegate
import com.airbnb.lottie.ImageAssetDelegate
import com.airbnb.lottie.LottieAnimationView
import com.airbnb.lottie.LottieImageAsset
import io.wanjuan.app.help.config.ReadBookConfig
import io.wanjuan.app.ui.book.read.page.provider.ChapterProvider
import io.wanjuan.app.utils.SvgUtils
import io.wanjuan.app.utils.decodeBase64DataUrlBytes
import java.io.ByteArrayInputStream
import org.json.JSONObject

/** A renderer and its editor share font and embedded image resolution, never playback state. */
internal class TitleAnimationAssets {
    private val lottieImageCache = object : LinkedHashMap<String, android.graphics.Bitmap>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, android.graphics.Bitmap>?): Boolean {
            return size > MAX_LOTTIE_IMAGE_CACHE_SIZE
        }
    }
    private val styledLottieJsonCache = object : LinkedHashMap<String, String>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_STYLED_LOTTIE_CACHE_SIZE
        }
    }

    fun attach(view: LottieAnimationView) {
        view.setFontAssetDelegate(defaultFontAssetDelegate)
        view.setImageAssetDelegate(dataUriImageAssetDelegate)
    }

    fun clear() {
        synchronized(lottieImageCache) {
            lottieImageCache.clear()
        }
        synchronized(styledLottieJsonCache) {
            styledLottieJsonCache.clear()
        }
    }

    fun styledJson(rawJson: String): String {
        val fallbackColor = ReadBookConfig.textColor
        val fallbackHex = String.format("#%06X", 0xFFFFFF and fallbackColor)
        val fallbackFont = "wanjuan_default_font"
        val cacheKey = "${rawJson.hashCode()}:$fallbackHex"
        synchronized(styledLottieJsonCache) {
            styledLottieJsonCache[cacheKey]?.let { return it }
        }
        return runCatching {
            val root = JSONObject(rawJson)
            val layers = root.optJSONArray("layers") ?: return rawJson
            for (i in 0 until layers.length()) {
                val layer = layers.optJSONObject(i) ?: continue
                if (layer.optInt("ty") != 5) continue
                val text = layer.optJSONObject("t") ?: continue
                val d = text.optJSONObject("d") ?: continue
                val kArr = d.optJSONArray("k") ?: continue
                for (j in 0 until kArr.length()) {
                    val keyFrame = kArr.optJSONObject(j) ?: continue
                    val style = keyFrame.optJSONObject("s") ?: continue
                    if (!style.has("f") || style.optString("f").isBlank()) {
                        style.put("f", fallbackFont)
                    }
                    if (!style.has("fc") || style.optJSONArray("fc") == null) {
                        style.put("fc", parseColorArray(fallbackHex))
                    }
                }
            }
            val fonts = root.optJSONObject("fonts") ?: JSONObject().also { root.put("fonts", it) }
            val list = fonts.optJSONArray("list") ?: org.json.JSONArray().also { fonts.put("list", it) }
            var hasFont = false
            for (i in 0 until list.length()) {
                val item = list.optJSONObject(i) ?: continue
                if (item.optString("fName") == fallbackFont) {
                    hasFont = true
                    break
                }
            }
            if (!hasFont) {
                list.put(JSONObject().apply {
                    put("fName", fallbackFont)
                    put("fFamily", fallbackFont)
                    put("fStyle", "Regular")
                    put("ascent", 75)
                })
            }
            root.toString()
        }.getOrDefault(rawJson).also { styledJson ->
            synchronized(styledLottieJsonCache) {
                styledLottieJsonCache[cacheKey] = styledJson
            }
        }
    }

    private fun parseColorArray(hex: String): org.json.JSONArray {
        val color = Color.parseColor(hex)
        return org.json.JSONArray().apply {
            put(Color.red(color) / 255.0)
            put(Color.green(color) / 255.0)
            put(Color.blue(color) / 255.0)
        }
    }

    private val dataUriImageAssetDelegate = ImageAssetDelegate { asset: LottieImageAsset ->
        val source = resolveLottieAssetSource(asset) ?: return@ImageAssetDelegate null
        synchronized(lottieImageCache) {
            lottieImageCache[source]?.let { return@ImageAssetDelegate it }
        }
        val bitmap = loadLottieAssetBitmap(source)
        if (bitmap != null) {
            synchronized(lottieImageCache) {
                lottieImageCache[source] = bitmap
            }
        }
        bitmap
    }

    private fun resolveLottieAssetSource(asset: LottieImageAsset): String? {
        val candidates = arrayListOf<String>()
        asset.fileName?.let { candidates.add(it) }
        if (!asset.dirName.isNullOrBlank() && !asset.fileName.isNullOrBlank()) {
            candidates.add(asset.dirName + asset.fileName)
        }
        return candidates.firstOrNull { candidate ->
            candidate.startsWith("data:image", ignoreCase = true)
        }
    }

    private fun loadLottieAssetBitmap(source: String): android.graphics.Bitmap? {
        return runCatching {
            val bytes = source.decodeBase64DataUrlBytes() ?: return@runCatching null
            decodeBitmapByType(source, bytes)
        }.getOrNull()
    }

    private fun decodeBitmapByType(source: String, bytes: ByteArray): android.graphics.Bitmap? {
        val lower = source.lowercase()
        return if (lower.contains("image/svg+xml") || lower.endsWith(".svg")) {
            SvgUtils.createBitmap(ByteArrayInputStream(bytes), 1200, 1200)
        } else {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
    }

    private val defaultFontAssetDelegate = object : FontAssetDelegate() {
        override fun fetchFont(fontFamily: String): Typeface {
            return ChapterProvider.titlePaint.typeface ?: ChapterProvider.typeface ?: Typeface.DEFAULT
        }
    }

    private companion object {
        const val MAX_STYLED_LOTTIE_CACHE_SIZE = 6
        const val MAX_LOTTIE_IMAGE_CACHE_SIZE = 4
    }
}
