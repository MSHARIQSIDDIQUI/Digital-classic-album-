package com.classicmoments.albums

enum class CreativeGoal(val label: String, val instruction: String) {
    STYLE("Match the look", "Transfer the reference lighting, palette, texture and visual style while retaining the original composition."),
    SCENE("Change the scene", "Borrow the reference setting and atmosphere, placing the original subjects naturally into that environment."),
    MOTION("Animate the moment", "Create coherent motion inspired by the reference, with smooth camera movement and natural subject movement.")
}
enum class CreativeFormat(val label: String) { ORIGINAL("Original ratio"), PORTRAIT("Portrait 9:16"), LANDSCAPE("Landscape 16:9") }

data class CreativeReference(val fileName: String, val mimeType: String) {
    val isVideo get() = mimeType.startsWith("video/")
    init {
        require(fileName.length <= 80 && fileName.matches(Regex("[a-zA-Z0-9_-]+\\.[a-z0-9]{1,8}")))
        require(mimeType.matches(Regex("(image|video)/[a-zA-Z0-9.+-]+")))
    }
}

/** Text guidance only. No inference or generated-media claim is made by this builder. */
data class CreativePrompt(val goal: CreativeGoal = CreativeGoal.STYLE, val videoResult: Boolean = false,
    val seconds: Int = 5, val format: CreativeFormat = CreativeFormat.ORIGINAL,
    val details: String = "", val subjects: String = "", val referenceLink: String = "") {
    init {
        require(seconds == 5 || seconds == 8)
        require(details.length <= 400 && subjects.length <= 120)
        require(goal != CreativeGoal.MOTION || videoResult)
        require(validReferenceLink(referenceLink))
    }
    companion object {
        fun validReferenceLink(value: String): Boolean {
            if (value.isBlank()) return true
            if (value.length > 2048) return false
            return runCatching { val uri = java.net.URI(value.trim())
                uri.scheme?.lowercase() in listOf("https", "http") && !uri.host.isNullOrBlank() && uri.userInfo == null
            }.getOrDefault(false)
        }
    }
    fun build(sourceIsVideo: Boolean, referenceIsVideo: Boolean, hasReferenceFile: Boolean = true): String {
        require(!hasReferenceFile || referenceLink.isBlank())
        require(hasReferenceFile || details.isNotBlank()) { "Describe the desired effect when no reference file is attached." }
        require(!sourceIsVideo || videoResult) { "A video source requires video output." }
        return buildString {
            appendLine("INPUT ORDER")
            appendLine("File 1: my ORIGINAL ${if (sourceIsVideo) "VIDEO" else "PHOTO"}. This defines the subjects and their identities.")
            if (hasReferenceFile) appendLine("File 2: my REFERENCE ${if (referenceIsVideo) "VIDEO" else "IMAGE"}. This defines the desired look; do not copy its people or animals into file 1.")
            if (hasReferenceFile) appendLine("If either required file is missing, ask me to attach it before generating.")
            else appendLine("My written description below is the reference. No second file is attached.")
            if (referenceLink.isNotBlank()) {
                appendLine("Optional inspiration link: ${referenceLink.trim()}")
                appendLine("This link has not been opened or analyzed by Classic Moments Studio. Use it only if you can access it. If access fails, rely on my description and ask for any missing visual details; do not pretend you viewed the post.")
            }
            appendLine()
            appendLine("TASK")
            appendLine(if (videoResult) "Create a $seconds-second video using these inputs." else "Create one finished image using these inputs.")
            appendLine(goal.instruction)
            if (details.isNotBlank()) appendLine("My direction: ${details.trim()}")
            appendLine()
            appendLine("PRESERVE")
            appendLine("Keep ALL original people, animals and important objects from file 1. Preserve their count, identities, recognizable faces, clothing and anatomy. Do not accidentally omit, merge or duplicate a subject.")
            if (subjects.isNotBlank()) appendLine("Subjects especially important to retain: ${subjects.trim()}")
            appendLine(if (format == CreativeFormat.ORIGINAL) "Keep the original aspect ratio and complete subjects without cropping them."
                else "Requested output: ${format.label}. Reframe or extend the environment to keep complete subjects visible.")
            if (videoResult) {
                appendLine("Maintain subject identity and temporal consistency throughout; avoid flicker, warped anatomy and sudden scene jumps. Use controlled, smooth movement.")
                appendLine("Do not add speech or unrelated audio. Preserve source audio only if appropriate and supported.")
            }
            appendLine("Finish with balanced lighting, clean subject edges and consistent perspective. Do not add captions or logos unless requested.")
            appendLine("If this tool cannot use this input combination, explain which image/video capability is required rather than claim the transformation was completed.")
        }.trim()
    }
}
