package net.prototux.aare.ui.car

import android.graphics.BitmapFactory
import android.location.*
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.*
import java.net.URL
import kotlin.math.*
import org.json.JSONObject

internal data class GtPoint(val lat: Double, val lon: Double) {
    fun x(z: Int) = (lon + 180) / 360 * (1 shl z)
    fun y(z: Int) = (1 - asinh(tan(Math.toRadians(lat.coerceIn(-85.05,85.05)))) / PI) / 2 * (1 shl z)
}
internal data class GtTrip(val path: List<GtPoint>, val label: String, val seconds: Double, val turns: List<GtTurn>)
private val sample = GtPoint(51.322, 4.945)
private val downloads = kotlinx.coroutines.sync.Semaphore(3)
private val roadSlots = kotlinx.coroutines.sync.Semaphore(4)
private val midSlots = kotlinx.coroutines.sync.Semaphore(2)
private val detailSlots = kotlinx.coroutines.sync.Semaphore(3)
private val detailCache = android.util.LruCache<String, ImageBitmap>(88)

internal fun gtDetailLevel(z:Int, tilt:Boolean):Int? =
    if(tilt && z in 14..18) z+2 else null

internal fun gtDetailGrid(x:Double,y:Double):List<Pair<Int,Int>> {
    val cx=floor(x).toInt()
    val cy=floor(y).toInt()
    return (0 until 49).map { (cx+it%7-3) to (cy+it/7-3) }
        .sortedBy { (a,b) -> hypot(a+0.5-x,b+0.5-y) }
}

internal fun gtAheadGrid(x:Double,y:Double,ahead:List<Pair<Int,Int>>):List<Pair<Int,Int>> {
    val result=linkedSetOf<Pair<Int,Int>>()
    fun addRow(p:Pair<Int,Int>) {
        result.add(p)
        for(i in -1..1) for(j in -1..1) result.add((p.first+i) to (p.second+j))
    }
    addRow(x.toInt() to y.toInt())
    ahead.forEach { addRow(it) }
    result.addAll(gtDetailGrid(x,y).filter { (a,b) -> abs(a-x.toInt())<=2 && abs(b-y.toInt())<=2 })
    return result.toList()
}

@Composable
internal fun gtDetailImages(center:GtPoint,level:Int,ahead:List<Pair<Int,Int>>?=null,mid:Boolean=false):Map<Pair<Int,Int>,ImageBitmap> {
    val images=remember(level) { mutableStateMapOf<Pair<Int,Int>,ImageBitmap>() }
    val x=center.x(level)
    val y=center.y(level)
    val slots=when { mid -> midSlots; ahead!=null -> roadSlots; else -> detailSlots }
    val grid=remember(level,x.toInt(),y.toInt(),ahead,mid) {
        when {
            mid -> gtDetailGrid(x,y).filter { (a,b) -> abs(a-x.toInt())<=1 && abs(b-y.toInt())<=1 }
            ahead!=null -> gtAheadGrid(x,y,ahead)
            else -> gtDetailGrid(x,y)
        }
    }
    // Retain requests shared by consecutive frames as the GPS crosses tile boundaries.
    for(coord in grid) key(level,coord) {
        DisposableEffect(images,coord) { onDispose { images.remove(coord) } }
        LaunchedEffect(images,coord) {
            val url=gtTile(level,coord.first,coord.second)
            val bitmap=detailCache.get(url) ?: withContext(Dispatchers.IO) {
                slots.acquire()
                try {
                    detailCache.get(url) ?: runCatching {
                        readGt(url) { BitmapFactory.decodeStream(it)?.asImageBitmap() }
                    }.getOrNull()?.also { detailCache.put(url,it) }
                } finally { slots.release() }
            }
            if(bitmap!=null) images[coord]=bitmap
        }
    }
    return images
}

private val cache = android.util.LruCache<String, ImageBitmap>(40)

internal fun <T> readGt(url: String, decode: (java.io.InputStream) -> T): T {
    val c = URL(url).openConnection() as java.net.HttpURLConnection
    c.connectTimeout = 6000
    c.readTimeout = 9000
    c.setRequestProperty("User-Agent","MustangGT/1.0 (github.com/JOKKE-GT/MUSTANG-GT)")
    try { return c.inputStream.use(decode) } finally { c.disconnect() }
}

