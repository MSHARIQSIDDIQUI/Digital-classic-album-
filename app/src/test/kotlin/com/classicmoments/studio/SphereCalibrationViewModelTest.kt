package com.classicmoments.studio

import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import org.junit.*
import org.junit.Assert.*
import java.io.IOException
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SphereCalibrationViewModelTest {
    private val dispatcher=StandardTestDispatcher()
    @Before fun setup() { Dispatchers.setMain(dispatcher) }
    @After fun finish() { Dispatchers.resetMain() }
    private val packet=CalibrationJpeg(byteArrayOf(1,2,3,4),0,"{}")
    @Test fun captureLocksDuplicatesAndRetakesKeepOtherSlots() = runTest(dispatcher) {
        val store=Fake();val model=SphereCalibrationViewModel(store);advanceUntilIdle()
        val first=model.beginCapture()!!;assertNull(model.beginCapture());model.received(first,0,packet);advanceUntilIdle()
        val second=model.beginCapture()!!;model.received(second,1,packet);advanceUntilIdle()
        val old=model.state.value.session!!.frames.first { it.slot==1 }
        val third=model.beginCapture()!!;model.received(third,0,packet);advanceUntilIdle()
        assertEquals(2,model.state.value.session!!.frames.size);assertEquals(old,model.state.value.session!!.frames.first { it.slot==1 })
    }
    @Test fun cancelledPendingCaptureIgnoresLateImageWithoutSaving() = runTest(dispatcher) {
        val store=Fake();val model=SphereCalibrationViewModel(store);advanceUntilIdle()
        val token=model.beginCapture()!!;model.cancelWaiting();model.received(token,0,packet);advanceUntilIdle()
        assertEquals(0,store.saves);assertFalse(model.state.value.busy);assertTrue(model.state.value.session!!.frames.isEmpty())
    }
    @Test fun failedSaveRetainsPriorSessionAndCanRetry() = runTest(dispatcher) {
        val store=Fake();val model=SphereCalibrationViewModel(store);advanceUntilIdle();store.fail=true
        val old=model.state.value.session
        model.received(model.beginCapture()!!,0,packet);advanceUntilIdle()
        assertEquals(old,model.state.value.session);assertNotNull(model.state.value.message)
        store.fail=false;model.received(model.beginCapture()!!,0,packet);advanceUntilIdle();assertEquals(1,model.state.value.session!!.frames.size)
    }
    @Test fun exportCancellationAndDiscardFailureKeepSavedShots() = runTest(dispatcher) {
        val store=Fake();val model=SphereCalibrationViewModel(store);advanceUntilIdle()
        model.received(model.beginCapture()!!,0,packet);advanceUntilIdle();val old=model.state.value.session
        model.export { awaitCancellation() };runCurrent();assertTrue(model.state.value.busy)
        model.cancelExport();advanceUntilIdle();assertEquals(old,model.state.value.session);assertFalse(model.state.value.busy)
        store.fail=true;model.discard();advanceUntilIdle();assertEquals(old,model.state.value.session)
    }
    private class Fake: CalibrationStore {
        var data=CalibrationSet("fake");var fail=false;var saves=0
        override suspend fun load()=data
        override suspend fun save(set: CalibrationSet,slot: Int,packet: CalibrationJpeg): CalibrationSet {
            saves++;if(fail) throw IOException()
            return set.copy(frames=set.frames.filterNot { it.slot==slot }+CalibrationFrame(slot,"file-$saves.jpg",4,"hash","{}")).also { data=it }
        }
        override suspend fun clear(): CalibrationSet { if(fail) throw IOException();return CalibrationSet("new").also { data=it } }
        override suspend fun export(set: CalibrationSet,output: OutputStream) = Unit
    }
}
