package io.wanjuan.app.model

import android.os.Parcelable
import androidx.annotation.Keep
import io.wanjuan.app.data.entities.Book
import kotlinx.parcelize.Parcelize

/** The synchronized chapter and position remain authoritative when another device moves them. */
@Parcelize
@Keep
data class ReadingPosition(
    val chapter: Int, val position: Int, val count: Int,
    val fraction: Double, val finished: Boolean, val estimated: Boolean = false
) : Parcelable

@Parcelize
@Keep
data class MangaAnchor(
    val chapter: Int, val page: Int, val image: String, val offset: Float
) : Parcelable

val Book.savedPosition: ReadingPosition?
    get() = readConfig?.readingPosition?.takeIf {
        it.chapter == durChapterIndex && it.position == durChapterPos && it.count == totalChapterNum
    }

/** A single mapping drives both the displayed percentage and the reverse seek. */
internal class ChapterProgressIndex private constructor(
    val count: Int, private val cumulative: DoubleArray?
) {
    data class Target(val chapter: Int, val fraction: Double)
    val estimated get() = cumulative == null && count > 1

    private fun start(index: Int) = cumulative?.get(index) ?: index.toDouble()

    fun ratio(chapter: Int, fraction: Double): Double {
        if (count == 0) return 0.0
        val index = chapter.coerceIn(0, count - 1)
        return (start(index) + (start(index + 1) - start(index)) * fraction.coerceIn(0.0, 1.0)) / start(count)
    }

    fun locate(fraction: Double): Target {
        if (count == 0) return Target(0, 0.0)
        val at = fraction.coerceIn(0.0, 1.0) * start(count)
        val match = cumulative?.binarySearch(at) ?: at.toInt()
        val index = (if (match < 0) -match - 2 else match).coerceIn(0, count - 1)
        return Target(index, ((at - start(index)) / (start(index + 1) - start(index))).coerceIn(0.0, 1.0))
    }

    companion object {
        private val units = Regex("""^([0-9]+(?:\.[0-9]+)?)\s*([万千wWkK]?)\s*(?:字|words?)?$""")

        fun uniform(count: Int) = ChapterProgressIndex(count.coerceAtLeast(0), null)

        fun fromCounts(lengths: List<String>): ChapterProgressIndex {
            val sums = DoubleArray(lengths.size + 1)
            for ((index, label) in lengths.withIndex()) {
                val parts = units.matchEntire(label.trim().replace(",", "")) ?: return uniform(lengths.size)
                val scale = when (parts.groupValues[2]) {
                    "万", "w", "W" -> 10000
                    "千", "k", "K" -> 1000
                    else -> 1
                }
                val size = (parts.groupValues[1].toDoubleOrNull() ?: 0.0) * scale
                if (size <= 0 || !size.isFinite()) return uniform(lengths.size)
                sums[index + 1] = sums[index] + size
            }
            return ChapterProgressIndex(lengths.size, sums)
        }
    }
}