@Suppress("DEPRECATION")
private fun plan(ctx: Context, start: GtPoint, address: String): GtTrip {
    val end = Geocoder(ctx).getFromLocationName(address, 1)?.firstOrNull() ?: error("address")
    return calculate(start,GtPoint(end.latitude,end.longitude),end.getAddressLine(0) ?: address)
}

private fun calculate(start: GtPoint, end: GtPoint, name: String): GtTrip {
    val url = "https://router.project-osrm.org/route/v1/driving/${start.lon},${start.lat};${end.lon},${end.lat}?steps=true&overview=full&geometries=geojson"
    val result = readGt(url) { JSONObject(it.bufferedReader().readText()) }.getJSONArray("routes").getJSONObject(0)
    val line = result.getJSONObject("geometry").getJSONArray("coordinates")
    val points = List(line.length()) { i ->
        val p = line.getJSONArray(i)
        GtPoint(p.getDouble(1),p.getDouble(0))
    }
    require(points.size >= 2)
    val steps = result.getJSONArray("legs").getJSONObject(0).getJSONArray("steps")
    val turns = mutableListOf<GtTurn>()
    val scale = GtTrack(points).length / result.getDouble("distance").coerceAtLeast(1.0)
    var at=0.0
    for(i in 0 until steps.length()) {
        val step=steps.getJSONObject(i)
        val m=step.getJSONObject("maneuver")
        val road=listOf(step.optString("ref"),step.optString("name")).filter { it.isNotBlank() }.distinct().joinToString(" · ")
        turns += GtTurn(at*scale,gtInstruction(m.optString("type"),m.optString("modifier"),
            m.optInt("exit"),road),road)
        at+=step.getDouble("distance")
    }
    return GtTrip(points, "${name} · %.1f km · %d min".format(
        result.getDouble("distance") / 1000, ceil(result.getDouble("duration") / 60).toInt()),result.getDouble("duration"),turns)
}

@Suppress("MissingPermission")
@Composable
private fun gps(): GtPoint? {
    val ctx = LocalContext.current
    var fix by remember { mutableStateOf<Location?>(null) }
    DisposableEffect(ctx) {
        val mgr = ctx.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) { fix = location }
            override fun onProviderEnabled(provider: String) {}
            override fun onProviderDisabled(provider: String) { fix = null }
            @Deprecated("Legacy")
            override fun onStatusChanged(provider: String?, status: Int, extras: android.os.Bundle?) {}
        }
        runCatching { mgr.requestLocationUpdates(LocationManager.GPS_PROVIDER,1500L,0f,listener,android.os.Looper.getMainLooper()) }
        onDispose { runCatching { mgr.removeUpdates(listener) } }
    }
    LaunchedEffect(fix) {
        delay(12000)
        fix = null
    }
    return fix?.takeIf { it.hasAccuracy() && it.accuracy < 100 &&
        android.os.SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos < 12000000000L }
        ?.let { GtPoint(it.latitude,it.longitude) }
}

internal fun gtTile(z: Int, x: Int, y: Int) = if (z == 13)
    "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/$z/$y/$x.jpg"
else "https://geo.api.vlaanderen.be/OMWRGBMRVL/wmts?SERVICE=WMTS&VERSION=1.0.0&REQUEST=GetTile&LAYER=omwrgbmrvl&STYLE=&FORMAT=image/png&TILEMATRIXSET=GoogleMapsVL&TILEMATRIX=$z&TILEROW=$y&TILECOL=$x"

