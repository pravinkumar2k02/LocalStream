package com.localstream.server.util

import com.localstream.server.data.ServerSettings
import com.localstream.server.model.MediaFile
import java.net.URLEncoder

/** A link to one shared file, and the network it is for. */
data class StreamLink(val label: String, val url: String)

object StreamLinks {

    /** Used when the phone reports no address, as on the server screen. */
    const val DEFAULT_HOTSPOT_ADDRESS = "192.168.43.1"

    /**
     * Links that play [file] from another device, one for each address of this phone.
     *
     * Empty unless the 4-digit PIN is switched on: the link carries the PIN, so with the PIN off
     * there is nothing the link could unlock.
     */
    fun forFile(
        file: MediaFile,
        settings: ServerSettings,
        port: Int,
        addresses: List<NetworkAddressInfo>
    ): List<StreamLink> {
        if (!settings.pinAuthEnabled || settings.pin.isBlank()) return emptyList()
        val scheme = if (settings.useHttps) "https" else "http"
        val hosts = addresses.ifEmpty {
            listOf(NetworkAddressInfo("", "Default hotspot address", DEFAULT_HOTSPOT_ADDRESS, isHotspot = true))
        }
        val path = "/stream/${encode(file.id)}?pin=${encode(settings.pin)}"
        return hosts.map { StreamLink(it.displayName, "$scheme://${it.ipAddress}:$port$path") }
    }

    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8")
}
