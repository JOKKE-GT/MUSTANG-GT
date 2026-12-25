package net.prototux.aare.ui.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.dp
import kotlin.math.*

/** Project route samples in local east/north metres onto a virtual windscreen. */
@Composable
internal fun GtCockpit(track: GtTrack, current: Double, heading: Double) {
    Canvas(Modifier.fillMaxSize()) {
        val w=size.width
        val h=size.height
        val horizon=h*0.43f
        val focal=w*0.76f
        val origin=track.point(current)
        val rad=Math.toRadians(heading)
        val lonScale=111195*cos(Math.toRadians(origin.lat))
        drawRect(Brush.verticalGradient(listOf(Color(0xff06101f),Color(0xff376184),Color(0xffe6bd9f)),endY=horizon))
        drawRect(Brush.verticalGradient(listOf(Color(0xff607984),Color(0xff143436),Color(0xff071624)),startY=horizon),
            topLeft=Offset(0f,horizon),size=Size(w,h-horizon))
        fun project(at: Double, side: Double): Offset? {
            val p=track.point(at)
            val a=track.point(at-2)
            val b=track.point(at+2)
            val direction=atan2((b.lon-a.lon)*lonScale,(b.lat-a.lat)*111195)
            val east=(p.lon-origin.lon)*lonScale+side*cos(direction)
            val north=(p.lat-origin.lat)*111195-side*sin(direction)
            val depth=north*cos(rad)+east*sin(rad)
            if(depth<0.7) return null
            return Offset(w/2+(focal*(east*cos(rad)-north*sin(rad))/depth).toFloat(),
                horizon+(focal*1.6/depth).toFloat())
        }
        fun strip(i: Int, left: Double, right: Double, color: Color) {
            val a=project(current+i,left) ?: return
            val b=project(current+i+1,left) ?: return
            val c=project(current+i+1,right) ?: return
            val d=project(current+i,right) ?: return
            drawPath(Path().apply {
                moveTo(a.x,a.y); lineTo(b.x,b.y); lineTo(c.x,c.y); lineTo(d.x,d.y); close()
            },color)
        }
        for(i in min(160,(track.length-current).toInt()-1) downTo 1) {
            strip(i,-3.6,3.6,Color(0xff293443))
            strip(i,-3.55,-3.4,Color.White)
            strip(i,3.4,3.55,Color.White)
            strip(i,-0.45,0.45,Color(0xff00c8ed))
        }
        drawRect(Brush.verticalGradient(listOf(Color(0xffa0adb0),Color.Transparent),startY=horizon,endY=horizon+h*0.06f),
            topLeft=Offset(0f,horizon),size=Size(w,h*0.06f))
        val hood=Path().apply {
            moveTo(0f,h*0.81f); quadraticBezierTo(w/2,h*0.71f,w,h*0.81f)
            lineTo(w,h); lineTo(0f,h); close()
        }
        drawPath(hood,Brush.verticalGradient(listOf(Color(0xff647581),Color(0xff09101d),Color(0xff030712)),startY=h*0.73f))
        drawLine(Color(0xffec2354),Offset(w*0.29f,h*0.84f),Offset(w*0.71f,h*0.84f),2.dp.toPx())
    }
}
