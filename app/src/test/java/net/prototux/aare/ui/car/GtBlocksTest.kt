package net.prototux.aare.ui.car
import jokke.map.GtVector
import org.junit.Assert.*
import org.junit.Test

class GtBlocksTest {
    @Test fun contourAndHeight() {
        val shape=GtVector.Shape.newBuilder().setKind(3).addTags(0).addTags(0)
            .addAllCommands(listOf(9,20,20,26,20,0,0,20,19,0,15)).build()
        val layer=GtVector.Layer.newBuilder().setName("building").addKeys("render_height")
            .addValues(GtVector.Attribute.newBuilder().setInteger(12)).addShapes(shape.toByteString())
        val data=GtVector.Scene.newBuilder().addLayers(layer).build().toByteArray()
        val p=GtPoint(51.32,4.94)
        val block=decodeBlocks(blockArea(p).first(),data).single()
        assertEquals(12.0,block.height,0.001)
        assertEquals(5,block.ring.size)
        assertEquals(block.ring.first(),block.ring.last())
        assertTrue(block.ring[1].lon>block.ring[0].lon)
        assertTrue(block.ring[2].lat<block.ring[1].lat)
    }
    @Test fun denseDistrictRetainsLastBuilding() {
        val shape=GtVector.Shape.newBuilder().setKind(3)
            .addAllCommands(listOf(9,20,20,26,20,0,0,20,19,0,15)).build().toByteString()
        val layer=GtVector.Layer.newBuilder().setName("building")
        repeat(27501) { layer.addShapes(shape) }
        val data=GtVector.Scene.newBuilder().addLayers(layer).build().toByteArray()
        assertEquals(27501,decodeBlocks(BlockTile(8400,5500),data).size)
    }
    @Test fun nearPlane() {
        assertEquals(EyePoint(1.0,1.0),clipNear(EyePoint(-1.0,-1.0),EyePoint(3.0,3.0)))
        assertEquals(4,blockArea(GtPoint(0.0,0.0)).size)
    }
}