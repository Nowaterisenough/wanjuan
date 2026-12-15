package io.wanjuan.app.help.book

import java.util.Locale

object BookTagHelper {

    private val splitter = Regex("[,，;；、|/\\s]+")

    fun parse(raw: String?): List<String> {
        return raw.orEmpty()
            .split(splitter)
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
    }

    fun join(tags: Collection<String>): String? {
        return tags
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinctBy { it.lowercase(Locale.ROOT) }
            .joinToString(",")
            .ifBlank { null }
    }

    fun merge(configured: List<String>, assigned: Iterable<String>, hidden: Set<String> = emptySet()): List<String> {
        val excluded = hidden.mapTo(hashSetOf()) { it.lowercase(Locale.ROOT) }
        return (configured + assigned.sorted()).map { it.trim() }
            .filter { it.isNotEmpty() && it.lowercase(Locale.ROOT) !in excluded }
            .distinctBy { it.lowercase(Locale.ROOT) }
    }

    fun has(raw: String?, tag: String): Boolean {
        return parse(raw).any { it.equals(tag.trim(), ignoreCase = true) }
    }
}
