package com.classicmoments.studio

import android.content.Context
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration

internal class CameraPreviewTouch(context: Context, private val controls: CameraInteractions) : View.OnTouchListener {
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f; private var downY = 0f; private var moved = false; private var multiple = false
    private val scale = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean { controls.zoomBy(detector.scaleFactor); return true }
    })
    override fun onTouch(view: View, event: MotionEvent): Boolean {
        scale.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> { downX = event.x; downY = event.y; moved = false; multiple = false }
            MotionEvent.ACTION_POINTER_DOWN -> multiple = true
            MotionEvent.ACTION_MOVE -> if (kotlin.math.abs(event.x - downX) > slop || kotlin.math.abs(event.y - downY) > slop) moved = true
            MotionEvent.ACTION_UP -> if (controls.enabled && !multiple && !moved && event.eventTime - event.downTime < ViewConfiguration.getLongPressTimeout()) {
                view.performClick(); controls.focus(event.x, event.y)
            }
            MotionEvent.ACTION_CANCEL -> { multiple = true; moved = true }
        }
        return controls.enabled
    }
}
