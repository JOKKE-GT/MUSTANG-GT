package net.prototux.aare.ui.car

import androidx.compose.runtime.*
import jokke.map.GtVector
import kotlinx.coroutines.*
import kotlin.math.*
import org.json.JSONObject

internal data class BlockTile(val x:Int,val y:Int)
internal data class GtBlock(val ring:List<GtPoint>,val height:Double,val base:Double)
internal data class GtDistrict(val buildings:List<GtBlock>,val note:String)

private fun GtVector.Attribute.number()=when {
    hasDecimal()-> decimal.toDouble()
    hasReal()-> real
    hasInteger()-> integer.toDouble()
    hasPositive()-> positive.toDouble()
    hasSigned()-> signed.toDouble()
    hasFlag()-> if(flag) 1.0 else 0.0
    text=="true" -> 1.0
    else -> text.toDoubleOrNull() ?: 0.0
}
internal fun decodeBlocks(tile:BlockTile, data:ByteArray):List<GtBlock> {
    val layer=GtVector.Scene.parseFrom(data).layersList.firstOrNull { it.name=="building" } ?: return emptyList()
    val out=ArrayList<GtBlock>()
    val extent=layer.extent.toDouble()
    require(extent in 1.0..65536.0)
    var budget=500000
    for(raw in layer.shapesList) {
        if(budget<=0) break
        val f=GtVector.Shape.parseFrom(raw)
        if(f.kind!=3 || f.commandsCount>16000) continue
        fun property(key:String):Double? {
            for(i in 0 until f.tagsCount-1 step 2) {
                if(layer.keysList.getOrNull(f.getTags(i))==key)
                    return layer.valuesList.getOrNull(f.getTags(i+1))?.number()
            }
            return null
        }
        if(property("hide_3d")==1.0) continue
        val h=property("render_height") ?: 5.0
        val base=property("render_min_height") ?: 0.0
        if(h !in 1.0..400.0 || base !in 0.0..h || base>=h) continue
        var x=0
        var y=0
        var i=0
        val ring=ArrayList<GtPoint>()
        fun delta():Int {
            val v=f.getCommands(i++)
            return (v ushr 1) xor -(v and 1)
        }
        while(i<f.commandsCount) {
            val command=f.getCommands(i++)
            val count=command ushr 3
            if(count==0) break
            when(command and 7) {
                1,2 -> {
                    if(count>(f.commandsCount-i)/2) break
                    repeat(count) {
                        x+=delta()
                        y+=delta()
                        val lat=Math.toDegrees(atan(sinh(PI*(1-2*(tile.y+y/extent)/16384))))
                        ring.add(GtPoint(lat,(tile.x+x/extent)/16384*360-180))
                        budget--
                    }
                }
                7 -> {
                    if(ring.size>=3) out.add(GtBlock(ring.toList()+ring.first(),h,base))
                    ring.clear()
                }
                else -> break
            }
        }
    }
    return out
}

internal fun blockArea(p:GtPoint):List<BlockTile> {
    val x=p.x(14)
    val y=p.y(14)
    val r=0.16
    return ((x-r).toInt()..(x+r).toInt()).flatMap { a ->
        ((y-r).toInt()..(y+r).toInt()).map { b -> BlockTile(a,b) }
    }.sortedBy { hypot(it.x+0.5-x,it.y+0.5-y) }
}
private fun template():String {
    val pattern=readGt("https://tiles.openfreemap.org/planet") {
        JSONObject(it.bufferedReader().readText()).getJSONArray("tiles").getString(0)
    }
    require(pattern.startsWith("https://tiles.openfreemap.org/") && "{z}" in pattern)
    return pattern
}
private fun loadBlocks(key:BlockTile, pattern:String):List<GtBlock> {
    val url=pattern.replace("{z}","14").replace("{x}",key.x.toString()).replace("{y}",key.y.toString())
    return readGt(url) { stream ->
        val input=stream.buffered()
        input.mark(2)
        val compressed=input.read()==31 && input.read()==139
        input.reset()
        val src=if(compressed) java.util.zip.GZIPInputStream(input) else input
        val bytes=java.io.ByteArrayOutputStream()
        val buf=ByteArray(8192)
        while(true) {
            val n=src.read(buf)
            if(n<0) break
            require(bytes.size()+n<=6000000)
            bytes.write(buf,0,n)
        }
        decodeBlocks(key,bytes.toByteArray())
    }
}
@Composable
internal fun district(p:GtPoint):GtDistrict {
    val area=blockArea(p)
    val memory=remember { android.util.LruCache<BlockTile,List<GtBlock>>(4) }
    var pattern by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf(GtDistrict(emptyList(),"Gebouwen laden…")) }
    LaunchedEffect(area) {
        var failed=false
        val buildings=ArrayList<GtBlock>()
        for(key in area) {
            try {
                val url=pattern ?: withContext(Dispatchers.IO) { template() }.also { pattern=it }
                val blocks=memory.get(key) ?: withContext(Dispatchers.IO) { loadBlocks(key,url) }.also { memory.put(key,it) }
                buildings.addAll(blocks)
            } catch(e:CancellationException) { throw e }
            catch(_:Exception) { failed=true }
        }
        result=GtDistrict(buildings,when {
            failed -> "Gebouwen deels of niet beschikbaar"
            buildings.isEmpty() -> "Geen gebouwen in dit kaartgebied"
            else -> "Hoogtes geschat"
        })
    }
    return result
}
