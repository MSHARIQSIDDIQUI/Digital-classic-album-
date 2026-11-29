package com.classicmoments.albums

/** Shared row-major RGBA matrix for native preview and saved-photo rendering. */
enum class CameraLook(val label: String) {
    ORIGINAL("Original"), MONO("Mono"), WARM("Warm"), COOL("Cool"), SOFT_FILM("Soft film");
    fun matrix(): FloatArray = when (this) {
        ORIGINAL -> floatArrayOf(1f,0f,0f,0f,0f, 0f,1f,0f,0f,0f, 0f,0f,1f,0f,0f, 0f,0f,0f,1f,0f)
        MONO -> floatArrayOf(.213f,.715f,.072f,0f,0f, .213f,.715f,.072f,0f,0f, .213f,.715f,.072f,0f,0f, 0f,0f,0f,1f,0f)
        WARM -> floatArrayOf(1.08f,0f,0f,0f,3f, 0f,1f,0f,0f,0f, 0f,0f,.90f,0f,0f, 0f,0f,0f,1f,0f)
        COOL -> floatArrayOf(.92f,0f,0f,0f,0f, 0f,1f,0f,0f,0f, 0f,0f,1.08f,0f,3f, 0f,0f,0f,1f,0f)
        SOFT_FILM -> floatArrayOf(.93f,.03f,.01f,0f,8f, .02f,.91f,.02f,0f,7f, .02f,.04f,.84f,0f,9f, 0f,0f,0f,1f,0f)
    }
    fun capturePrefix(): String = "Photo-${name}-"
    companion object {
        /** Filename persists the chosen look with the raw photo through cold start, before rendering. */
        fun fromCaptureName(name: String): CameraLook {
            if (!name.endsWith(".jpg", ignoreCase = true)) return ORIGINAL
            return entries.firstOrNull { name.startsWith(it.capturePrefix()) } ?: ORIGINAL
        }
        fun filteredName(name: String): String {
            require(name.matches(Regex("[a-zA-Z0-9_-]+\\.jpg")))
            return "Filtered-$name"
        }
    }
}
