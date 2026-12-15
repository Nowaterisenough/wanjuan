package io.wanjuan.app.ui.book.manga

import org.junit.Assert.assertEquals
import org.junit.Test

class TestMangaAutoMode {
    @Test fun snapIsRestoredOnlyIfTheReadersLayoutAllowsIt() {
        for (mode in MangaAutoMode.entries) {
            for (horizontal in listOf(true, false)) {
                for (snapDisabled in listOf(true, false)) {
                    for (animationDisabled in listOf(true, false)) {
                        val expected = horizontal && mode != MangaAutoMode.SCROLL &&
                            !snapDisabled && !animationDisabled
                        assertEquals(expected, mode.usePageSnap(horizontal, snapDisabled, animationDisabled))
                    }
                }
            }
        }
    }
}
