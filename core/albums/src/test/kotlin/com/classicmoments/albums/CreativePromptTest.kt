package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class CreativePromptTest {
    @Test fun photoReferencePromptKeepsEverySubjectAndSeparatesIdentityFromStyle() {
        val prompt = CreativePrompt(details = "Soft watercolor and spring light", subjects = "both horses").build(false, false)
        assertTrue(prompt.contains("File 1: my ORIGINAL PHOTO"))
        assertTrue(prompt.contains("File 2: my REFERENCE IMAGE"))
        assertTrue(prompt.contains("Create one finished image"))
        assertTrue(prompt.contains("both horses")); assertTrue(prompt.contains("Keep ALL original"))
        assertTrue(prompt.contains("Soft watercolor")); assertFalse(prompt.contains("C:"))
    }
    @Test fun everySourceReferenceCombinationSupportsVideoOutputWithRequestedDurationAndFraming() {
        for (source in listOf(false, true)) for (reference in listOf(false, true)) {
            val text = CreativePrompt(CreativeGoal.MOTION, true, 8, CreativeFormat.PORTRAIT).build(source, reference)
            assertTrue(text.contains("8-second video")); assertTrue(text.contains("Portrait 9:16"))
            assertTrue(text.contains(if (source) "ORIGINAL VIDEO" else "ORIGINAL PHOTO"))
            assertTrue(text.contains(if (reference) "REFERENCE VIDEO" else "REFERENCE IMAGE"))
            assertTrue(text.contains("temporal consistency"))
        }
        assertTrue(CreativePrompt().build(false, true).contains("REFERENCE VIDEO"))
    }
    @Test fun unsupportedDraftsAndPathsAreRejected() {
        val invalid = listOf<() -> Unit>({ CreativePrompt(seconds = 30) }, { CreativePrompt(details = "x".repeat(401)) },
            { CreativePrompt(subjects = "x".repeat(121)) }, { CreativePrompt(goal = CreativeGoal.MOTION) },
            { CreativePrompt().build(true, false) }, { CreativeReference("../private.jpg", "image/jpeg") },
            { CreativeReference("reference.jpg", "text/plain") })
        invalid.forEach { try { it(); fail("Invalid creative draft accepted") } catch (_: IllegalArgumentException) { } }
    }
    @Test fun descriptionAndLinkModeNeverClaimsThePostWasAnalyzed() {
        val text = CreativePrompt(details = "Warm light and a slow camera orbit", referenceLink = "https://example.com/post")
            .build(false, false, hasReferenceFile = false)
        assertTrue(text.contains("https://example.com/post")); assertTrue(text.contains("No second file is attached"))
        assertTrue(text.contains("has not been opened or analyzed")); assertTrue(text.contains("If access fails"))
        assertFalse(CreativePrompt.validReferenceLink("javascript:alert(1)"))
        assertFalse(CreativePrompt.validReferenceLink("https://user:password@example.com/post"))
        try { CreativePrompt(referenceLink = "https://example.com/post").build(false, false, false); fail("A link alone must not be treated as understood") }
        catch (_: IllegalArgumentException) { }
    }
}
