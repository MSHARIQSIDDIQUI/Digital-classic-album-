package com.classicmoments.studio

import android.graphics.Bitmap
import android.opengl.GLES20 as GL
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import com.classicmoments.albums.PanoramaView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.tan

/** On-demand spherical projection. Only this GL thread owns the texture/program. */
internal class PanoramaRenderer(private val bitmap: Bitmap,private val onReady: () -> Unit,private val onError: (String) -> Unit): GLSurfaceView.Renderer {
    @Volatile var view=PanoramaView()
    private var program=0;private var texture=0;private var width=1;private var height=1;private var failed=false
    private val vertices=ByteBuffer.allocateDirect(8*4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
        put(floatArrayOf(-1f,-1f,1f,-1f,-1f,1f,1f,1f));position(0)
    }
    private fun shader(type: Int,source: String): Int {
        val id=GL.glCreateShader(type);check(id != 0)
        try { GL.glShaderSource(id,source);GL.glCompileShader(id)
            val status=IntArray(1);GL.glGetShaderiv(id,GL.GL_COMPILE_STATUS,status,0)
            check(status[0] != 0) { "Shader compilation failed" };return id
        } catch(error: Throwable) { GL.glDeleteShader(id);throw error }
    }
    override fun onSurfaceCreated(gl: GL10?,config: EGLConfig?) {
        program=0;texture=0;failed=false
        try {
            val maximum=IntArray(1);GL.glGetIntegerv(GL.GL_MAX_TEXTURE_SIZE,maximum,0)
            check(bitmap.width <= maximum[0] && bitmap.height <= maximum[0]) { "Texture size unsupported" }
            val range=IntArray(2);val precision=IntArray(1)
            GL.glGetShaderPrecisionFormat(GL.GL_FRAGMENT_SHADER,GL.GL_HIGH_FLOAT,range,0,precision,0)
            val vertex=shader(GL.GL_VERTEX_SHADER,"attribute vec2 aPosition; varying mediump vec2 vPosition; void main(){vPosition=aPosition;gl_Position=vec4(aPosition,0.0,1.0);}")
            var fragment=0
            try {
                fragment=shader(GL.GL_FRAGMENT_SHADER,"precision "+(if(precision[0]>0) "highp" else "mediump")+" float;\n"+FRAGMENT)
                program=GL.glCreateProgram();check(program != 0)
                GL.glAttachShader(program,vertex);GL.glAttachShader(program,fragment);GL.glLinkProgram(program)
                val status=IntArray(1);GL.glGetProgramiv(program,GL.GL_LINK_STATUS,status,0);check(status[0] != 0)
            } finally { GL.glDeleteShader(vertex);if(fragment != 0) GL.glDeleteShader(fragment) }
            val ids=IntArray(1);GL.glGenTextures(1,ids,0);texture=ids[0];check(texture != 0)
            GL.glBindTexture(GL.GL_TEXTURE_2D,texture)
            GL.glTexParameteri(GL.GL_TEXTURE_2D,GL.GL_TEXTURE_MIN_FILTER,GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D,GL.GL_TEXTURE_MAG_FILTER,GL.GL_LINEAR)
            GL.glTexParameteri(GL.GL_TEXTURE_2D,GL.GL_TEXTURE_WRAP_S,GL.GL_CLAMP_TO_EDGE)
            GL.glTexParameteri(GL.GL_TEXTURE_2D,GL.GL_TEXTURE_WRAP_T,GL.GL_CLAMP_TO_EDGE)
            GLUtils.texImage2D(GL.GL_TEXTURE_2D,0,bitmap,0)
            check(GL.glGetError()==GL.GL_NO_ERROR)
            GL.glClearColor(0f,0f,0f,1f);onReady()
        } catch(_: OutOfMemoryError) { fail("Not enough graphics memory for this panorama. Close other apps and retry.") }
        catch(_: Exception) { fail("This device could not render the panorama. Return to the ordinary photo viewer.") }
    }
    override fun onSurfaceChanged(gl: GL10?,width: Int,height: Int) {
        this.width=width.coerceAtLeast(1);this.height=height.coerceAtLeast(1);GL.glViewport(0,0,width,height)
    }
    override fun onDrawFrame(gl: GL10?) {
        GL.glClear(GL.GL_COLOR_BUFFER_BIT)
        if(failed || program==0 || texture==0) return
        try {
            val pose=view;GL.glUseProgram(program)
            val position=GL.glGetAttribLocation(program,"aPosition");check(position>=0)
            vertices.position(0);GL.glEnableVertexAttribArray(position);GL.glVertexAttribPointer(position,2,GL.GL_FLOAT,false,0,vertices)
            GL.glActiveTexture(GL.GL_TEXTURE0);GL.glBindTexture(GL.GL_TEXTURE_2D,texture)
            GL.glUniform1i(GL.glGetUniformLocation(program,"uImage"),0)
            GL.glUniform2f(GL.glGetUniformLocation(program,"uAngles"),(pose.yaw*Math.PI/180).toFloat(),(pose.pitch*Math.PI/180).toFloat())
            GL.glUniform1f(GL.glGetUniformLocation(program,"uTanHalf"),tan(pose.fieldOfView*Math.PI/360).toFloat())
            GL.glUniform1f(GL.glGetUniformLocation(program,"uAspect"),width.toFloat()/height)
            GL.glUniform1f(GL.glGetUniformLocation(program,"uTexWidth"),bitmap.width.toFloat())
            GL.glDrawArrays(GL.GL_TRIANGLE_STRIP,0,4);GL.glDisableVertexAttribArray(position)
            check(GL.glGetError()==GL.GL_NO_ERROR)
        } catch(_: Exception) { fail("Panorama rendering stopped. Return to the photo and reopen 360 view.") }
    }
    private fun fail(message: String) { failed=true;release();onError(message) }
    fun release() { if(texture!=0) GL.glDeleteTextures(1,intArrayOf(texture),0);if(program!=0) GL.glDeleteProgram(program);texture=0;program=0 }
    companion object {
        private const val FRAGMENT="""
            varying mediump vec2 vPosition;
            uniform sampler2D uImage;
            uniform vec2 uAngles;
            uniform float uTanHalf,uAspect,uTexWidth;
            void main(){
                vec3 d=vec3(vPosition.x*uAspect*uTanHalf,vPosition.y*uTanHalf,-1.0);
                float cp=cos(uAngles.y),sp=sin(uAngles.y),cy=cos(uAngles.x),sy=sin(uAngles.x);
                vec3 p=vec3(d.x,cp*d.y-sp*d.z,sp*d.y+cp*d.z);
                vec3 ray=normalize(vec3(cy*p.x-sy*p.z,p.y,sy*p.x+cy*p.z));
                vec2 uv=vec2(fract(0.5+atan(ray.x,-ray.z)/6.28318530718),0.5-asin(clamp(ray.y,-1.0,1.0))/3.14159265359);
                float edge=0.5/uTexWidth;
                vec4 colour=texture2D(uImage,uv);
                if(uv.x<edge) colour=mix(texture2D(uImage,vec2(1.0-edge,uv.y)),texture2D(uImage,vec2(edge,uv.y)),(uv.x+edge)/(2.0*edge));
                else if(uv.x>1.0-edge) colour=mix(texture2D(uImage,vec2(1.0-edge,uv.y)),texture2D(uImage,vec2(edge,uv.y)),(uv.x-1.0+edge)/(2.0*edge));
                gl_FragColor=vec4(colour.rgb,1.0);
            }
        """
    }
}
