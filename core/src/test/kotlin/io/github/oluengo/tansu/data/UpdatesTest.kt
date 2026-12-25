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

    // Actualizar dentro de la app (Oscar, 25-12-2026): el APK de su canal, con tamaño y SHA-256 de GitHub
    @Test fun apkDeLaRelease() {
        val sha = "b0d2db5c42d463c67e65f317ad4176edd4022bfc1ea6ca223e75531cdfe21544"
        val st = Updates.parse("""{"tag_name":"v0.5.2","html_url":"https://github.com/oluengo/tansu/releases/tag/v0.5.2","assets":[
            {"name":"tansu-0.5.2-debug.apk","browser_download_url":"https://github.com/oluengo/tansu/releases/download/v0.5.2/tansu-0.5.2-debug.apk","size":9},
            {"name":"tansu-0.5.2.apk","browser_download_url":"https://github.com/oluengo/tansu/releases/download/v0.5.2/tansu-0.5.2.apk","size":2516763,"digest":"sha256:$sha"}]}""", beta = false)!!
        assertEquals("https://github.com/oluengo/tansu/releases/download/v0.5.2/tansu-0.5.2.apk", st.apk); assertEquals(2516763L, st.size); assertEquals(sha, st.sha256)
        // La beta solo coge el APK de la beta
        val b = Updates.parse("""{"tag_name":"tansu-beta","name":"Tansu Beta 0.5.3-beta.1","html_url":"u","assets":[
            {"name":"tansu-0.5.3-beta.1.apk","browser_download_url":"https://github.com/oluengo/tansu/releases/download/tansu-beta/tansu-0.5.3-beta.1.apk"},
            {"name":"tansu-beta-0.5.3-beta.1.apk","browser_download_url":"https://github.com/oluengo/tansu/releases/download/tansu-beta/tansu-beta-0.5.3-beta.1.apk"}]}""", beta = true)!!
        assertTrue(b.apk!!.endsWith("/tansu-beta-0.5.3-beta.1.apk")); assertNull(b.sha256)
        // De otro sitio que no sea GitHub, no
        assertNull(Updates.parse("""{"tag_name":"v0.5.2","html_url":"u","assets":[{"name":"tansu-0.5.2.apk","browser_download_url":"https://example.com/tansu-0.5.2.apk"}]}""", beta = false)!!.apk)
    }

    @Test fun firma() {
        assertTrue(Updates.signatureOk(setOf("aa"), setOf("aa")))
        assertFalse(Updates.signatureOk(setOf("aa"), setOf("bb")))
        assertFalse(Updates.signatureOk(setOf("aa"), emptySet())); assertFalse(Updates.signatureOk(emptySet(), emptySet()))
        assertTrue(Updates.digestOk(null, "x")); assertTrue(Updates.digestOk("AB", "ab")); assertFalse(Updates.digestOk("ab", "cd"))
    }
}
