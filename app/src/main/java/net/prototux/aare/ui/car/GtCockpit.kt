package net.prototux.aare.ui.car

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.sp
import androidx.compose.ui.graphics.drawscope.DrawScope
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
    val area=district(track.point(current))
    val ground=gtDetailImages(track.point(current),17)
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
        // Project the ortho tiles onto the ground plane using the same eye as the walls.
        val metres=360.0*lonScale/(1 shl 17)
        val ox=origin.x(17)
        val oy=origin.y(17)
        val paint=android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        drawContext.canvas.nativeCanvas.apply {
            val saved=save()
            clipRect(0f,horizon+focal*1.6f/190f,w,h)
            for((coord,img) in ground) {
                val e=(coord.first-ox)*metres
                val n=(oy-coord.second)*metres
                val dx=metres/img.width
                val dy=metres/img.height
                val s=sin(rad)
                val c=cos(rad)
                val depth=n*c+e*s
                if(depth+metres*1.42<1) continue
                val m=android.graphics.Matrix()
                m.setValues(floatArrayOf(
                    (dx*(w/2*s+focal*c)).toFloat(),(dy*(-w/2*c+focal*s)).toFloat(),
                    (w/2*depth+focal*(e*c-n*s)).toFloat(),
                    (horizon*dx*s).toFloat(),(-horizon*dy*c).toFloat(),
                    (horizon*depth+focal*1.6).toFloat(),
                    (dx*s).toFloat(),(-dy*c).toFloat(),depth.toFloat()))
                drawBitmap(img.asAndroidBitmap(),m,paint)
            }
            restoreToCount(saved)
        }
        drawBuildings(area.buildings,origin,rad,horizon,focal)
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
        drawRect(Brush.verticalGradient(listOf(Color(0x99a0adb0),Color.Transparent),startY=horizon,endY=horizon+h*0.06f),
            topLeft=Offset(0f,horizon),size=Size(w,h*0.06f))
        val hood=Path().apply {
            moveTo(0f,h*0.81f); quadraticBezierTo(w/2,h*0.71f,w,h*0.81f)
            lineTo(w,h); lineTo(0f,h); close()
        }
        drawPath(hood,Brush.verticalGradient(listOf(Color(0xff647581),Color(0xff09101d),Color(0xff030712)),startY=h*0.73f))
        drawLine(Color(0xffec2354),Offset(w*0.29f,h*0.84f),Offset(w*0.71f,h*0.84f),2.dp.toPx())
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize(),contentAlignment=androidx.compose.ui.Alignment.CenterEnd) {
        androidx.compose.material3.Text(area.note,color=Color.White,fontSize=12.sp,
            modifier=Modifier.background(Color(0xb5101a2a)).padding(5.dp))
    }
}

internal data class EyePoint(val x:Double,val depth:Double)
internal fun clipNear(a:EyePoint,b:EyePoint):EyePoint {
    if(a.depth>=1.0) return a
    return EyePoint(a.x+(b.x-a.x)*(1.0-a.depth)/(b.depth-a.depth),1.0)
}
private data class Wall(val a:EyePoint,val b:EyePoint,val top:Double,val base:Double,val tone:Float)
private fun DrawScope.drawBuildings(blocks:List<GtBlock>,origin:GtPoint,angle:Double,horizon:Float,focal:Float) {
    val scale=111195*cos(Math.toRadians(origin.lat))
    val sinA=sin(angle)
    val cosA=cos(angle)
    fun eye(p:GtPoint):EyePoint {
        val x=(p.lon-origin.lon)*scale
        val y=(p.lat-origin.lat)*111195
        return EyePoint(x*cosA-y*sinA,y*cosA+x*sinA)
    }
    val faces=ArrayList<Wall>()
    for(block in blocks) {
        val start=block.ring.first()
        if(abs(start.lat-origin.lat)>0.0045 || abs(start.lon-origin.lon)*scale>500) continue
        var prev=eye(start)
        for(i in 1 until block.ring.size) {
            val a=prev
            val b=eye(block.ring[i])
            prev=b
            if(max(a.depth,b.depth)<1 || min(a.depth,b.depth)>220) continue
            val u=clipNear(a,b)
            val v=clipNear(b,a)
            val l=u.x/u.depth
            val r=v.x/v.depth
            if(min(l,r)>0.67 || max(l,r)<-0.67 || abs(l-r)<0.001) continue
            val direction=atan2(b.depth-a.depth,b.x-a.x)-angle
            faces.add(Wall(u,v,block.height,block.base,abs(cos(direction+0.6)).toFloat()))
        }
    }
    faces.sortByDescending { it.a.depth+it.b.depth }
    for(f in faces) {
        fun x(p:EyePoint)=size.width/2+(focal*p.x/p.depth).toFloat()
        fun y(p:EyePoint,m:Double)=horizon+(focal*(1.6-m)/p.depth).toFloat()
        val path=Path().apply {
            moveTo(x(f.a),y(f.a,f.base))
            lineTo(x(f.a),y(f.a,f.top))
            lineTo(x(f.b),y(f.b,f.top))
            lineTo(x(f.b),y(f.b,f.base))
            close()
        }
        val fog=((f.a.depth+f.b.depth)/460).toFloat().coerceIn(0f,1f)
        val shade=lerp(Color(0xff554b4b),Color(0xffd2ac8b),f.tone)
        drawPath(path,lerp(shade,Color(0xffa0adb0),fog))
        // Decorative window bands, never used as navigation data.
        if(min(f.a.depth,f.b.depth)<85 && f.top-f.base>=2.6) {
            val span=hypot(f.b.x-f.a.x,f.b.depth-f.a.depth)
            val cols=(span/3).toInt().coerceIn(1,18)
            fun along(t:Double)=EyePoint(f.a.x+(f.b.x-f.a.x)*t,f.a.depth+(f.b.depth-f.a.depth)*t)
            for(j in 0 until cols) {
                val a=along((j+0.21)/cols)
                val b=along((j+0.79)/cols)
                if(max(x(a),x(b))<0 || min(x(a),x(b))>size.width) continue
                var sill=f.base+0.9
                while(sill+1.5<f.top && sill<32) {
                    drawPath(Path().apply {
                        moveTo(x(a),y(a,sill))
                        lineTo(x(a),y(a,sill+1.5))
                        lineTo(x(b),y(b,sill+1.5))
                        lineTo(x(b),y(b,sill))
                        close()
                    },lerp(Color(0xff263c50),Color(0xff94aebc),fog))
                    sill+=3.2
                }
            }
        }
        drawPath(path,Color(0x55233144),style=androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
    }
}
