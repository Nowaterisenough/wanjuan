package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.Color
import android.net.Uri
import io.wanjuan.app.ui.font.ReaderFontLibrary
import io.wanjuan.app.utils.GSON
import io.wanjuan.app.utils.externalFiles
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** A theme carries its own local resources, never another device's paths. */
internal object ReaderThemeArchive {
    private const val MANIFEST = "theme.json"
    private const val LIMIT = 32L * 1024 * 1024
    private const val PAPER = "background"
    private val fonts = setOf("font.ttf", "font.otf")

    fun export(context: Context, theme: ReadMenuThemeSuite): File {
        val dir = File(context.cacheDir, "reader-themes").apply { mkdirs() }
        dir.listFiles()?.filter { System.currentTimeMillis() - it.lastModified() > 86400000L }?.forEach(File::delete)
        val archive = File.createTempFile("theme-", ".zip", dir)
        try {
            ZipOutputStream(archive.outputStream().buffered()).use { zip ->
                fun pack(name: String, file: File) {
                    require(file.isFile) { "主题资源不可用，请重新选择" }
                    zip.putNextEntry(ZipEntry(name))
                    file.inputStream().use { copy(it, zip, LIMIT) }
                    zip.closeEntry()
                }
                val font = theme.textFont.orEmpty().takeIf { theme.includeTypography != false && it.isNotBlank() }
                val entry = font?.let {
                    val file = File(it)
                    val name = "font." + file.extension.lowercase()
                    require(name in fonts && file.canonicalFile.parentFile == File(context.externalFiles, "font").canonicalFile) {
                        "请先将字体导入字体库"
                    }
                    pack(name, file)
                    name
                }.orEmpty()
                val background = when {
                    theme.includeBackground == false -> "#F8F4E9"
                    theme.bgType == 2 -> {
                        val file = File(theme.bgValue)
                        val images = File(context.externalFiles, "bg").canonicalFile
                        val image = if (file.isAbsolute) file else File(images, theme.bgValue)
                        require(image.canonicalFile.parentFile == images) { "请重新选择背景图片" }
                        pack(PAPER, image)
                        PAPER
                    }
                    else -> theme.bgValue
                }
                val portable = theme.copy(textFont = entry, bgValue = background,
                    bgType = if (theme.includeBackground == false) 0 else theme.bgType)
                zip.putNextEntry(ZipEntry(MANIFEST))
                zip.write(GSON.toJson(portable).toByteArray())
                zip.closeEntry()
            }
            return archive
        } catch (error: Exception) {
            archive.delete()
            throw error
        }
    }

    fun import(context: Context, uri: Uri): ReadMenuThemeSuite {
        val dir = File(context.cacheDir, "theme-import-" + System.nanoTime()).apply { mkdirs() }
        try {
            val manifest = File(dir, MANIFEST)
            requireNotNull(context.contentResolver.openInputStream(uri)).buffered().use { input ->
                input.mark(2)
                val zipFormat = input.read() == 80 && input.read() == 75
                input.reset()
                if (zipFormat) ZipInputStream(input).use { zip ->
                    while (true) {
                        val name = zip.nextEntry?.name ?: break
                        require(name == MANIFEST || name == PAPER || name in fonts) { "请选择阅读主题包" }
                        val out = File(dir, name)
                        require(!out.exists())
                        out.outputStream().use { copy(zip, it, if (name == MANIFEST) 65536 else LIMIT) }
                    }
                } else manifest.outputStream().use { copy(input, it, 65536) }
            }
            require(manifest.exists()) { "缺少主题配置" }
            val theme = requireNotNull(ReadMenuThemeSuiteStore.decode("[" + manifest.readText() + "]").singleOrNull()) {
                "主题格式无效"
            }
            require(theme.name.length <= 40 && theme.letterSpacing in 0f..10f &&
                theme.lineSpacingExtra in 0..100 && (theme.lineHeightPercent ?: 100) in 0..1000 &&
                theme.pageAnim in 0..6 && theme.bgAlpha in 0..100 &&
                listOf(theme.paddingTop, theme.paddingBottom, theme.paddingLeft, theme.paddingRight,
                    theme.headerPaddingTop, theme.headerPaddingBottom, theme.headerPaddingLeft, theme.headerPaddingRight,
                    theme.footerPaddingTop, theme.footerPaddingBottom, theme.footerPaddingLeft, theme.footerPaddingRight,
                    theme.titleTopSpacing, theme.titleBottomSpacing, theme.paragraphSpacing).all { it in 0..200 }) {
                "主题参数超出范围"
            }
            val font = theme.textFont.orEmpty().takeIf { theme.includeTypography != false }.orEmpty()
            if (font.isNotBlank()) require(font in fonts && File(dir, font).isFile) { "缺少字体，请使用完整主题包" }
            val paper = if (theme.includeBackground == false) "#F8F4E9" else when (theme.bgType) {
                0 -> theme.bgValue.also { Color.parseColor(it) }
                1 -> theme.bgValue.also { require(it in context.assets.list("bg").orEmpty()) { "内置背景不可用" } }
                else -> {
                    val image = File(dir, PAPER)
                    require(image.isFile) { "缺少背景图片，请使用完整主题包" }
                    ReaderBackgroundLibrary.import(context, Uri.fromFile(image)).name
                }
            }
            val path = if (font.isBlank()) "" else ReaderFontLibrary.import(context, Uri.fromFile(File(dir, font))).path
            return theme.copy(createdAt = System.currentTimeMillis(), textFont = path, bgValue = paper,
                bgType = if (theme.includeBackground == false) 0 else theme.bgType)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun copy(input: InputStream, output: OutputStream, limit: Long) {
        val buffer = ByteArray(32768)
        var total = 0L
        while (true) {
            val size = input.read(buffer)
            if (size < 0) break
            total += size
            require(total <= limit) { "主题资源过大" }
            output.write(buffer, 0, size)
        }
    }
}
