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
}