@Composable
internal fun GtMap(trip: GtTrip?, parked: Boolean, preview: Boolean = false,
    onTrip: ((GtTrip?) -> Unit)? = null, exit: () -> Unit) {
    var editing by remember(parked) { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var demo by remember { mutableStateOf(false) }
    var paused by remember(running) { mutableStateOf(false) }
    var mode by remember { mutableStateOf(1) }
    val ctx=LocalContext.current
    var panoError by remember { mutableStateOf(false) }
    var simulated by remember(trip) { mutableStateOf(0.0) }
    val track=remember(trip) { trip?.let { GtTrack(it.path) } }
    val real = gps()
    val position = if(demo && running) track?.point(simulated) else real
    var previous by remember(trip,running) { mutableStateOf<Double?>(null) }
    val match=remember(track,position,running,demo) {
        if(!running || position==null || track==null) null
        else if(demo) GtMatch(simulated,0.0) else track.match(position,previous)
    }
    val away = match!=null && match.gap>55
    val current = match?.along ?: 0.0
    val left = ((track?.length ?: 0.0)-current).coerceAtLeast(0.0)
    val next=trip?.turns?.firstOrNull { it.at>current+3 }
    val meters=((next?.at ?: current)-current).toInt()
    val arrived=match!=null && !away && left<20
    LaunchedEffect(match) { if(match!=null && !away) previous=current }
    val slow by rememberUpdatedState(meters<200)
    LaunchedEffect(demo,running,track,paused) {
        if(demo && !paused && running && track!=null) while(simulated<track.length) {
            delay(200)
            simulated=min(track.length,simulated+if(slow) 3.0 else 7.2)
        }
    }
    var rerouting by remember(trip) { mutableStateOf(false) }
    val latest by rememberUpdatedState(real)
    LaunchedEffect(away,running,trip) {
        if(away && running && !demo && trip!=null && onTrip!=null) {
            delay(8000)
            while(isActive) {
                val fix=latest ?: break
                rerouting=true
                try {
                    val updated=withContext(Dispatchers.IO) { calculate(fix,trip.path.last(),trip.label.substringBefore(" · ")) }
                    onTrip(updated)
                    break
                } catch (_: java.util.concurrent.CancellationException) { break }
                catch (_: Exception) { delay(30000) }
                finally { rerouting=false }
            }
        }
    }
    val instruction=when {
        match==null -> "Wachten op GPS"
        away -> if(rerouting) "Nieuwe route zoeken…" else "Buiten de route"
        arrived -> "Bestemming bereikt"
        next==null -> "Volg de route"
        else -> (if(meters>=1000) "%.1f km".format(meters/1000.0) else "$meters m")+"   "+next.instruction
    }
    val following=running && !away && match!=null && !arrived && track!=null
    val speech=remember(trip,running) { GtSpeechGate() }
    var muted by remember { mutableStateOf(false) }
    if(following && !paused && !muted && next!=null) GtVoice(next,meters,speech)
    val heading=if(track!=null) gtHeading(track.point(current-4),track.point(current+16)) else 0.0
    val road=trip?.turns?.lastOrNull { it.at<=current }?.road.orEmpty()
    val cockpit=mode==3 && following
    val tilt=mode==2 && following
    
    var last by remember { mutableStateOf<GtPoint?>(null) }
    LaunchedEffect(position) { position?.let { last = it } }
    val center = position ?: last ?: trip?.path?.firstOrNull() ?: sample
    var zoom by remember { mutableStateOf(16) }
    val z=zoom
    val detailLevel=gtDetailLevel(z,tilt)
    val ahead=if(detailLevel==20 && track!=null) (1..7).map {
        val p=track.point(min(track.length,current+it*22.0))
        p.x(20).toInt() to p.y(20).toInt()
    } else null
    val midImages=if(ahead!=null) gtDetailImages(center,19,mid=true) else emptyMap()
    val details=if(detailLevel!=null) gtDetailImages(center,detailLevel,ahead) else emptyMap()
    val scaleTarget=z.toFloat()+log2(gtMagnify(z,meters,following))
    val displayZoom=androidx.compose.animation.core.animateFloatAsState(
        targetValue=scaleTarget, animationSpec=androidx.compose.animation.core.tween<Float>(750), label="GT zoom")
    var oldTiles by remember { mutableStateOf(emptyMap<Pair<Int,Int>,ImageBitmap>()) }
    var oldLevel by remember { mutableStateOf(z) }
    var activeLevel by remember { mutableStateOf(z) }
    var activeCoords by remember { mutableStateOf(emptyMap<Pair<Int,Int>,String>()) }
    val x = center.x(z)
    val y = center.y(z)
    val tiles = remember { mutableStateMapOf<String,ImageBitmap>() }
    var missing by remember { mutableStateOf(false) }
    val coords = remember(z,x.toInt(),y.toInt(),cockpit) {
        if(cockpit) return@remember emptyMap<Pair<Int,Int>,String>()
        (0..24).map { (it % 5 - 2 + x.toInt()) to (it / 5 - 2 + y.toInt()) }
            .sortedBy { abs(it.first-x.toInt()) + abs(it.second-y.toInt()) }
            .associateWith { gtTile(z,it.first,it.second) }
    }
    LaunchedEffect(coords) {
        if (activeLevel!=z) {
            val available=activeCoords.mapNotNull { (key,url) -> tiles[url]?.let { key to it } }.toMap()
            if(available.isNotEmpty()) { oldLevel=activeLevel; oldTiles=available }
            activeLevel=z
        }
        activeCoords=coords
        tiles.keys.toList().filterNot { it in coords.values }.forEach { tiles.remove(it) }
        missing = false
        coords.values.forEach { url ->
            launch {
                val bmp = cache.get(url) ?: withContext(Dispatchers.IO) {
                    downloads.acquire()
                    try {
                        runCatching { readGt(url) { BitmapFactory.decodeStream(it)?.asImageBitmap() } }.getOrNull()
                            ?.also { cache.put(url,it) }
                    } finally { downloads.release() }
                }
                if (bmp != null) tiles[url] = bmp else missing = true
            }
        }
    }
    val pixels = remember(trip,z) { trip?.path?.map { it.x(z) to it.y(z) }.orEmpty() }
    Box(Modifier.fillMaxSize().clipToBounds().background(Color(0xff102134))) {
        if(cockpit && track!=null) GtCockpit(track,current,heading)
        else Canvas(Modifier.fillMaxSize()) {
            val anchor=if(following) size.height*0.71f else size.height/2
            val surface=drawContext.canvas.nativeCanvas
            surface.save()
            if(tilt) {
                val m=android.graphics.Matrix()
                val perspective=0.53f/size.height
                m.setValues(floatArrayOf(1f,0f,0f,0f,0.78f,0f,0f,-perspective,1f))
                surface.translate(size.width/2,anchor)
                surface.concat(m)
                surface.translate(-size.width/2,-anchor)
            }
            if(following && mode!=0) surface.rotate(-heading.toFloat(),size.width/2,anchor)
            val baseSide = ceil(if(tilt) max(size.width,size.height)*0.82f else if(following) max(size.width,size.height)*0.44f else max(size.width,size.height)/4).toInt().coerceAtLeast(1)
            val side=(baseSide*2.0.pow((displayZoom.value-z).toDouble())).coerceAtLeast(1.0)
            fun pt(a: Double,b: Double) = Offset(size.width/2 + ((a-x)*side).toFloat(),anchor + ((b-y)*side).toFloat())
            fun tile(key: Pair<Int,Int>, bitmap: ImageBitmap, ratio: Double) {
                val o=pt(key.first*ratio,key.second*ratio)
                val end=pt((key.first+1)*ratio,(key.second+1)*ratio)
                val leftPx=o.x.roundToInt()
                val topPx=o.y.roundToInt()
                drawImage(bitmap,dstOffset=androidx.compose.ui.unit.IntOffset(leftPx,topPx),
                    dstSize=androidx.compose.ui.unit.IntSize(max(1,end.x.roundToInt()-leftPx),max(1,end.y.roundToInt()-topPx)))
            }
            if(oldLevel!=z && (tiles.size<coords.size || displayZoom.value!=scaleTarget)) {
                val ratio=2.0.pow(z-oldLevel)
                oldTiles.forEach { (key,img) -> tile(key,img,ratio) }
            }
            coords.forEach { (key,url) -> tiles[url]?.let { tile(key,it,1.0) } }
            // The higher-resolution grid uses the same Mercator origin and projection.
            // Draw it below the route so the line and arrow stay fully visible.
            if(detailLevel!=null) {
                val ratio=2.0.pow(z-detailLevel)
                midImages.forEach { (key,img) -> tile(key,img,0.5) }
                details.forEach { (key,img) -> tile(key,img,ratio) }
            }
            if (pixels.isNotEmpty()) {
                val path = Path()
                pixels.forEachIndexed { i,p ->
                    val o = pt(p.first,p.second)
                    if (i==0) path.moveTo(o.x,o.y) else path.lineTo(o.x,o.y)
                }
                drawPath(path,Color.Black,style=androidx.compose.ui.graphics.drawscope.Stroke(9.dp.toPx()))
                drawPath(path,Color(0xff00eaff),style=androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
                drawCircle(Color(0xffff206b),9.dp.toPx(),pt(pixels.last().first,pixels.last().second))
            }
            if (position != null) {
                drawCircle(Color.White,11.dp.toPx(),Offset(size.width/2,anchor))
                drawCircle(Color(0xff006aff),8.dp.toPx(),Offset(size.width/2,anchor))
                if (running && track!=null && !away && !arrived) {
                    val ahead=track.point(current+16)
                    val here=track.point(current)
                    val angle=atan2(ahead.y(z)-here.y(z),ahead.x(z)-here.x(z))
                    val arrow=Path()
                    listOf(0.0,2.45,PI,-2.45).forEachIndexed { i,a ->
                        val r=if(i==2) 6.dp.toPx() else 19.dp.toPx()
                        val ax=size.width/2+r*cos(angle+a).toFloat()
                        val ay=anchor+r*sin(angle+a).toFloat()
                        if(i==0) arrow.moveTo(ax,ay) else arrow.lineTo(ax,ay)
                    }
                    arrow.close()
                    drawPath(arrow,Color.White,style=androidx.compose.ui.graphics.drawscope.Stroke(4.dp.toPx()))
                    drawPath(arrow,Color(0xffed164c))
                }
            }
            surface.restore()
        }
        if(following && road.isNotBlank()) Text(road,
            Modifier.align(Alignment.BottomCenter).padding(bottom=42.dp).background(Color(0xea091321),androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).padding(10.dp),
            color=Color.White,fontWeight=FontWeight.Bold,maxLines=1)
        Column(Modifier.fillMaxWidth().background(Color(0xdf0b1522)).padding(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("GT NAV",Modifier.weight(1f),color=Color(0xffff4781))
                if (parked && z!=13 && !cockpit) {
                    TextButton(onClick={ zoom=max(14,zoom-1) }) { Text("−",color=Color.White,fontSize=22.sp) }
                    TextButton(onClick={ zoom=min(18,zoom+1) }) { Text("+",color=Color.White,fontSize=22.sp) }
                }
                if (parked && !cockpit) TextButton(onClick={ zoom = if(z==13) 16 else 13 }) {
                    Text(if(z==13) "Luchtfoto" else "Satelliet",color=Color.White)
                }
                TextButton(onClick=exit) { Text("Sluit",color=Color.White) }
            }
            if(running && trip!=null && track!=null) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    if(following && next!=null) Text(gtSymbol(next.instruction),color=Color.Cyan,
                        fontSize=38.sp,fontWeight=FontWeight.Bold,modifier=Modifier.padding(end=12.dp))
                    Text((if(demo) "DEMO · " else "")+instruction,color=Color.White,fontSize=23.sp,
                        lineHeight=27.sp,fontWeight=FontWeight.Bold,maxLines=3)
                }
                if(match!=null && !away) {
                    val seconds=trip.seconds*left/track.length.coerceAtLeast(1.0)
                    val eta=android.text.format.DateFormat.format("HH:mm",System.currentTimeMillis()+(seconds*1000).toLong())
                    Text("%.1f km · %d min · aankomst %s".format(left/1000,ceil(seconds/60).toInt(),eta),color=Color.Cyan)
                }
                if(parked) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        TextButton(onClick={ muted=!muted }) { Text(if(muted) "Stem aan" else "Stil",color=Color.White) }
                        TextButton(onClick={running=false; demo=false; simulated=0.0}) { Text("Stop",color=Color.White) }
                        TextButton(onClick={ mode=(mode+1)%4 }) {
                            Text(listOf("Noord","Rijrichting","3D","Cockpit")[mode]+" ›",color=Color.Cyan)
                        }
                        if(demo) TextButton(onClick={ paused=!paused }) { Text(if(paused) "Verder" else "Pauze",color=Color.White) }
                    }
                    if(preview && demo && paused) TextButton(onClick={
                        val url="google.streetview:cbll=${center.lat},${center.lon}&cbp=1,$heading,0,0,0"
                        panoError=runCatching { ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,android.net.Uri.parse(url)).setPackage("com.google.android.apps.maps").addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP or android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }.isFailure
                    }) { Text(if(panoError) "Google Maps niet beschikbaar" else "Street View · open dit punt in Google Maps",color=Color.White) }
                }
            }
            if (parked && onTrip != null && !editing && !running) {
                if(trip!=null) {
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Button(enabled=real!=null,onClick={ demo=false; running=true },modifier=Modifier.weight(1f)) { Text("Start navigatie") }
                        if(preview) TextButton(onClick={simulated=0.0; demo=true; running=true}) { Text("Proefrit",color=Color.Cyan) }
                    }
                    Text("Bij afwijking deelt GT NAV opnieuw vertrek en doel met OSRM.",color=Color.LightGray,fontSize=12.sp)
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                    Button(onClick={ editing = true }, modifier=Modifier.weight(1f)) {
                        Text(if(trip == null) "Waar wil je naartoe?" else "Andere bestemming")
                    }
                    if (trip != null) TextButton(onClick={ onTrip(null); query="" }) {
                        Text("Wis route", color=Color.White)
                    }
                }
            }
            if (position == null) Text(if (last==null && trip==null) "Voorbeeld Turnhout · geen GPS" else "Geen actuele GPS",color=Color.Yellow)
            if(!running) trip?.let { Text(it.label,color=Color.White,maxLines=2) }
            if(missing) Text("Kaart deels niet beschikbaar",color=Color.Yellow)
        }
        if(cockpit) Text("OpenFreeMap © OpenMapTiles · OSRM © OpenStreetMap contributors",Modifier.align(Alignment.BottomStart).padding(5.dp),color=Color.White,fontSize=11.sp)
        else Text((if(z==13) "Sentinel-2 cloudless • s2maps.eu © EOX IT Services GmbH • modified Copernicus 2016–17 • CC BY 4.0" else "Orthofoto © Digitaal Vlaanderen") +
            if(trip!=null) " • OSRM © OpenStreetMap contributors" else "",
            Modifier.align(Alignment.BottomStart).background(Color(0xcc091321)).padding(5.dp),color=Color.White,fontSize=11.sp,lineHeight=13.sp)
        if (editing && parked && onTrip != null) {
            GtAddressPad(query, { query=it }, position, preview,
                close={ editing=false }, accept={ onTrip(it); editing=false })
        }
    }
}

