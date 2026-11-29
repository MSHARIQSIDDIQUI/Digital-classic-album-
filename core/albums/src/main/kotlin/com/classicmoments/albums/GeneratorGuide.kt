package com.classicmoments.albums

data class GeneratorOption(val name: String, val capability: String, val access: String, val url: String)

/** Curated capability guidance, checked against official provider pages on 2026-11-04. */
object GeneratorGuide {
    fun required(sourceVideo: Boolean, outputVideo: Boolean, referenceVideo: Boolean): String =
        (if (sourceVideo) "Video-to-video editing" else if (outputVideo) "Image-to-video creation" else "Image editing") +
            (if (referenceVideo) " with video-reference support" else "")
    fun options(video: Boolean): List<GeneratorOption> {
        val gemini = GeneratorOption("Gemini", "Edit uploaded images. Use its image creation/editing mode.",
            "Free access may be available with limits; account, age and region restrictions apply.", "https://gemini.google.com/")
        val vids = GeneratorOption("Google Vids", "Try video creation in its browser editor. Check whether the selected mode accepts your source and reference files.",
            "Google advertises a free video allowance for eligible accounts. Limits vary; a desktop browser may be needed.", "https://vids.google.com/")
        val firefly = GeneratorOption("Adobe Firefly", "Image editing and image-to-video tools. Video-reference and existing-clip features depend on the selected tool/model.",
            "Limited free image access; premium video features may require credits or a paid plan.", "https://firefly.adobe.com/")
        val runway = GeneratorOption("Runway", "Image-to-video creation; Edit Studio/Aleph can transform existing video. Verify reference input support for the chosen model.",
            "Advanced video editing requires a paid plan; check any trial allowance before generating.", "https://runway.com/")
        return if (video) listOf(vids, firefly, runway) else listOf(gemini, firefly)
    }
}
