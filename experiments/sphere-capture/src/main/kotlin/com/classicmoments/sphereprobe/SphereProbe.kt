package com.classicmoments.sphereprobe

import java.awt.Color
import java.awt.Font
import java.awt.image.BufferedImage
import java.io.File
import java.lang.management.ManagementFactory
import java.util.Locale
import javax.imageio.ImageIO
import kotlin.math.*

/** Desktop fixture generation/reporting only; not shipped in the APK. */
object SphereFixtures {
    val labReady=DeviceReadiness(true,true,true,true,80,512L*1024*1024,128L*1024*1024,Heat.NORMAL)
    fun colour(x: Double,y: Double,z: Double): Int {
        val longitude=atan2(x,-z);val latitude=asin(y.coerceIn(-1.0,1.0));val c=cos(latitude)
        val r=(128+60*sin(longitude*12)*cos(latitude*4)*c+30*cos(longitude*5+latitude*11)*c).roundToInt().coerceIn(0,255)
        val g=(128+60*cos(longitude*9+latitude*3)*c+30*sin(latitude*14)).roundToInt().coerceIn(0,255)
        val b=(128+60*sin(longitude*7-latitude*8)*c+30*cos(longitude*13)*c).roundToInt().coerceIn(0,255)
        return 0xff000000.toInt() or (r shl 16) or (g shl 8) or b
    }
    fun frame(target: CaptureTarget,misaligned: Boolean=false): ProbeFrame {
        val width=192;val height=256;val basis=target.pose.basis()
        val hf=tan(55*PI/360);val vf=tan(70*PI/360)
        val pixels=IntArray(width*height)
        for(y in 0 until height) for(x in 0 until width) {
            val cx=(x.toDouble()/(width-1)*2-1)*hf;val cy=(1-y.toDouble()/(height-1)*2)*vf
            var vx=basis.right.x*cx+basis.up.x*cy+basis.forward.x
            var vy=basis.right.y*cx+basis.up.y*cy+basis.forward.y
            var vz=basis.right.z*cx+basis.up.z*cy+basis.forward.z
            val norm=sqrt(vx*vx+vy*vy+vz*vz);vx/=norm;vy/=norm;vz/=norm
            pixels[y*width+x]=colour(vx,vy,vz)
        }
        val label=if(misaligned && target.id%2==1) target.pose.copy(yaw=target.pose.yaw+8) else target.pose
        return ProbeFrame(width,height,pixels,label,55f,70f)
    }
    fun reference(width: Int): IntArray {
        val height=width/2
        return IntArray(width*height) { index ->
            val longitude=((index%width)+.5)/width*2*PI-PI;val latitude=PI/2-((index/width)+.5)/height*PI
            colour(sin(longitude)*cos(latitude),sin(latitude),-cos(longitude)*cos(latitude))
        }
    }
}

fun main(args: Array<String>) {
    val output=File(args.firstOrNull() ?: ".tools/sphere-probe").apply { mkdirs() }
    fun write(name: String,pixels: IntArray,width: Int) {
        val image=BufferedImage(width,width/2,BufferedImage.TYPE_INT_RGB)
        image.setRGB(0,0,width,width/2,pixels,0,width)
        val graphics=image.createGraphics()
        try { graphics.color=Color.BLACK;graphics.fillRect(0,0,290,22);graphics.color=Color.WHITE;graphics.font=Font(Font.SANS_SERIF,Font.BOLD,12);graphics.drawString("SYNTHETIC TEST - NOT A PHONE PHOTO",5,15) }
        finally { graphics.dispose() }
        check(ImageIO.write(image,"png",File(output,name)))
    }
    val ready={ SphereFixtures.labReady }
    val reference=SphereFixtures.reference(512)
    val aligned=PoseStitcher.render(readiness=ready) { SphereFixtures.frame(it) }
    val bad=PoseStitcher.render(readiness=ready) { SphereFixtures.frame(it,true) }
    fun error(a: IntArray,b: IntArray): Double {
        var sum=0.0
        for(i in a.indices) for(c in 0..2) { val shift=16-c*8;val delta=((a[i] ushr shift) and 255)-((b[i] ushr shift) and 255);sum+=delta.toDouble()*delta }
        return sqrt(sum/(a.size*3))
    }
    write("reference-synthetic.png",reference,512);write("aligned-synthetic.png",aligned.pixels,512);write("REJECTED-misaligned-synthetic.png",bad.pixels,512)
    val peak=ManagementFactory.getMemoryPoolMXBeans().filter { it.type==java.lang.management.MemoryType.HEAP }.sumOf { it.peakUsage.used }
    val report=String.format(Locale.ROOT,"""
        {"prototype_only":true,"production_ready":false,"real_phone_tested":false,
         "frames":50,"frame_dimensions":[192,256],"output_dimensions":[512,256],
         "aligned":{"coverage":%.6f,"overlap_rms":%.4f,"reference_rms":%.4f,"milliseconds_including_fixture_generation":%.1f,"quality_accepted":%s},
         "misaligned_8_degrees":{"coverage":%.6f,"overlap_rms":%.4f,"reference_rms":%.4f,"milliseconds_including_fixture_generation":%.1f,"quality_accepted":%s},
         "max_1024_output_primitive_bytes":%d,"sum_jvm_heap_pool_peaks_bytes":%d,
         "limits":"No actual camera/sensor calibration, feature alignment, lens correction, exposure balancing, seam selection or moving-scene/parallax repair. Desktop synthetic timings do not certify mobile performance or safety."}
    """.trimIndent(),aligned.metrics.coverage,aligned.metrics.overlapRms,error(reference,aligned.pixels),aligned.metrics.elapsedNanos/1e6,aligned.metrics.qualityAccepted,
        bad.metrics.coverage,bad.metrics.overlapRms,error(reference,bad.pixels),bad.metrics.elapsedNanos/1e6,bad.metrics.qualityAccepted,CapturePlan.primitiveWorkingBytes(1024),peak)
    File(output,"report.json").writeText(report);println(report)
    check(aligned.metrics.qualityAccepted) { "Ideal projection did not meet the prototype gate" }
    check(!bad.metrics.qualityAccepted) { "Misaligned fixture was not rejected" }
}