internal fun gtEdit(value: String, key: String): String = when(key) {
    "⌫" -> value.dropLast(1)
    "Wis" -> ""
    "Spatie" -> if(value.isEmpty() || value.endsWith(" ")) value else (value+" ").take(150)
    else -> (value+key).take(150)
}

@Composable
private fun GtAddressPad(query: String, change: (String)->Unit, position: GtPoint?, preview: Boolean,
    close: ()->Unit, accept: (GtTrip)->Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember(query) { mutableStateOf(false) }
    val origin = position ?: sample.takeIf { preview }
    val prefs=remember { ctx.getSharedPreferences("gt_places",Context.MODE_PRIVATE) }
    var revision by remember { mutableStateOf(0) }
    val recent=remember(revision) { prefs.getString("recent","").orEmpty().lines().filter { it.isNotBlank() } }
    val saved=remember(revision) { prefs.getStringSet("saved",emptySet()).orEmpty().sorted() }
    var expanded by remember { mutableStateOf(false) }
    var suggestions by remember(query) { mutableStateOf(emptyList<String>()) }
    var online by remember { mutableStateOf(false) }
    LaunchedEffect(query,online) {
        if(online && query.length>=4) {
            delay(850)
            suggestions=withContext(Dispatchers.IO) {
                runCatching { Geocoder(ctx).getFromLocationName(query,3).orEmpty().mapNotNull { it.getAddressLine(0) } }.getOrDefault(emptyList())
            }
        }
    }
    fun search(address: String) {
        if(origin==null || busy || address.isBlank()) return
        busy=true
        error=false
        scope.launch {
            try {
                val route=withTimeout(20000) { withContext(Dispatchers.IO) { plan(ctx,origin,address.trim()) } }
                prefs.edit().putString("recent",gtRecent(address,recent).joinToString("\n")).apply()
                accept(route)
            } catch (_: Exception) {
                error=true
                delay(1100)
            } finally { busy=false }
        }
    }
    val accent = Color(0xffff3860)
    val rows = listOf("1234567890","AZERTYUIOP","QSDFGHJKLM","WXCVBN-.,'")
    Column(Modifier.fillMaxSize().background(Color(0xff081321)).verticalScroll(rememberScrollState()).padding(8.dp),
        verticalArrangement=Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("GT NAV",Modifier.weight(1f),color=accent,fontSize=20.sp)
            TextButton(onClick=close) { Text("Terug naar kaart",color=Color.White) }
        }
        Text(query.ifEmpty { "Straat, huisnummer en gemeente" },
            Modifier.fillMaxWidth().background(Color(0xff1d3046)).padding(12.dp),
            color=if(query.isEmpty()) Color.LightGray else Color.White, fontSize=19.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            listOf("Thuis","Werk").forEach { label ->
                val value=remember(revision) { prefs.getString(label,null) }
                PadKey(if(value==null) "+ $label" else label,Modifier.weight(1f),!busy) {
                    if(value!=null) search(value)
                    else if(query.isNotBlank()) { prefs.edit().putString(label,query.trim()).apply(); revision++ }
                    else expanded=true
                }
            }
            PadKey("★ Lijst",Modifier.weight(1f),!busy) { expanded=!expanded }
        }
        if(expanded) {
            Text("Typ een adres en kies + Thuis of + Werk. Tik later op de naam voor een route.",color=Color.White)
            TextButton(onClick={online=!online; suggestions=emptyList()}) {
                Text("Adressen aanvullen via Android · "+if(online) "aan" else "uit",color=Color.Cyan)
            }
            if(query.isNotBlank()) TextButton(onClick={
                prefs.edit().putStringSet("saved",saved.toSet()+query.trim()).apply(); revision++
            }) { Text("★ Bewaar dit adres",color=Color.White) }
            listOf("Thuis","Werk").forEach { key ->
                prefs.getString(key,null)?.let { address ->
                    TextButton(onClick={ prefs.edit().remove(key).apply(); revision++ }) { Text("Wis $key · $address",color=Color.White) }
                }
            }
            Text("Favorieten en recente adressen",color=Color.Cyan)
            (saved+recent).distinct().forEach { address ->
                Row(verticalAlignment=Alignment.CenterVertically) {
                    TextButton(modifier=Modifier.weight(1f),enabled=!busy,onClick={ search(address) }) {
                        Text((if(address in saved) "★ " else "")+address,color=Color.White)
                    }
                    TextButton(onClick={
                        prefs.edit().putStringSet("saved",saved.toSet()-address).putString("recent",(recent-address).joinToString("\n")).apply()
                        revision++
                    }) { Text("Wis",color=Color.White) }
                }
            }
            TextButton(onClick={ prefs.edit().remove("recent").apply(); revision++ }) { Text("Wis geschiedenis",color=Color.White) }
        }
        if(query.length>=2) ((saved+recent).filter { it.contains(query,true) }+suggestions).distinct()
            .filterNot { it.equals(query,true) }.take(3).forEach { address ->
                TextButton(enabled=!busy,onClick={change(address)}) { Text(address,color=Color.Cyan,maxLines=2) }
            }
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(3.dp)) {
                row.forEach { letter ->
                    PadKey(letter.toString(),Modifier.weight(1f),!busy) { change(gtEdit(query,it)) }
                }
            }
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            listOf("Wis","Spatie","⌫").forEach { label ->
                PadKey(label,Modifier.weight(if(label=="Spatie") 2f else 1f),!busy) { change(gtEdit(query,it)) }
            }
        }
        if(position==null) Text(if(preview) "Voorbeeld vanaf Turnhout" else "Wachten op GPS",color=Color.Yellow)
        if(error) Text("Geen route gevonden. Controleer het adres en je verbinding.",color=Color.Yellow)
        Text("Adres via Android · vertrek en bestemming via OSRM",color=Color.LightGray,fontSize=13.sp)
        Button(modifier=Modifier.fillMaxWidth().heightIn(min=56.dp),
            enabled=!busy && origin!=null && query.isNotBlank(),
            colors=ButtonDefaults.buttonColors(containerColor=Color(0xffbd1631)),onClick={
                search(query)
            }) { Text(if(busy) "Berekenen…" else "Toon route",color=Color.White) }
    }
}

