package io.wanjuan.app.utils

import io.wanjuan.app.help.config.AppConfig

// 匹配待“输入的章节”字符串
private val regexEpisode = Regex("\\d+(-\\d+)?(,\\d+(-\\d+)?)*")

/**
 * 是否启用自定义导出
 *
 * @author Discut
 */
fun enableCustomExport(): Boolean {
    return AppConfig.enableCustomExport && AppConfig.exportType == 1
}

/**
 * 验证 输入的范围 是否正确
 *
 * @since 1.0.0
 * @author Discut
 * @param text 输入的范围 字符串
 * @return 是否正确
 */
fun verificationField(text: String): Boolean {
    return text.matches(regexEpisode) && text.split(',').all { part ->
        val first = part.substringBefore('-').toIntOrNull() ?: return@all false
        val last = part.substringAfter('-').toIntOrNull() ?: return@all false
        first > 0 && first <= last
    }
}