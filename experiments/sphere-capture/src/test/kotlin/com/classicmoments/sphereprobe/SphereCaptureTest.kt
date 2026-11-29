package com.classicmoments.sphereprobe

import org.junit.Test
import org.junit.Assert.*
import kotlin.math.abs

class SphereCaptureTest {
    private val ready=SphereFixtures.labReady
    @Test fun capturePlanHasUniqueBoundedTargetsAndCoversThePoles() {
        assertEquals(50,CapturePlan.targets.size)
        assertEquals((0..49).toList(),CapturePlan.targets.map { it.id })
        assertEquals(setOf(-90f,-60f,-20f,20f,60f,90f),CapturePlan.targets.map { it.pose.pitch }.toSet())
        assertTrue(CapturePlan.primitiveWorkingBytes(1024)<24L*1024*1024)
    }
    @Test fun readinessFailsClosedAndRejectsUnsafeOrUnverifiedConditions() {
        assertNotNull(DeviceReadiness().refusal());assertNull(ready.refusal())
        listOf(ready.copy(foreground=false),ready.copy(rotationSensor=false),ready.copy(calibratedCamera=false),
            ready.copy(calibratedSensorAxes=false),ready.copy(batteryPercent=19),ready.copy(batteryPercent=-1),
            ready.copy(freeStorageBytes=1000),ready.copy(memoryHeadroomBytes=1000),ready.copy(heat=Heat.MODERATE),
            ready.copy(heat=Heat.SEVERE),ready.copy(heat=Heat.UNKNOWN)).forEach { assertNotNull(it.refusal()) }
    }
    @Test fun alignmentRequiresStableFreshOrientationAndChecksRollAsWellAsDirection() {
        val pose=CapturePose(0f,0f)
        assertNull(CaptureAlignment.refusal(pose,CapturePose(359f,0f),500,10,ready))
        assertNotNull(CaptureAlignment.refusal(pose,pose,499,10,ready))
        assertNotNull(CaptureAlignment.refusal(pose,pose,500,151,ready))
        assertNotNull(CaptureAlignment.refusal(pose,CapturePose(0f,0f,10f),500,10,ready))
        assertNotNull(CaptureAlignment.refusal(pose,CapturePose(10f,0f),500,10,ready))
    }
    @Test fun retakesReplaceOneRecordAndTotalEncodedBudgetCannotOverflow() {
        var ledger=CaptureLedger();repeat(50) { ledger=ledger.record(CaptureRecord(it,1024)) }
        assertTrue(ledger.complete)
        val replaced=ledger.record(CaptureRecord(0,2048));assertEquals(50,replaced.records.size);assertEquals(2048,replaced.records[0]!!.encodedBytes)
        assertEquals(1024,ledger.records[0]!!.encodedBytes)
        assertThrows(IllegalArgumentException::class.java) { CaptureRecord(0,Long.MAX_VALUE) }
        assertThrows(IllegalArgumentException::class.java) { CaptureLedger().record(CaptureRecord(0,CapturePlan.MAX_SESSION_BYTES)).record(CaptureRecord(1,1)) }
        assertThrows(IllegalArgumentException::class.java) { CaptureRecord(50,1) }
    }
    @Test fun basisIsOrthonormalAtHorizonAndPolesIncludingRoll() {
        for(pose in listOf(CapturePose(0f,0f),CapturePose(90f,70f,45f),CapturePose(180f,90f),CapturePose(0f,-90f))) {
            val basis=pose.basis()
            assertEquals(1f,basis.right.dot(basis.right),.00001f);assertEquals(1f,basis.up.dot(basis.up),.00001f)
            assertEquals(1f,basis.forward.dot(basis.forward),.00001f);assertTrue(abs(basis.right.dot(basis.forward))<.00001f)
            assertTrue(abs(basis.up.dot(basis.forward))<.00001f)
        }
    }
    @Test fun syntheticProjectionCoversTheWholeSphereWithSmallOverlapErrorAndPreservesSources() {
        val first=SphereFixtures.frame(CapturePlan.targets.first());val old=first.pixels.copyOf()
        val result=PoseStitcher.render(128,{ ready }) { if(it.id==0) first else SphereFixtures.frame(it) }
        assertTrue(result.metrics.qualityAccepted);assertTrue(result.metrics.coverage>=.995);assertTrue(result.metrics.overlapPixels>0)
        assertArrayEquals(old,first.pixels)
        val reference=SphereFixtures.reference(128);var error=0L
        for(i in reference.indices) for(c in 0..2) { val shift=16-c*8;error+=abs(((reference[i] ushr shift) and 255)-((result.pixels[i] ushr shift) and 255)) }
        assertTrue(error.toDouble()/(reference.size*3)<3)
    }
    @Test fun mislabelledPosesFailTheQualityGate() {
        val result=PoseStitcher.render(128,{ ready }) { SphereFixtures.frame(it,true) }
        assertFalse(result.metrics.qualityAccepted);assertTrue(result.metrics.overlapRms>12)
    }
    @Test fun cancelledOrMissingCaptureStopsWithoutProducingAFinalPanorama() {
        var opened=0
        assertThrows(CaptureStopped::class.java) { PoseStitcher.render(128,{ ready },{ true }) { opened++;SphereFixtures.frame(it) } }
        assertEquals(0,opened)
        assertThrows(CaptureStopped::class.java) { PoseStitcher.render(128,{ ready }) { if(it.id==3) null else SphereFixtures.frame(it) } }
    }
    @Test fun changingHeatAndElapsedBudgetStopTheWorkerMidRun() {
        var checks=0
        assertThrows(CaptureStopped::class.java) { PoseStitcher.render(128,{ checks++;if(checks>10) ready.copy(heat=Heat.MODERATE) else ready }) { SphereFixtures.frame(it) } }
        var clock=0L
        assertThrows(CaptureStopped::class.java) { PoseStitcher.render(128,{ ready },clock={ clock+=1_000_000_000;clock }) { SphereFixtures.frame(it) } }
    }
    @Test fun invalidDimensionsFovAndMemoryRequestsAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { PoseStitcher.render(2048,{ ready }) { SphereFixtures.frame(it) } }
        assertThrows(IllegalArgumentException::class.java) { CapturePlan.primitiveWorkingBytes(513) }
        assertThrows(IllegalArgumentException::class.java) { ProbeFrame(1,1,intArrayOf(-1),CapturePose(0f,0f),55f,70f) }
        assertThrows(IllegalArgumentException::class.java) { CapturePose(Float.NaN,0f) }
    }
}
