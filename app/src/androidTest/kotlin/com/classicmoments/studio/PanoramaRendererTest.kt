package com.classicmoments.studio

import android.graphics.Bitmap
import android.graphics.Color
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import com.classicmoments.albums.PanoramaView
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer

class PanoramaRendererTest {
    @Test fun actualShaderShowsLongitudeDirectionsAndPolesOnANonPowerOfTwoTexture() {
        val display=EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        assertTrue(display != EGL14.EGL_NO_DISPLAY)
        assertTrue(EGL14.eglInitialize(display,IntArray(2),0,IntArray(2),0))
        val configs=arrayOfNulls<EGLConfig>(1);val count=IntArray(1)
        val attributes=intArrayOf(EGL14.EGL_SURFACE_TYPE,EGL14.EGL_PBUFFER_BIT,EGL14.EGL_RENDERABLE_TYPE,EGL14.EGL_OPENGL_ES2_BIT,
            EGL14.EGL_RED_SIZE,8,EGL14.EGL_GREEN_SIZE,8,EGL14.EGL_BLUE_SIZE,8,EGL14.EGL_ALPHA_SIZE,8,EGL14.EGL_NONE)
        assertTrue(EGL14.eglChooseConfig(display,attributes,0,configs,0,1,count,0));assertTrue(count[0]>0)
        val context=EGL14.eglCreateContext(display,configs[0],EGL14.EGL_NO_CONTEXT,intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION,2,EGL14.EGL_NONE),0)
        assertTrue(context != EGL14.EGL_NO_CONTEXT)
        val surface=EGL14.eglCreatePbufferSurface(display,configs[0],intArrayOf(EGL14.EGL_WIDTH,32,EGL14.EGL_HEIGHT,32,EGL14.EGL_NONE),0)
        assertTrue(surface != EGL14.EGL_NO_SURFACE)
        val image=Bitmap.createBitmap(300,150,Bitmap.Config.ARGB_8888)
        val pixels=IntArray(300*150) { i ->
            val x=i%300;val y=i/300
            if(y<30) Color.WHITE else if(y>=120) Color.BLACK else listOf(Color.RED,Color.GREEN,Color.BLUE,Color.YELLOW)[x/75]
        }
        image.setPixels(pixels,0,300,0,0,300,150)
        var error: String?=null;var ready=false
        val renderer=PanoramaRenderer(image,{ ready=true },{ error=it })
        try {
            assertTrue(EGL14.eglMakeCurrent(display,surface,surface,context))
            renderer.onSurfaceCreated(null,null);renderer.onSurfaceChanged(null,32,32)
            assertNull(error);assertTrue(ready)
            fun sample(pose: PanoramaView): Int {
                renderer.view=pose;renderer.onDrawFrame(null);assertNull(error)
                val bytes=ByteBuffer.allocateDirect(4)
                GLES20.glReadPixels(16,16,1,1,GLES20.GL_RGBA,GLES20.GL_UNSIGNED_BYTE,bytes)
                assertEquals(GLES20.GL_NO_ERROR,GLES20.glGetError())
                return Color.rgb(bytes.get(0).toInt() and 255,bytes.get(1).toInt() and 255,bytes.get(2).toInt() and 255)
            }
            assertEquals(Color.BLUE,sample(PanoramaView(45f)))
            assertEquals(Color.GREEN,sample(PanoramaView(-45f)))
            assertEquals(Color.YELLOW,sample(PanoramaView(135f)))
            assertEquals(Color.RED,sample(PanoramaView(-135f)))
            assertEquals(Color.WHITE,sample(PanoramaView(0f,70f)))
            assertEquals(Color.BLACK,sample(PanoramaView(0f,-70f)))
            assertArrayEquals(pixels,IntArray(pixels.size).also { image.getPixels(it,0,300,0,0,300,150) })
        } finally {
            renderer.release();image.recycle()
            EGL14.eglMakeCurrent(display,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_SURFACE,EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display,surface);EGL14.eglDestroyContext(display,context);EGL14.eglTerminate(display)
        }
    }
}
