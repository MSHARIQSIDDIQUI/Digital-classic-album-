package com.classicmoments.studio

import android.graphics.*

/** Original procedural directional fixture, generated locally; never attached to an album. */
internal object PanoramaDemo {
    fun create(): Bitmap {
        val image=Bitmap.createBitmap(1024,512,Bitmap.Config.ARGB_8888)
        try {
            val canvas=Canvas(image);val paint=Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader=LinearGradient(0f,0f,0f,512f,intArrayOf(Color.rgb(15,27,59),Color.rgb(67,126,164),Color.rgb(185,177,134),Color.rgb(42,65,54)),
                floatArrayOf(0f,.48f,.52f,1f),Shader.TileMode.CLAMP)
            canvas.drawRect(0f,0f,1024f,512f,paint);paint.shader=null
            paint.color=Color.argb(95,230,238,245);paint.strokeWidth=2f
            for(x in 0..1024 step 64) canvas.drawLine(x.toFloat(),0f,x.toFloat(),512f,paint)
            for(y in 0..512 step 64) canvas.drawLine(0f,y.toFloat(),1024f,y.toFloat(),paint)
            paint.typeface=Typeface.create(Typeface.SANS_SERIF,Typeface.BOLD);paint.textAlign=Paint.Align.CENTER;paint.textSize=32f;paint.color=Color.WHITE
            for((x,label) in listOf(0f to "BACK",256f to "LEFT",512f to "FRONT",768f to "RIGHT",1024f to "BACK")) {
                canvas.drawText(label,x,242f,paint)
            }
            paint.textSize=18f;canvas.drawText("LOOK UP",512f,100f,paint);canvas.drawText("LOOK DOWN",512f,430f,paint)
            return image
        } catch(error: Throwable) { image.recycle();throw error }
    }
}
