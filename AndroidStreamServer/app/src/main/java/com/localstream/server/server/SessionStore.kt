package com.localstream.server.server

import com.google.gson.Gson
import com.localstream.server.model.DeviceSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * The paired laptops. They are kept whether or not the server is running, and saved so that a
 * paired laptop stays paired after the app restarts.
 */
class SessionStore(saved: String?, private val persist: (String) -> Unit) {

    private val gson = Gson()
    private val sessions = ConcurrentHashMap<String, DeviceSession>()
    private val _devices = MutableStateFlow<List<DeviceSession>>(emptyList())
    val devices: StateFlow<List<DeviceSession>> = _devices.asStateFlow()

    init {
        runCatching { gson.fromJson(saved, Array<DeviceSession>::class.java) }
            .getOrNull()
            ?.forEach { sessions[it.token] = it }
        publish()
    }

    val count: Int get() = sessions.size

    fun isAuthorized(token: String): Boolean = sessions.containsKey(token)

    fun authorize(token: String, clientName: String): DeviceSession {
        val session = DeviceSession(token = token, clientName = clientName)
        sessions[token] = session
        save()
        return session
    }

    fun revoke(token: String): DeviceSession? = sessions.remove(token)?.also { save() }

    fun seen(token: String, ipAddress: String) {
        val session = sessions[token] ?: return
        session.lastSeenAt = System.currentTimeMillis()
        // Saving on every request would write many times a second during playback
        if (session.ipAddress != ipAddress) {
            session.ipAddress = ipAddress
            save()
        }
    }

    @Synchronized
    private fun save() {
        publish()
        persist(gson.toJson(_devices.value))
    }

    private fun publish() {
        _devices.value = sessions.values.map { it.copy() }.sortedByDescending { it.authorizedAt }
    }
}
