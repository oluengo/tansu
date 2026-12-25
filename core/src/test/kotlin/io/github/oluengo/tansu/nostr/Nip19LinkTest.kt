package io.github.oluengo.tansu.nostr

import org.junit.Assert.assertEquals
import org.junit.Test

/** TAN-010: los mismos enlaces que la web (nostr-tools 2.25). */
class Nip19LinkTest {
    private val id = "ab".repeat(32); private val pk = "cd".repeat(32)

    @Test fun igualQueNostrTools() {
        assertEquals(
            "nevent1qvzqqqqqqypzpnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumnwdqyxhwumn8ghj7mn0wvhxcmmvqy28wumn8ghj7un9d3shjtnyv9kh2uewd9hsqg9t4w46h2at4w46h2at4w46h2at4w46h2at4w46h2at4w46h2at4vtyulr3",
            Nip19.nevent(id, pk, 1, listOf("wss://nos.lol", "wss://relay.damus.io")),
        )
        assertEquals("naddr1qvzqqqr4gupzpnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumnwdqyxhwumn8ghj7mn0wvhxcmmvqqr8yetvv9uhxhlqtta", Nip19.naddr(30023, pk, "relays", listOf("wss://nos.lol")))
        assertEquals("nprofile1qyxhwumn8ghj7mn0wvhxcmmvqqsvmnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumnwdehxumngdn6q0w", Nip19.nprofile(pk, listOf("wss://nos.lol")))
    }

    /** Etiquetas «p» mal formadas (de otras apps) y eventos rotos: nunca hacen fallar a Tansu. */
    @Test fun nadaMalFormadoFalla() {
        assertEquals(false, Nip19.isHex64("npub1xyz"))
        assertEquals(false, Nip19.isHex64("zz".repeat(32)))
        assertEquals("npub1xyz", Nip19.hexToNpub("npub1xyz"))
        assertEquals("zzzzzzzzzzzz", Nip19.shortNpub("zz".repeat(32)))
        assertEquals("?", Nip19.shortNpub(""))
        assertEquals(Nip19.hexToNpub(pk), Nip19.hexToNpub(pk.uppercase()))
        val e = Event(id = "", pubkey = "xx", createdAt = 1, kind = 1, tags = emptyList(), content = "", sig = "")
        val ok = EventSigning.computeId("zz".repeat(32), 1, 1, emptyList(), "")
        assertEquals(false, EventSigning.verify(e))
        assertEquals(false, EventSigning.verify(e.copy(id = ok, pubkey = "zz".repeat(32), sig = "00")))
    }
}
