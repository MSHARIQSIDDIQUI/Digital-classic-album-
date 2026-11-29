package com.classicmoments.albums

import org.junit.Test
import org.junit.Assert.*
import java.util.concurrent.CancellationException

class AutoHealTest {
    private val target=BeautyPoint.at(.5f,.5f)
    @Test fun findsSeparateMatchingPatchAndProducesSourcePreservingRepair() {
        val input=IntArray(256*256) { 0xffa07864.toInt() }
        for(y in 125..130) for(x in 125..130) input[y*256+x]=0xff402020.toInt()
        val old=input.copyOf();val sample=AutoHeal.find(input,256,256,target,.025f)
        assertNotNull(sample);assertNotEquals(target,sample)
        val stroke=BeautyStroke(BeautyTool.BLEMISH,listOf(target),.025f,1f,sample=sample)
        val output=BeautyRetouch.render(input,256,256,BeautyEdits(listOf(stroke)))
        assertTrue(((output[128*256+128] ushr 16) and 255)>140)
        assertEquals(input[0],output[0]);assertArrayEquals(old,input)
        assertEquals(sample,AutoHeal.find(input,256,256,target,.025f))
    }
    @Test fun refusesTransparentTinyEdgeAndStrongContrastTargets() {
        assertNull(AutoHeal.find(IntArray(256*256),256,256,target,.02f))
        assertNull(AutoHeal.find(IntArray(16*16) { -1 },16,16,target,.02f))
        assertNull(AutoHeal.find(IntArray(256*256) { -1 },256,256,BeautyPoint(0,0),.02f))
        val edge=IntArray(256*256) { if(it%256<128) 0xff101010.toInt() else 0xfff0f0f0.toInt() }
        assertNull(AutoHeal.find(edge,256,256,target,.03f))
    }
    @Test fun refusesPatchesWithDifferentColourOrCentralDefects() {
        val input=IntArray(256*256) { 0xff102060.toInt() }
        // Only the target's ring has the desired tone: distant patches cannot be accepted.
        for(y in 116..140) for(x in 116..140) input[y*256+x]=0xffc09070.toInt()
        assertNull(AutoHeal.find(input,256,256,target,.025f))
    }
    @Test fun searchIsCancellableAndRejectsInvalidBounds() {
        val input=IntArray(256*256) { 0xffa07864.toInt() };val old=input.copyOf()
        assertThrows(CancellationException::class.java) { AutoHeal.find(input,256,256,target,.02f) { throw CancellationException() } }
        assertArrayEquals(old,input)
        assertThrows(IllegalArgumentException::class.java) { AutoHeal.find(input,256,256,target,Float.NaN) }
    }
}
