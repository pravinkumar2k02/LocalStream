package com.localstream.server

import com.localstream.server.data.ServerSettings
import com.localstream.server.model.MediaFile
import com.localstream.server.util.NetworkAddressInfo
import com.localstream.server.util.StreamLinks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamLinksTest {

    private val file = MediaFile(id = "7", name = "Film.mp4", mimeType = "video/mp4", size = 10)
    private val wifi = NetworkAddressInfo("wlan0", "Wi-Fi (wlan0)", "192.168.1.20", isHotspot = false)
    private val hotspot = NetworkAddressInfo("ap0", "Device Hotspot (ap0)", "192.168.43.1", isHotspot = true)

    @Test fun `no link is made while the PIN is off`() {
        val settings = ServerSettings(pinAuthEnabled = false, pin = "1234")
        assertTrue(StreamLinks.forFile(file, settings, 8443, listOf(wifi)).isEmpty())
    }

    @Test fun `with the PIN on, the link is the stream address with the PIN in it`() {
        val settings = ServerSettings(useHttps = true, pinAuthEnabled = true, pin = "4821")

        val links = StreamLinks.forFile(file, settings, 8443, listOf(wifi))

        assertEquals(1, links.size)
        assertEquals("Wi-Fi (wlan0)", links[0].label)
        assertEquals("https://192.168.1.20:8443/stream/7?pin=4821", links[0].url)
    }

    @Test fun `plain HTTP and the port in use are respected, with a link for each address`() {
        val settings = ServerSettings(useHttps = false, pinAuthEnabled = true, pin = "0042")

        val links = StreamLinks.forFile(file, settings, 8081, listOf(hotspot, wifi))

        assertEquals(
            listOf(
                "http://192.168.43.1:8081/stream/7?pin=0042",
                "http://192.168.1.20:8081/stream/7?pin=0042"
            ),
            links.map { it.url }
        )
    }

    @Test fun `without a reported address the default hotspot address is used`() {
        val settings = ServerSettings(pinAuthEnabled = true, pin = "1111")

        val links = StreamLinks.forFile(file, settings, 8443, emptyList())

        assertEquals("https://192.168.43.1:8443/stream/7?pin=1111", links.single().url)
    }

    @Test fun `an unusual file id cannot break the address`() {
        val odd = file.copy(id = "a b&c")
        val settings = ServerSettings(pinAuthEnabled = true, pin = "1234")

        val url = StreamLinks.forFile(odd, settings, 8443, listOf(wifi)).single().url

        assertEquals("https://192.168.1.20:8443/stream/a+b%26c?pin=1234", url)
    }
}
