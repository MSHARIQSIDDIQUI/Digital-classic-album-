package com.classicmoments.albums

enum class PhotoTextColor(val label: String, val argb: Long) {
    WHITE("White text", 0xFFFFFFFF), INK("Ink text", 0xFF18283D),
    GOLD("Gold text", 0xFFE0B65C), ROSE("Rose text", 0xFFFF9CAE)
}
enum class PhotoFrame(val label: String, val argb: Long) {
    NONE("No frame", 0), WHITE("White frame", 0xFFFFFFFF),
    INK("Ink frame", 0xFF18283D), GOLD("Gold frame", 0xFFE0B65C)
}
