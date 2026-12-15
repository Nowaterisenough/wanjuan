package io.wanjuan.app.ui.book.manga

import io.wanjuan.app.R

internal enum class MangaAutoMode(val label: Int) {
    OFF(R.string.manga_off_mode),
    PAGE(R.string.manga_tap_mode),
    SCROLL(R.string.manga_continuous_mode);

    fun usePageSnap(horizontal: Boolean, snapDisabled: Boolean, animationDisabled: Boolean) =
        horizontal && this != SCROLL && !snapDisabled && !animationDisabled
}
