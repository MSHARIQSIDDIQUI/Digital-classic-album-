package com.classicmoments.studio

import android.content.Context
import android.graphics.Bitmap
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.ViewConfiguration
import com.classicmoments.albums.PanoramaView

internal class PanoramaSurfaceView(context: Context,bitmap: Bitmap,
    private val onView: (PanoramaView)->Unit,private val onTap: ()->Unit,onReady: ()->Unit,onError: (String)->Unit): GLSurfaceView(context) {
    private var released=false
    private var current=PanoramaView();private var x=0f;private var y=0f;private var dragging=false;private var multiple=false;private var moved=false
    private val slop=ViewConfiguration.get(context).scaledTouchSlop
    private var downX=0f;private var downY=0f
    private val renderer=PanoramaRenderer(bitmap,{ post { if(!released) onReady() } },{ message -> post { if(!released) onError(message) } })
    private val scale=ScaleGestureDetector(context,object: ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean { change(current.zoom(detector.scaleFactor));return true }
    })
    init {
        setEGLContextClientVersion(2);preserveEGLContextOnPause=true
        setRenderer(renderer);renderMode=RENDERMODE_WHEN_DIRTY
        contentDescription="360 panorama. Drag to look around; pinch to zoom. Direction and zoom buttons are available in 360 controls."
        isClickable=true
    }
    fun setView(value: PanoramaView) { current=value;renderer.view=value;if(!released) requestRender() }
    private fun change(value: PanoramaView) { setView(value);onView(value) }
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if(released) return false
        scale.onTouchEvent(event)
        when(event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { x=event.x;y=event.y;downX=x;downY=y;dragging=true;multiple=false;moved=false;parent?.requestDisallowInterceptTouchEvent(true) }
            MotionEvent.ACTION_POINTER_DOWN -> { multiple=true;dragging=false }
            MotionEvent.ACTION_MOVE -> if(dragging && !multiple && !scale.isInProgress) {
                if(kotlin.math.abs(event.x-downX)>slop || kotlin.math.abs(event.y-downY)>slop) moved=true
                if(moved) change(current.drag(event.x-x,event.y-y,height))
                x=event.x;y=event.y
            }
            MotionEvent.ACTION_POINTER_UP -> dragging=false
            MotionEvent.ACTION_UP -> {
                if(!multiple && !moved && event.eventTime-event.downTime < ViewConfiguration.getLongPressTimeout()) performClick()
                dragging=false;parent?.requestDisallowInterceptTouchEvent(false)
            }
            MotionEvent.ACTION_CANCEL -> { dragging=false;parent?.requestDisallowInterceptTouchEvent(false) }
        }
        return true
    }
    override fun performClick(): Boolean { super.performClick();onTap();return true }
    fun close() {
        if(released) return
        released=true;queueEvent { renderer.release() };onPause()
    }
}
