package com.classicmoments.albums

enum class CutoutBackground(val label: String, val argb: Int?) {
    TRANSPARENT("Transparent", null), WHITE("White", -1), BLACK("Black", -16777216), IVORY("Ivory", 0xFFFFF8EF.toInt())
}

/** Only a private staged PNG name can enter the save path, never a caller-provided filesystem path. */
data class PhotoCutout(val fileName: String, val background: CutoutBackground = CutoutBackground.TRANSPARENT,
    val backgroundImageFileName: String? = null, val placement: CutoutPlacement = CutoutPlacement(),
    val backdrop: CutoutBackdrop = CutoutBackdrop()) {
    init {
        require(fileName.length <= 80 && fileName.matches(Regex("[a-zA-Z0-9_-]+\\.png"))) { "Invalid cutout filename" }
        require(backgroundImageFileName == null || (backgroundImageFileName.length <= 80 &&
            backgroundImageFileName.matches(Regex("[a-zA-Z0-9_-]+\\.jpg")))) { "Invalid background filename" }
    }
}
