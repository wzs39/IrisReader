package com.iris.reader.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class AccentTheme {
    SEA_SALT_BLUE,
    SODA_MINT,
    TARO_NEBULA,
    PEACH_POP,
}

@Serializable
enum class ReaderCanvasTheme {
    OAT_MILK,
    SEA_SALT_MIST,
    RICE_PAPER,
    PARCHMENT,
    BEAN_GREEN,
    INK_NIGHT,
    OLED_BLACK,
}

@Serializable
enum class ShelfViewMode {
    GRID,
    LIST,
}

@Serializable
enum class PageTurnMode {
    SLIDE,
    SMOOTH_SCROLL,
    NONE_EINK,
}

@Serializable
enum class ScreenOrientationLock {
    SYSTEM,
    PORTRAIT,
    LANDSCAPE,
}

@Serializable
enum class ComicReadingMode {
    WEBTOON,
    RTL,
    LTR,
}

@Serializable
enum class ComicCanvasBackground(val hexColor: Long) {
    PURE_BLACK(0xFF000000L),
    CHARCOAL(0xFF141414L),
    LIGHT_GRAY(0xFFEAECEFL),
}
