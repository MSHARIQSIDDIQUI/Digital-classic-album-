package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class CutoutMotionTest {
    @Test fun smoothZoomUsesPlacementAndClampsProgress() {
        val placement = CutoutPlacement(.25f, -.5f, .8f)
        val animation = CutoutAnimation(3)
        assertEquals(CutoutPose(.25f, -.5f, .8f), animation.pose(placement, -1f))
        assertEquals(.88f, animation.pose(placement, 2f).scale, .00001f)
        assertEquals(.84f, animation.pose(placement, .5f).scale, .00001f)
    }
    @Test fun floatAndSwayReturnToStartAndKeepAnchorsBounded() {
        val placement = CutoutPlacement(.98f, -.98f)
        for (motion in listOf(CutoutMotion.FLOAT, CutoutMotion.SWAY)) {
            val animation = CutoutAnimation(8, motion)
            for (step in 0..100) {
                val pose = animation.pose(placement, step / 100f)
                assertTrue(pose.x in -1f..1f && pose.y in -1f..1f)
                assertTrue(pose.rotation in -3f..3f)
            }
            assertEquals(placement.x, animation.pose(placement, 1f).x, .00001f)
            assertEquals(placement.y, animation.pose(placement, 1f).y, .00001f)
        }
        assertEquals(3f, CutoutAnimation(5, CutoutMotion.SWAY).pose(CutoutPlacement(), .25f).rotation, .00001f)
        assertEquals(-.08f, CutoutAnimation(5, CutoutMotion.FLOAT).pose(CutoutPlacement(), .5f).y, .00001f)
    }
    @Test fun invalidOrNonFiniteInputsAndBackgroundPathsAreRejected() {
        val invalid = listOf<() -> Unit>(
            { CutoutPlacement(Float.NaN) }, { CutoutPlacement(scale = 0f) },
            { CutoutBackdrop(zoom = Float.POSITIVE_INFINITY) }, { CutoutBackdrop(y = 2f) },
            { CutoutAnimation(30) }, { CutoutAnimation().pose(CutoutPlacement(), Float.NaN) },
            { PhotoCutout("draft.png", backgroundImageFileName = "../photo.jpg") },
            { PhotoCutout("draft.png", backgroundImageFileName = "photo.png") })
        invalid.forEach { action -> try { action(); fail("Invalid scene accepted") } catch (_: IllegalArgumentException) { } }
    }
}
