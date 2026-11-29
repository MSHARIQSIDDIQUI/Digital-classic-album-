package com.classicmoments.albums

import kotlin.math.roundToInt

enum class PhotoCrop(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null), SQUARE("Square 1:1", 1f), PORTRAIT("Portrait 4:5", 0.8f), LANDSCAPE("Landscape 16:9", 16f / 9f)
}
enum class PhotoFilter(val label: String) { ORIGINAL("Original"), MONO("Mono"), WARM("Warm") }
data class PhotoEdits(val quarterTurns: Int = 0, val crop: PhotoCrop = PhotoCrop.ORIGINAL,
    val brightness: Float = 0f, val contrast: Float = 1f, val saturation: Float = 1f,
    val filter: PhotoFilter = PhotoFilter.ORIGINAL, val cropX: Float = 0.5f, val cropY: Float = 0.5f,
    val overlayText: String = "", val textColor: PhotoTextColor = PhotoTextColor.WHITE,
    val textSize: Float = 0.07f, val textX: Float = 0.5f, val textY: Float = 0.8f,
    val textBacking: Boolean = true, val frame: PhotoFrame = PhotoFrame.NONE, val frameWidth: Float = 0.03f,
    val blurStrength: Float = 0f, val focusEnabled: Boolean = false, val focusX: Float = 0.5f,
    val focusY: Float = 0.5f, val focusRadius: Float = 0.25f, val beauty: BeautyEdits = BeautyEdits()) {
    init {
        require(quarterTurns in 0..3)
        require(brightness in -0.5f..0.5f && contrast in 0.5f..1.5f && saturation in 0f..2f)
        require(cropX in 0f..1f && cropY in 0f..1f)
        require(overlayText.length <= 120 && overlayText.count { it == '\n' } <= 2)
        require(textSize in 0.03f..0.15f && textX in 0f..1f && textY in 0f..1f && frameWidth in 0.01f..0.1f)
        require(blurStrength in 0f..1f && focusX in 0f..1f && focusY in 0f..1f && focusRadius in 0.05f..0.75f)
    }

    /** Positions are normalized over the available crop travel, after rotation. */
    fun cropBounds(imageWidth: Int, imageHeight: Int): PhotoCropBounds {
        require(imageWidth > 0 && imageHeight > 0)
        var width = imageWidth
        var height = imageHeight
        crop.ratio?.let { ratio ->
            if (width.toFloat() / height > ratio) width = (height * ratio).roundToInt().coerceIn(1, width)
            else height = (width / ratio).roundToInt().coerceIn(1, height)
        }
        return PhotoCropBounds(((imageWidth - width) * cropX).roundToInt(),
            ((imageHeight - height) * cropY).roundToInt(), width, height)
    }
}

data class PhotoCropBounds(val left: Int, val top: Int, val width: Int, val height: Int)
