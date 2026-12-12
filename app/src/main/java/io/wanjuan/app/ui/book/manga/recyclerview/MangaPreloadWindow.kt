package io.wanjuan.app.ui.book.manga.recyclerview

/** Keep slow downloads from earlier scroll positions out of the current page's request queue. */
internal class MangaPreloadWindow(private val onExit: (Any) -> Unit = {}) {
    private var items: List<Any>? = null
    private var positions = emptySet<Int>()
    private var lastEdge = -1
    private var lastCount = 0
    private var lastForward = true

    fun clear() {
        items?.let { previous -> positions.forEach { onExit(previous[it]) } }
        items = null
        positions = emptySet()
        lastEdge = -1
    }

    fun entering(items: List<Any>, first: Int, last: Int, count: Int, forward: Boolean): List<Any> {
        if (this.items !== items) {
            clear()
            this.items = items
        }
        if (count <= 0 || first < 0 || last < first || items.isEmpty()) {
            clear()
            return emptyList()
        }
        val edge = if (forward) last else first
        if (edge == lastEdge && count == lastCount && forward == lastForward) return emptyList()
        lastEdge = edge
        lastCount = count
        lastForward = forward
        val next = if (forward) {
            (last + 1)..minOf(last.toLong() + count, items.lastIndex.toLong()).toInt()
        } else {
            (maxOf(0L, first.toLong() - count).toInt() until first).reversed()
        }.filter { it in items.indices }.toSet()
        positions.forEach { if (it !in next) onExit(items[it]) }
        val entering = next.filter { it !in positions }.map(items::get)
        positions = next
        return entering
    }
}
