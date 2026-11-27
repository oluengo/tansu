package io.github.oluengo.tansu.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DiffTest {
    @Test fun campos() {
        val f = Diff.fields("""{"tema":"claro","lista":[1,2],"x":{"a":1}}""", """{"tema":"oscuro","lista":[1,2,3],"y":true}""")!!
        assertEquals(Diff.Field("tema", Diff.Kind.CHANGED, "claro", "oscuro"), f.first { it.path == "tema" })
        assertEquals(Diff.Kind.REMOVED, f.first { it.path == "x.a" }.kind)
        assertEquals(Diff.Field("lista[2]", Diff.Kind.ADDED, null, "3"), f.first { it.path == "lista[2]" })
        assertEquals("true", f.first { it.path == "y" }.after)
        assertNull(Diff.fields("no", "{}"))
        assertTrue(Diff.fields("""{"a":1}""", """{"a":1}""")!!.isEmpty())
    }

    @Test fun lineas() {
        val a = (1..20).joinToString("\n") { "l$it" }
        val b = a.replace("l10", "diez").replace("l20", "l20\nnueva")
        val d = Diff.lines(a, b)
        assertTrue(d.any { it.op == '-' && it.text == "l10" } && d.any { it.op == '+' && it.text == "diez" })
        assertTrue(d.any { it.op == '+' && it.text == "nueva" })
        assertEquals('…', d.first().op)                     // las primeras líneas iguales se omiten
        assertTrue(d.none { it.text == "l1" })
        assertTrue(Diff.lines("igual", "igual").isEmpty())
    }
}
