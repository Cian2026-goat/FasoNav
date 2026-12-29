package com.fasonav.app.routing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class GraphCatalogTest {

    private fun gz(json: String): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        GZIPOutputStream(out).use { it.write(json.toByteArray()) }
        return ByteArrayInputStream(out.toByteArray())
    }

    private val ouaga = GraphBounds(12.34, -1.56, 12.42, -1.47)
    private val pouytenga = GraphBounds(12.20, -0.47, 12.29, -0.38)
    private val entries = listOf("ouaga" to ouaga, "pouytenga" to pouytenga)

    @Test
    fun readsTheBoundingBoxFromTheStartOfTheFile() {
        val bounds = GraphCatalog.peekBounds(
            gz("""{"format_version":1,"bbox":[12.34,-1.56,12.42,-1.47],"classes":["a"],"nodes":[]}""")
        )
        assertNotNull(bounds)
        assertEquals(12.34, bounds!!.south, 1e-9)
        assertEquals(-1.47, bounds.east, 1e-9)
    }

    @Test
    fun graphWithoutBoundingBoxIsIgnored() {
        assertNull(GraphCatalog.peekBounds(gz("""{"format_version":1,"bbox":null,"nodes":[]}""")))
    }

    @Test
    fun picksTheGraphThatContainsThePosition() {
        assertEquals("pouytenga", GraphCatalog.pick(entries, 12.24684, -0.42264))
        assertEquals("ouaga", GraphCatalog.pick(entries, 12.37872, -1.50405))
    }

    @Test
    fun refusesWhenNoGraphIsCloseEnough() {
        assertNull(GraphCatalog.pick(entries, 11.18, -4.29)) // Bobo-Dioulasso
        assertNull(GraphCatalog.pick(emptyList<Pair<String, GraphBounds>>(), 12.0, -1.0))
    }

    @Test
    fun acceptsAPositionJustOutsideTheEdge() {
        val justWest = ouaga.west - 0.005 // about 550 m outside
        assertEquals("ouaga", GraphCatalog.pick(entries, 12.38, justWest))
        assertTrue(ouaga.distanceM(12.38, justWest) in 300.0..800.0)
    }
}
