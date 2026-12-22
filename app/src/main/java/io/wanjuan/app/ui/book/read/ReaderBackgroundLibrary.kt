package io.wanjuan.app.ui.book.read

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import io.wanjuan.app.utils.externalFiles
import io.wanjuan.app.utils.getPrefString
import io.wanjuan.app.utils.getPrefStringSet
import io.wanjuan.app.utils.putPrefString
import io.wanjuan.app.utils.putPrefStringSet
import java.io.File
import java.security.DigestInputStream
import java.security.MessageDigest

/** User backgrounds are durable assets. Books and saved themes store their relative names. */
internal object ReaderBackgroundLibrary {
    private const val HIDDEN = "hiddenReaderBackgrounds"

    fun label(context: Context, name: String) = context.getPrefString("readerPaper:$name")

    fun rename(context: Context, name: String, label: String) =
        context.putPrefString("readerPaper:$name", label.trim().takeIf { it.isNotEmpty() })

    fun hidden(context: Context) = context.getPrefStringSet(HIDDEN).orEmpty()

    fun hide(context: Context, name: String) =
        context.putPrefStringSet(HIDDEN, (hidden(context) + name).toMutableSet())

    fun restore(context: Context) = context.putPrefStringSet(HIDDEN, mutableSetOf())

    fun files(context: Context): List<File> = File(context.externalFiles, "bg").listFiles().orEmpty()
        .filter { it.isFile && it.extension.lowercase() in setOf("jpg", "jpeg", "png", "webp", "gif", "bmp", "heic", "avif") }
        .sortedByDescending { it.lastModified() }

    fun import(context: Context, uri: Uri): File {
        val directory = File(context.externalFiles, "bg").apply { mkdirs() }
        val temp = File.createTempFile("import-", ".tmp", directory)
        try {
            val hash = MessageDigest.getInstance("SHA-256")
            val input = requireNotNull(context.contentResolver.openInputStream(uri)) { "无法读取图片" }
            DigestInputStream(input, hash).use { stream ->
                temp.outputStream().use { stream.copyTo(it) }
            }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(temp.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0) { "图片格式不受支持" }
            val extension = when (bounds.outMimeType) {
                "image/jpeg" -> "jpg"
                "image/png" -> if (uri.lastPathSegment?.endsWith(".9.png", true) == true) "9.png" else "png"
                "image/webp" -> "webp"
                "image/gif" -> "gif"
                "image/bmp" -> "bmp"
                "image/heif", "image/heic" -> "heic"
                "image/avif" -> "avif"
                else -> error("图片格式不受支持")
            }
            val name = hash.digest().joinToString("") { "%02x".format(it) }
            val file = File(directory, "$name.$extension")
            check(file.isFile || temp.renameTo(file)) { "保存背景失败" }
            context.putPrefStringSet(HIDDEN, (hidden(context) - file.name).toMutableSet())
            return file
        } finally {
            temp.delete()
        }
    }
}
