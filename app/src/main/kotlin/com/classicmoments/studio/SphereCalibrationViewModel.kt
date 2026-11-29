package com.classicmoments.studio

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class CalibrationOperation { NONE,LOAD,CAPTURE,SAVE,EXPORT,CLEAR }
internal data class CalibrationState(val session: CalibrationSet?=null,val operation: CalibrationOperation=CalibrationOperation.NONE,val message: String?=null) {
    val busy get()=operation!=CalibrationOperation.NONE
}
internal class SphereCalibrationViewModel(private val store: CalibrationStore): ViewModel() {
    private val mutable=MutableStateFlow(CalibrationState(operation=CalibrationOperation.LOAD));val state=mutable.asStateFlow()
    private var ticket=0L;private var exportJob: Job?=null
    init { reload() }
    fun reload() {
        if(mutable.value.operation !in listOf(CalibrationOperation.LOAD,CalibrationOperation.NONE)) return
        mutable.value=mutable.value.copy(operation=CalibrationOperation.LOAD,message=null)
        viewModelScope.launch {
            try { mutable.value=CalibrationState(store.load()) }
            catch(_: Exception) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Session could not be loaded. Existing shots are kept; retry or explicitly discard this calibration session.") }
        }
    }
    fun beginCapture(): Long? {
        if(mutable.value.busy || mutable.value.session==null) return null
        mutable.value=mutable.value.copy(operation=CalibrationOperation.CAPTURE,message=null);return ++ticket
    }
    fun failed(token: Long,message: String) {
        if(token!=ticket || mutable.value.operation!=CalibrationOperation.CAPTURE) return
        ticket++;mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message=message)
    }
    fun cancelWaiting() { if(mutable.value.operation==CalibrationOperation.CAPTURE) failed(ticket,"Capture interrupted. Previously saved shots remain available.") }
    fun received(token: Long,slot: Int,packet: CalibrationJpeg) {
        if(token!=ticket || mutable.value.operation!=CalibrationOperation.CAPTURE) return
        val set=mutable.value.session ?: return
        mutable.value=mutable.value.copy(operation=CalibrationOperation.SAVE)
        viewModelScope.launch {
            try { mutable.value=CalibrationState(store.save(set,slot,packet),message="Calibration shot kept on this device. It is not a stitched panorama.") }
            catch(_: OutOfMemoryError) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Not enough memory to save this shot. Previous shots are kept.") }
            catch(_: Exception) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Shot could not be saved. Previous shots are kept; check storage and retry.") }
        }
    }
    fun discard() {
        if(mutable.value.busy) return
        mutable.value=mutable.value.copy(operation=CalibrationOperation.CLEAR)
        viewModelScope.launch {
            try { mutable.value=CalibrationState(store.clear(),message="Calibration session discarded.") }
            catch(_: Exception) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Session could not be fully discarded. Retry loading.") }
        }
    }
    fun export(write: suspend(CalibrationSet)->Unit) {
        val set=mutable.value.session ?: CalibrationSet(java.util.UUID.randomUUID().toString())
        if(mutable.value.busy) return
        mutable.value=mutable.value.copy(operation=CalibrationOperation.EXPORT,message=null)
        exportJob=viewModelScope.launch {
            try { write(set);mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Calibration ZIP exported. Original calibration shots remain on this device.") }
            catch(cancel: CancellationException) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Export cancelled. An incomplete destination may remain; original shots are kept.");throw cancel }
            catch(_: Exception) { mutable.value=mutable.value.copy(operation=CalibrationOperation.NONE,message="Export failed. An incomplete destination may remain; original shots are kept.") }
        }
    }
    fun cancelExport() { exportJob?.cancel() }
}
