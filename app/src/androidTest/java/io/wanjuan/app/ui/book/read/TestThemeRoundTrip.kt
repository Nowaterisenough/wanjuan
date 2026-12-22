package io.wanjuan.app.ui.book.read

import android.content.ContextWrapper
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Test
import org.junit.Assert.*

class TestThemeRoundTrip {
    @Test fun transferIncludesFontPaperAndPageInfo() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val root = File(app.cacheDir, "archive-" + System.nanoTime()).apply { mkdirs() }
        val ctx = object:ContextWrapper(app) {
            override fun getExternalFilesDir(type:String?)=root
            override fun getSharedPreferences(name:String, mode:Int)=app.getSharedPreferences(root.name, mode)
        }
        try {
            val font = File(root, "font/sample.ttf").apply { parentFile!!.mkdirs() }
            File("/system/fonts").listFiles()!!.first { it.extension == "ttf" }.copyTo(font)
            val paper = File(root, "bg/sample.jpg").apply { parentFile!!.mkdirs() }
            app.assets.open("bg/山水画.jpg").use { from -> paper.outputStream().use { from.copyTo(it) } }
            val pageInfo = ReadMenuThemeSuite.PageInfo(2,3,4,0,1,5,0x123456,-1)
            val original = ReadMenuThemeSuite.fromPreset("试读",ReadMenuThemePreset.defaultPresets().single()).copy(
                textFont=font.path, bgType=2, bgValue=paper.path, pageInfo=pageInfo, underlineMode=2, lineHeightPercent=185)
            val file=ReaderThemeArchive.export(ctx,original)
            val copy=ReaderThemeArchive.import(ctx,Uri.fromFile(file))
            assertEquals(pageInfo,copy.pageInfo)
            assertEquals(2,copy.underlineMode)
            assertEquals(185,copy.lineHeightPercent)
            assertArrayEquals(font.readBytes(),File(copy.textFont!!).readBytes())
            assertArrayEquals(paper.readBytes(),File(root,"bg/"+copy.bgValue).readBytes())
            repeat(13) { i -> ReadMenuThemeSuiteStore.save(ctx,copy.copy(name="样式"+i, createdAt=i.toLong())) }
            assertEquals(13,ReadMenuThemeSuiteStore.load(ctx).size)
            file.delete()
        }finally{
            root.deleteRecursively()
            app.deleteSharedPreferences(root.name)
        }
    }
}
