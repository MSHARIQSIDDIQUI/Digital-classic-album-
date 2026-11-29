package com.classicmoments.albums

import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.CancellationException

class BeautyRetouchTest {
    private val centre = BeautyPoint.at(.5f,.5f)
    private fun stroke(tool: BeautyTool = BeautyTool.UNDER_EYE) = BeautyStroke(tool,listOf(centre),.08f,1f)
    private fun red(pixel: Int) = (pixel ushr 16) and 255
    @Test fun noEditsAndZeroToneKeepExactPixelsAndNeverMutateInput() {
        val input = IntArray(128*128) { 0x80605040.toInt() }; val old = input.copyOf()
        assertArrayEquals(input,BeautyRetouch.render(input,128,128,BeautyEdits()))
        val result = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(stroke(BeautyTool.TONE).copy(lightness=0f))))
        assertArrayEquals(input,result); assertArrayEquals(old,input); assertNotSame(input,result)
    }
    @Test fun underEyeLightensOnlyPaintedAreaWithSoftEdgesAndPreservesAlpha() {
        val input = IntArray(128*128) { 0x80646464.toInt() }
        val output = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(stroke())))
        assertTrue(red(output[64*128+64]) in 125..129)
        assertTrue(red(output[64*128+72]) in 101..124)
        assertEquals(input[0],output[0]); assertEquals(input[64*128+80],output[64*128+80])
        assertEquals(128,output[64*128+64] ushr 24); assertTrue(input.all { red(it)==100 })
    }
    @Test fun oneStrokeDoesNotAccumulateLighteningWhereItsBrushOverlaps() {
        val input = IntArray(128*128) { 0xff646464.toInt() }
        val once = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(stroke())))
        val duplicate = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(stroke().copy(points=List(10) { centre }))))
        assertArrayEquals(once,duplicate)
    }
    @Test fun toneCanLightenDarkenAndWarmOnlySelectedSkin() {
        val input = IntArray(128*128) { 0xff646464.toInt() }
        fun render(light: Float,warm: Float=0f) = BeautyRetouch.render(input,128,128,
            BeautyEdits(listOf(stroke(BeautyTool.TONE).copy(lightness=light,warmth=warm))))
        val light = render(.3f); val dark = render(-.3f); val warm = render(0f,.3f)
        assertTrue(red(light[64*128+64]) > 140); assertEquals(70,red(dark[64*128+64]))
        val pixel = warm[64*128+64]; assertTrue(red(pixel) > (pixel and 255)); assertEquals(100,(pixel ushr 8) and 255)
        assertEquals(input[0],light[0]); assertEquals(input[0],dark[0]); assertEquals(input[0],warm[0])
    }
    @Test fun sampledBlemishRepairUsesNeighbourTextureAndLeavesSourceAndOutsideAlone() {
        val input = IntArray(128*128) { i -> val c = 140+i%3; 0xff000000.toInt() or (c shl 16) or (100 shl 8) or 80 }
        for(y in 61..66) for(x in 61..66) input[y*128+x]=0xff302020.toInt()
        val old = input.copyOf()
        val heal = BeautyStroke(BeautyTool.BLEMISH,listOf(centre),.06f,1f,sample=BeautyPoint.at(.25f,.5f))
        val output = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(heal)))
        assertTrue(red(output[64*128+64]) > 130); assertNotEquals(output[64*128+63],output[64*128+64])
        assertEquals(input[0],output[0]); assertEquals(input[64*128+80],output[64*128+80]); assertArrayEquals(old,input)
    }
    @Test fun longBrushPathHasContinuousCoverageAndMappingRejectsLetterboxTaps() {
        val input = IntArray(128*128) { 0xff646464.toInt() }
        val path = stroke().copy(points=listOf(BeautyPoint.at(.2f,.5f),BeautyPoint.at(.8f,.5f)),radius=.02f)
        val result = BeautyRetouch.render(input,128,128,BeautyEdits(listOf(path)))
        for(x in 27..100) assertTrue("Gap at $x",red(result[64*128+x]) > 110)
        val view = BeautyViewport(200,100,200f,200f)
        assertNull(view.point(100f,20f)); assertEquals(centre,view.point(100f,100f))
        val zoomed = BeautyViewport(200,100,200f,200f,4f,.25f,.75f)
        assertEquals(BeautyPoint.at(.25f,.75f),zoomed.point(100f,100f))
        assertNull(zoomed.point(-1f,100f)); assertNull(zoomed.point(100f,201f))
        assertEquals(centre,BeautyViewport(800,400,200f,200f).point(100f,100f))
    }
    @Test fun cancellationAndInvalidModelsFailWithoutChangingInput() {
        val input = IntArray(128*128) { 0xff646464.toInt() }; val old = input.copyOf()
        assertThrows(CancellationException::class.java) { BeautyRetouch.render(input,128,128,BeautyEdits(listOf(stroke()))) { throw CancellationException() } }
        assertArrayEquals(old,input)
        listOf<() -> Unit>({ BeautyPoint(-1,0) },{ stroke().copy(radius=Float.NaN) },{ stroke().copy(strength=2f) },
            { stroke().copy(points=emptyList()) },{ stroke().copy(points=List(33) { centre }) },
            { BeautyStroke(BeautyTool.BLEMISH,listOf(centre)) },{ BeautyEdits(List(41) { stroke() }) },
            { BeautyRetouch.render(input,2049,128,BeautyEdits()) }).forEach { assertThrows(IllegalArgumentException::class.java) { it() } }
    }
    @Test fun boundedRetouchesParticipateInEditorUndoRedoAndReset() {
        var beauty = BeautyEdits(); repeat(40) { beauty=beauty.append(stroke()) }; assertEquals(beauty,beauty.append(stroke()))
        val edits = PhotoEdits(quarterTurns=1,crop=PhotoCrop.SQUARE,beauty=beauty)
        val history = PhotoEditHistory().record(edits).record(PhotoEdits())
        assertEquals(edits,history.undo().current); assertEquals(PhotoEdits(),history.undo().redo().current)
    }
}
