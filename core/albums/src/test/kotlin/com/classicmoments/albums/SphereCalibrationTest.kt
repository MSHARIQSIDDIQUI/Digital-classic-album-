package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SphereCalibrationTest {
    private val north=floatArrayOf(1f,0f,0f,0f,0f,-1f,0f,1f,0f)
    private val healthy=CalibrationResources(true,80,0,512L*1024*1024,128L*1024*1024,false)
    @Test fun backCameraAxisPointsNorthEastAndUpWithCorrectSigns() {
        val front=SphereCalibration.pose(north,1,0)
        assertEquals(0f,front.heading,.001f);assertEquals(0f,front.pitch,.001f);assertEquals(0f,front.roll,.001f)
        val east=SphereCalibration.pose(floatArrayOf(0f,0f,-1f,-1f,0f,0f,0f,1f,0f),2,0)
        assertEquals(90f,east.heading,.001f)
        val p=PI/6;val up=SphereCalibration.pose(floatArrayOf(1f,0f,0f,0f,-sin(p).toFloat(),-cos(p).toFloat(),0f,cos(p).toFloat(),-sin(p).toFloat()),3,0)
        assertEquals(30f,up.pitch,.001f);assertEquals(0f,up.roll,.001f)
    }
    @Test fun displayAxesKeepTheUprightSceneLevelForAllFourRotations() {
        for(turn in 0..3) {
            val r=turn*PI/2;val pose=SphereCalibration.pose(floatArrayOf(cos(r).toFloat(),sin(r).toFloat(),0f,0f,0f,-1f,-sin(r).toFloat(),cos(r).toFloat(),0f),1,turn)
            assertEquals(0f,pose.heading,.001f);assertEquals(0f,pose.pitch,.001f);assertEquals(0f,pose.roll,.001f)
        }
    }
    @Test fun resourcesFailClosedAndPauseOnEveryRelevantLimit() {
        assertNotNull(CalibrationResources().refusal());assertNull(healthy.refusal())
        listOf(healthy.copy(foreground=false),healthy.copy(battery=19),healthy.copy(battery=-1),healthy.copy(thermalStatus=2),healthy.copy(thermalStatus=-1),
            healthy.copy(freeBytes=100),healthy.copy(heapHeadroom=100),healthy.copy(systemLowMemory=true)).forEach { assertNotNull(it.refusal()) }
    }
    @Test fun captureRequiresFreshStableLevelAlignedPoseAndReference() {
        val pose=CalibrationPose(1_000_000_000,0f,0f,0f)
        assertNull(SphereCalibration.captureRefusal(pose,0f,0,500_000_000,1_100_000_000))
        assertNotNull(SphereCalibration.captureRefusal(pose,null,0,500_000_000,1_100_000_000))
        assertNotNull(SphereCalibration.captureRefusal(pose,Float.NaN,0,500_000_000,1_100_000_000))
        assertNotNull(SphereCalibration.captureRefusal(pose,0f,0,499_000_000,1_100_000_000))
        assertNotNull(SphereCalibration.captureRefusal(pose,0f,0,500_000_000,1_200_000_001))
        assertNotNull(SphereCalibration.captureRefusal(pose,0f,0,500_000_000,999_000_000))
        assertNotNull(SphereCalibration.captureRefusal(pose.copy(roll=6f),0f,0,500_000_000,1_100_000_000))
        assertNull(SphereCalibration.captureRefusal(pose.copy(heading=-20f),0f,1,500_000_000,1_100_000_000))
        assertNull(SphereCalibration.captureRefusal(pose.copy(heading=20f),0f,2,500_000_000,1_100_000_000))
    }
    @Test fun stabilityRejectsSlowDriftAndNonMonotonicSamples() {
        val buffer=CalibrationPoseBuffer();buffer.add(CalibrationPose(0,0f,0f,0f));buffer.add(CalibrationPose(500_000_000,.5f,0f,0f))
        assertEquals(500_000_000,buffer.stableNanos)
        buffer.add(CalibrationPose(600_000_000,.8f,0f,0f));assertEquals(0,buffer.stableNanos)
        buffer.add(CalibrationPose(100_000_000,0f,0f,0f));assertEquals(600_000_000,buffer.latest!!.timeNanos)
        repeat(200) { buffer.add(CalibrationPose(700_000_000+it*1_000_000L,.8f,0f,0f)) }
        assertNull(buffer.nearest(0))
    }
    @Test fun exposureMatchingRejectsWrongTimeBaseAndStaleSamples() {
        val buffer=CalibrationPoseBuffer();val sample=CalibrationPose(1_000_000_000,0f,0f,0f);buffer.add(sample)
        assertEquals(sample,buffer.nearest(1_150_000_000));assertNull(buffer.nearest(1_150_000_001))
        assertNull(buffer.nearest(Long.MIN_VALUE));assertNull(buffer.nearest(2_000_000_000))
    }
    @Test fun previewBudgetExpiresAndBackwardsClockFailsClosed() {
        assertFalse(SphereCalibration.previewExpired(1,120_000_000_000))
        assertTrue(SphereCalibration.previewExpired(1,120_000_000_001))
        assertTrue(SphereCalibration.previewExpired(10,9))
    }
    @Test fun invalidSensorMatricesAndPosesAreRejected() {
        listOf<()->Unit>({ SphereCalibration.pose(FloatArray(8),0,0) },{ SphereCalibration.pose(FloatArray(9),0,0) },
            { SphereCalibration.pose(north,0,4) },{ CalibrationPose(-1,0f,0f,0f) },{ CalibrationPose(0,Float.NaN,0f,0f) },
            { SphereCalibration.pose(floatArrayOf(1f,0f,0f,0f,1f,0f,0f,0f,1f),0,5) }).forEach { assertThrows(IllegalArgumentException::class.java) { it() } }
    }
}
