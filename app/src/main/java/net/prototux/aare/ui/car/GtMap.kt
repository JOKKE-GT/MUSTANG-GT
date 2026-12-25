package net.prototux.aare.ui.car

import android.graphics.BitmapFactory
import android.location.*
import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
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
internal data class GtTrip(val path: List<GtPoint>, val label: String)
private val sample = GtPoint(51.322, 4.945)
private val downloads = kotlinx.coroutines.sync.Semaphore(3)
private val cache = android.util.LruCache<String, ImageBitmap>(40)

private fun <T> readGt(url: String, decode: (java.io.InputStream) -> T): T {
    val c = URL(url).openConnection() as java.net.HttpURLConnection
    c.connectTimeout = 6000
    c.readTimeout = 9000
    c.setRequestProperty("User-Agent","MustangGT/1.0 (github.com/JOKKE-GT/MUSTANG-GT)")
    try { return c.inputStream.use(decode) } finally { c.disconnect() }
}

@Suppress("DEPRECATION")
private fun plan(ctx: Context, start: GtPoint, address: String): GtTrip {
    val end = Geocoder(ctx).getFromLocationName(address, 1)?.firstOrNull() ?: error("address")
    val url = "https://router.project-osrm.org/route/v1/driving/${start.lon},${start.lat};${end.longitude},${end.latitude}?overview=full&geometries=geojson"
    val result = readGt(url) { JSONObject(it.bufferedReader().readText()) }.getJSONArray("routes").getJSONObject(0)
    val line = result.getJSONObject("geometry").getJSONArray("coordinates")
    val points = List(line.length()) { i ->
        val p = line.getJSONArray(i)
        GtPoint(p.getDouble(1),p.getDouble(0))
    }
    require(points.size >= 2)
    return GtTrip(points, "${end.getAddressLine(0) ?: address} · %.1f km · %d min".format(
        result.getDouble("distance") / 1000, ceil(result.getDouble("duration") / 60).toInt()))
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
    val position = gps()
    var last by remember { mutableStateOf<GtPoint?>(null) }
    LaunchedEffect(position) { position?.let { last = it } }
    val center = position ?: last ?: trip?.path?.firstOrNull() ?: sample
    var z by remember { mutableStateOf(13) }
    val x = center.x(z)
    val y = center.y(z)
    val tiles = remember { mutableStateMapOf<String,ImageBitmap>() }
    var missing by remember { mutableStateOf(false) }
    val coords = remember(z,x.toInt(),y.toInt()) {
        (0..8).map { (it % 3 - 1 + x.toInt()) to (it / 3 - 1 + y.toInt()) }
            .sortedBy { abs(it.first-x.toInt()) + abs(it.second-y.toInt()) }
            .associateWith { gtTile(z,it.first,it.second) }
    }
    LaunchedEffect(coords) {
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
        Canvas(Modifier.fillMaxSize()) {
            val side = ceil(max(size.width,size.height)/2).toInt().coerceAtLeast(1)
            fun pt(a: Double,b: Double) = Offset(size.width/2 + ((a-x)*side).toFloat(),size.height/2 + ((b-y)*side).toFloat())
            coords.forEach { (ij,url) ->
                val o = pt(ij.first.toDouble(),ij.second.toDouble())
                tiles[url]?.let { drawImage(it,dstOffset=androidx.compose.ui.unit.IntOffset(o.x.roundToInt(),o.y.roundToInt()),
                    dstSize=androidx.compose.ui.unit.IntSize(side,side)) }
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
                drawCircle(Color.White,11.dp.toPx())
                drawCircle(Color(0xff006aff),8.dp.toPx())
            }
        }
        Column(Modifier.fillMaxWidth().background(Color(0xdf0b1522)).padding(6.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("GT NAV",Modifier.weight(1f),color=Color(0xffff4781))
                if (parked) TextButton(onClick={ z = if(z==13) 16 else 13 }) {
                    Text(if(z==13) "Luchtfoto" else "Satelliet",color=Color.White)
                }
                TextButton(onClick=exit) { Text("Sluit",color=Color.White) }
            }
            if (parked && onTrip != null && !editing) {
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
            trip?.let { Text(it.label,color=Color.White,maxLines=2) }
            if(missing) Text("Kaart deels niet beschikbaar",color=Color.Yellow)
        }
        Text((if(z==13) "Sentinel-2 cloudless • s2maps.eu © EOX IT Services GmbH • modified Copernicus 2016–17 • CC BY 4.0" else "Orthofoto © Digitaal Vlaanderen") +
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
                if(origin!=null && !busy) {
                    busy=true
                    error=false
                    scope.launch {
                        try {
                            val route=withTimeout(20000) { withContext(Dispatchers.IO) { plan(ctx,origin,query.trim()) } }
                            accept(route)
                        } catch (_: Exception) {
                            error=true
                            delay(1100)
                        } finally { busy=false }
                    }
                }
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
