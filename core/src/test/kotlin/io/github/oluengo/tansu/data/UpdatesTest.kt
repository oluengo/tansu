package io.github.oluengo.tansu.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdatesTest {
    @Test fun versiones() {
        assertTrue(Updates.newer("0.5.0", "0.4.0")); assertFalse(Updates.newer("0.4.0", "0.4.0")); assertFalse(Updates.newer("0.3.9", "0.4.0"))
        assertTrue(Updates.newer("0.10.0", "0.9.9")); assertTrue(Updates.newer("0.5.0-beta.13", "0.5.0-beta.12"))
        assertTrue(Updates.newer("0.5.0", "0.5.0-beta.40")); assertFalse(Updates.newer("0.5.0-beta.1", "0.5.0"))
        assertTrue(Updates.newer("0.5.1", "0.5.0-debug")); assertFalse(Updates.newer("rara", "0.4.0"))
    }

    @Test fun releasesDeGithub() {
        val st = Updates.parse("""{"tag_name":"v0.5.0","name":"Tansu 0.5.0","html_url":"https://github.com/oluengo/tansu/releases/tag/v0.5.0"}""", beta = false)!!
        assertEquals("0.5.0", st.version); assertTrue(st.url.endsWith("v0.5.0"))
        assertEquals("0.5.0-beta.3", Updates.parse("""{"tag_name":"tansu-beta","name":"Tansu Beta 0.5.0-beta.3","html_url":"u"}""", beta = true)!!.version)
        assertNull(Updates.parse("""{"tag_name":"tansu-beta","name":"x","html_url":"u"}""", beta = false))
        assertNull(Updates.parse("nada", beta = false))
    }

    @Test fun unaVezAlDia() {
        assertFalse(Updates.due(false, 0, 10 * Updates.DAY_MS))
        assertTrue(Updates.due(true, 0, Updates.DAY_MS)); assertFalse(Updates.due(true, Updates.DAY_MS, Updates.DAY_MS + 1000))
    }
}
