package com.localstream.server.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.localstream.server.data.AppState
import com.localstream.server.data.ServerSettings
import com.localstream.server.service.ServerStatus
import com.localstream.server.service.StreamingService
import com.localstream.server.util.NetworkAddressInfo
import com.localstream.server.util.NetworkUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class StreamingViewModel(application: Application) : AndroidViewModel(application) {

    val status: StateFlow<ServerStatus> = StreamingService.status
    val settings = AppState.settings
    val files = AppState.files
    val scanning = AppState.scanning
    val folderName = AppState.folderName
    val logs = AppState.logs
    val devices = AppState.sessions.devices

    private val _addresses = MutableStateFlow<List<NetworkAddressInfo>>(emptyList())
    val addresses: StateFlow<List<NetworkAddressInfo>> = _addresses.asStateFlow()

    private val gson = Gson()

    /** The hotspot can be switched on at any time, so the screen asks again while it is shown. */
    fun refreshAddresses() {
        viewModelScope.launch {
            _addresses.value = withContext(Dispatchers.IO) { NetworkUtils.getAvailableNetworkAddresses() }
        }
    }

    fun toggleServer() {
        val context = getApplication<Application>()
        when (status.value) {
            is ServerStatus.Running, ServerStatus.Starting -> StreamingService.stop(context)
            else -> {
                refreshAddresses()
                StreamingService.start(context)
            }
        }
    }

    /** Switches the server on if it is off, so a link made now plays at once. */
    fun startServerIfOff() {
        when (status.value) {
            is ServerStatus.Running, ServerStatus.Starting -> refreshAddresses()
            else -> toggleServer()
        }
    }

    fun update(transform: (ServerSettings) -> ServerSettings) = AppState.update(transform)

    fun setUseHttps(enabled: Boolean) {
        AppState.update { it.copy(useHttps = enabled) }
        val current = status.value
        if (current is ServerStatus.Running || current == ServerStatus.Starting) {
            StreamingService.restart(getApplication())
        }
    }

    fun regeneratePin() = AppState.update { it.copy(pin = AppState.newPin()) }

    fun chooseFolder(folder: Uri) = AppState.chooseFolder(getApplication(), folder)

    fun rescan() = AppState.rescan(getApplication())

    fun onQrCodeScanned(contents: String): String {
        return try {
            val token: String
            val clientName: String
            if (contents.startsWith("localstream://auth")) {
                val uri = Uri.parse(contents)
                token = uri.getQueryParameter("token") ?: ""
                clientName = uri.getQueryParameter("client") ?: "Laptop"
            } else if (contents.trim().startsWith("{")) {
                val map = gson.fromJson(contents, Map::class.java)
                token = map["token"]?.toString() ?: ""
                clientName = map["client"]?.toString() ?: "Laptop"
            } else {
                token = contents.trim()
                clientName = "Device ${token.take(6)}"
            }
            if (token.length < 8) {
                "That QR code does not contain a session token"
            } else {
                AppState.sessions.authorize(token, clientName)
                AppState.log("Paired with $clientName")
                "Paired with $clientName"
            }
        } catch (e: Exception) {
            "Could not read that QR code: ${e.message}"
        }
    }

    /** Returns false when the token is too short to be one a laptop made. */
    fun authorizeManualToken(token: String, clientName: String): Boolean {
        if (token.trim().length < 8) return false
        val name = clientName.ifBlank { "Laptop" }
        AppState.sessions.authorize(token.trim(), name)
        AppState.log("Paired with $name")
        return true
    }

    fun revokeDevice(token: String) {
        AppState.sessions.revoke(token)?.let { AppState.log("Removed ${it.clientName}") }
    }
}