@Composable
private fun PadKey(label: String, size: Modifier, enabled: Boolean, press: (String)->Unit) {
    Box(size.heightIn(min=54.dp).background(Color(0xff213247),androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
        .carClickable(androidx.compose.foundation.shape.RoundedCornerShape(8.dp), onClick = { if(enabled) press(label) }),contentAlignment=Alignment.Center) {
        Text(label,color=Color.White,fontSize=18.sp)
    }
}

@Composable
internal fun GtPlanner(address: String, projected: Boolean) {
    var open by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var status by remember(projected,address) { mutableStateOf("") }
    var trip by remember(projected,address) { mutableStateOf<GtTrip?>(null) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val runtime = net.prototux.aare.host.CarRuntime.active
    Button(onClick={ open = !open }) { Text(if(open) "GT NAV sluiten" else "GT NAV · satelliet") }
    if (!open) return
    val start = gps()
    Text("Kaart via EOX of Digitaal Vlaanderen. Bij berekening gaat je adres naar de Android-adresdienst en gaan start en bestemming naar OSRM. Kaart en route gebruiken mobiele data.")
    if (!projected) Box(Modifier.fillMaxWidth().height(330.dp)) { GtMap(trip,true) { open=false } }
    Button(enabled=!busy && address.isNotBlank(),onClick={
        if (projected && runtime?.acceptsPhonePlace()!=true) status="Zet de auto in P."
        else if (projected && start==null) status="Wacht op GPS en controleer de locatietoegang."
        else {
            busy=true
            val origin=start ?: sample
            trip=null
            status="Route berekenen…"
            scope.launch {
                try {
                    trip=withTimeout(20000) { withContext(Dispatchers.IO) { plan(ctx,origin,address.trim()) } }
                    status=if(start==null) "Voorbeeld vanaf Turnhout" else "Route berekend"
                } catch (_: Exception) { status="Geen route gevonden. Controleer het adres en je verbinding." }
                finally { delay(1100); busy=false }
            }
        }
    }) { Text(if(start==null && !projected) "Voorbeeldroute vanuit Turnhout" else "GT-route berekenen") }
    Text(status)
    trip?.let { Text(it.label) }
    if (projected) Button(onClick={
        if(runtime!=null && runtime.acceptsPhonePlace()) {
            runtime.ui.gtTrip=trip
            runtime.ui.gtMap=true
            runtime.ui.screen=CarScreen.Dashboard
        } else status="Verbind Mustang GT en zet de auto in P."
    }) { Text("Toon GT NAV in de Mustang") }
}

@Composable
private fun GtVoice(turn: GtTurn, meters: Int, gate: GtSpeechGate) {
    val context=LocalContext.current
    var voice by remember { mutableStateOf<android.speech.tts.TextToSpeech?>(null) }
    var ready by remember { mutableStateOf(false) }
    DisposableEffect(context) {
        val engine=android.speech.tts.TextToSpeech(context) { ready=it==android.speech.tts.TextToSpeech.SUCCESS }
        voice=engine
        onDispose { engine.stop(); engine.shutdown() }
    }
    LaunchedEffect(turn,meters,ready,voice) {
        val tts=voice ?: return@LaunchedEffect
        val now=android.os.SystemClock.elapsedRealtime()
        if(!ready || !gate.due(turn,meters,now) || tts.isSpeaking) return@LaunchedEffect
        if(tts.setLanguage(java.util.Locale.forLanguageTag("nl-BE"))<0 &&
            tts.setLanguage(java.util.Locale.forLanguageTag("nl-NL"))<0) return@LaunchedEffect
        val action=turn.instruction.substringBefore(" · ")
        val words=if(meters<30) action else "Over ${(meters+5)/10*10} meter. $action"
        if(tts.speak(words,android.speech.tts.TextToSpeech.QUEUE_ADD,null,"gt-turn")==android.speech.tts.TextToSpeech.SUCCESS) {
            gate.mark(turn,now)
        }
    }
}
