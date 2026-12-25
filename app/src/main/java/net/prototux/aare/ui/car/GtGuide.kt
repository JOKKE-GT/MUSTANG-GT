package net.prototux.aare.ui.car

import kotlin.math.*

internal data class GtTurn(val at: Double, val instruction: String, val road: String = "")
internal data class GtMatch(val along: Double, val gap: Double)
internal fun gtInstruction(type: String, modifier: String, exit: Int, road: String): String {
    if(type=="arrive") return "Bestemming"
    val way = when(modifier) {
        "left" -> "links"
        "right" -> "rechts"
        "slight left" -> "schuin links"
        "slight right" -> "schuin rechts"
        "sharp left" -> "scherp links"
        "sharp right" -> "scherp rechts"
        "straight" -> "rechtdoor"
        else -> ""
    }
    val verb = when {
        modifier=="uturn" -> "Keer om"
        type=="roundabout" || type=="rotary" -> if(exit>0) "Rotonde, afrit $exit" else "Volg de rotonde"
        type.startsWith("exit ") -> "Verlaat de rotonde"
        type=="off ramp" -> "Neem de afrit $way"
        type=="on ramp" -> "Neem de oprit $way"
        type=="merge" -> "Voeg in $way"
        type=="fork" -> "Splitsing, $way"
        way.isEmpty() -> "Volg de weg"
        else -> "Ga $way"
    }
    return verb.trim() + if(road.isBlank()) "" else " · $road"
}

internal class GtTrack(val points: List<GtPoint>) {
    private val distances = DoubleArray(points.size)
    init {
        require(points.size>=2)
        for(i in 1..points.lastIndex) {
            val a=points[i-1]
            val b=points[i]
            distances[i]=distances[i-1]+111195*hypot(a.lat-b.lat,(a.lon-b.lon)*cos(Math.toRadians(a.lat)))
        }
    }
    val length get()=distances.last()
    fun point(m: Double): GtPoint {
        val at=m.coerceIn(0.0,length)
        val index=distances.binarySearch(at)
        if(index>=0) return points[index]
        val i=-index-1
        val f=(at-distances[i-1])/(distances[i]-distances[i-1])
        val a=points[i-1]
        val b=points[i]
        return GtPoint(a.lat+(b.lat-a.lat)*f,a.lon+(b.lon-a.lon)*f)
    }
    fun match(p: GtPoint, previous: Double?=null): GtMatch {
        val k=cos(Math.toRadians(p.lat))
        var best=GtMatch(0.0,Double.POSITIVE_INFINITY)
        var score=Double.POSITIVE_INFINITY
        for(i in 1..points.lastIndex) {
            val a=points[i-1]
            val b=points[i]
            val dx=(b.lon-a.lon)*k
            val dy=b.lat-a.lat
            val x=(p.lon-a.lon)*k
            val y=p.lat-a.lat
            val t=((x*dx+y*dy)/(dx*dx+dy*dy).coerceAtLeast(1e-22)).coerceIn(0.0,1.0)
            val gap=hypot(x-t*dx,y-t*dy)*111195
            val along=distances[i-1]+t*(distances[i]-distances[i-1])
            val cost=gap+if(previous==null) 0.0 else min(40.0,abs(along-previous)*0.02)
            if(cost<score) { score=cost; best=GtMatch(along,gap) }
        }
        return best
    }
}
internal fun gtRecent(address: String, old: List<String>) =
    (listOf(address.trim())+old.filterNot { it.equals(address.trim(),true) }).filter { it.isNotBlank() }.take(12)

internal fun gtHeading(a: GtPoint, b: GtPoint): Double =
    (Math.toDegrees(atan2(b.x(16)-a.x(16),a.y(16)-b.y(16)))+360)%360

internal fun gtZoom(base: Int, meters: Int, following: Boolean): Int =
    if (!following || base==13 || meters !in 1..220) base else min(18,base+1)

internal fun gtSymbol(instruction: String) = when {
    instruction.startsWith("Bestemming") -> "⚑"
    instruction.startsWith("Rotonde") -> "↺"
    instruction.startsWith("Keer") -> "↶"
    "links" in instruction.substringBefore(" · ") -> "←"
    "rechts" in instruction.substringBefore(" · ") -> "→"
    else -> "↑"
}

internal class GtSpeechGate {
    private val said = mutableSetOf<GtTurn>()
    private var last: Long? = null
    fun due(turn: GtTurn, meters: Int, now: Long): Boolean {
        if(turn in said || meters !in 5..250 || turn.instruction.startsWith("Ga rechtdoor") ||
            turn.instruction.startsWith("Volg de weg")) return false
        return last?.let { now-it >= 10000L } ?: true
    }
    fun mark(turn: GtTurn, now: Long) { said += turn; last=now }
}
internal fun gtMagnify(z: Int, meters: Int, follow: Boolean): Float {
    if(gtZoom(z,meters,follow)==z) return 1f
    return 1f+0.38f*((220-meters)/150f).coerceIn(0f,1f)
}
