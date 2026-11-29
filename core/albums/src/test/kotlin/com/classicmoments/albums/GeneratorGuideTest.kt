package com.classicmoments.albums
import org.junit.Assert.*
import org.junit.Test
class GeneratorGuideTest {
    @Test fun capabilityRequirementsDistinguishImagesSourceVideoAndVideoReferences() {
        assertEquals("Image editing", GeneratorGuide.required(false, false, false))
        assertEquals("Image-to-video creation", GeneratorGuide.required(false, true, false))
        assertEquals("Video-to-video editing with video-reference support", GeneratorGuide.required(true, true, true))
    }
    @Test fun namedChoicesPrioritizeFreeAccessWithoutPromisingUnlimitedGeneration() {
        assertEquals("Gemini", GeneratorGuide.options(false).first().name)
        assertEquals("Google Vids", GeneratorGuide.options(true).first().name)
        assertFalse(GeneratorGuide.options(true).any { it.name == "Claude" })
        GeneratorGuide.options(true).forEach { assertTrue(it.url.startsWith("https://")); assertTrue(it.access.isNotBlank()) }
    }
}
