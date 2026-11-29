package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test

class PanoramaViewTest {
    private fun uv(view: PanoramaView,u: Float,v: Float) {
        val actual=view.uv();assertEquals(u,actual.first,.0001f);assertEquals(v,actual.second,.0001f)
    }
    @Test fun centreDirectionsWrapAcrossTheSeamAndLookUpCorrectly() {
        uv(PanoramaView(),.5f,.5f);uv(PanoramaView(90f),.75f,.5f);uv(PanoramaView(-90f),.25f,.5f)
        uv(PanoramaView(-180f),0f,.5f);uv(PanoramaView(0f,45f),.5f,.25f)
        uv(PanoramaView(0f,-45f),.5f,.75f)
    }
    @Test fun dragFollowsTheFingerAndInvalidInputsDoNotMove() {
        val view=PanoramaView().drag(100f,50f,1000)
        assertEquals(-7.5f,view.yaw,.001f);assertEquals(3.75f,view.pitch,.001f)
        assertEquals(PanoramaView(),PanoramaView().drag(Float.NaN,0f,100))
        assertEquals(PanoramaView(),PanoramaView().drag(10f,0f,0))
        assertEquals(PanoramaView(),PanoramaView().zoom(Float.NaN));assertEquals(PanoramaView(),PanoramaView().zoom(0f))
    }
    @Test fun zoomPitchAndHugeGesturesStayInSupportedBounds() {
        assertEquals(35f,PanoramaView().zoom(Float.MAX_VALUE).fieldOfView,0f)
        assertEquals(100f,PanoramaView().zoom(.001f).fieldOfView,0f)
        val view=PanoramaView().look(Float.MAX_VALUE,Float.MAX_VALUE)
        assertTrue(view.yaw>=-180 && view.yaw<180);assertEquals(85f,view.pitch,0f)
        assertEquals(-85f,view.look(0f,-Float.MAX_VALUE).pitch,0f)
        assertEquals(-170f,PanoramaView(170f).look(20f,0f).yaw,0f)
    }
    @Test fun projectionIsPerspectiveAndAspectAwareRatherThanAFlatPan() {
        val view=PanoramaView(fieldOfView=90f)
        assertEquals(.625f,view.uv(1f,0f).first,.0001f)
        assertTrue(view.uv(1f,0f,2f).first>view.uv(1f,0f).first)
        assertEquals(.25f,view.uv(0f,1f).second,.0001f)
        assertTrue(PanoramaView(fieldOfView=35f).uv(1f,0f).first<view.uv(1f,0f).first)
    }
    @Test fun formatGateAcceptsFullSphereShapeAndRejectsOrdinaryPartialAndTinyImages() {
        assertTrue(PanoramaView.supports(4096,2048));assertTrue(PanoramaView.supports(2047,1024))
        assertFalse(PanoramaView.supports(4000,3000));assertFalse(PanoramaView.supports(8000,1000))
        assertFalse(PanoramaView.supports(20,10));assertFalse(PanoramaView.supports(0,0))
        // Shape is only a format gate; explicit user confirmation remains necessary.
    }
    @Test fun invalidCameraParametersAreRejected() {
        listOf<()->Unit>({ PanoramaView(Float.NaN) },{ PanoramaView(180f) },{ PanoramaView(pitch=86f) },
            { PanoramaView(fieldOfView=0f) },{ PanoramaView().uv(aspect=0f) }).forEach {
            assertThrows(IllegalArgumentException::class.java) { it() }
        }
    }
}
