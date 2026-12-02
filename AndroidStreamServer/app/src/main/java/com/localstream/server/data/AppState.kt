package com.localstream.server.data

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import com.localstream.server.model.MediaFile
import com.localstream.server.server.AccessRules
import com.localstream.server.server.SessionStore
import com.localstream.server.service.StreamingService
import com.localstream.server.util.StorageHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class ServerSettings(
    val useHttps: Boolean = true,
    val pinAuthEnabled: Boolean = false,
    val pin: String = "",
    val requestsPerSecond: Int = 30,
    val maxFailedAttempts: Int = 5,
    val folderUri: String? = null,
    val themeMode: ThemeMode = ThemeMode.SYSTEM
) {
    val port: Int get() = if (useHttps) 8443 else 8080
    val accessRules get() = AccessRules(pin, pinAuthEnabled, requestsPerSecond, maxFailedAttempts)
}

/**
 * Settings, paired laptops, the shared folder and the activity log. Shared by the screens and
 * the streaming service, and saved so nothing has to be set up again after a restart.
 */
object AppState {
    private const val TAG = "AppState"
    private const val MAX_LOG_LINES = 60

    private lateinit var prefs: SharedPreferences
    lateinit var sessions: SessionStore
        private set

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var scanJob: Job? = null

    private val _settings = MutableStateFlow(ServerSettings())
    val settings: StateFlow<ServerSettings> = _settings.asStateFlow()

    private val _files = MutableStateFlow<List<MediaFile>>(emptyList())
    val files: StateFlow<List<MediaFile>> = _files.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _folderName = MutableStateFlow<String?>(null)
    val folderName: StateFlow<String?> = _folderName.asStateFlow()

    private val _logs = MutableStateFlow<List<String>>(emptyList())
    val logs: StateFlow<List<String>> = _logs.asStateFlow()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("local_stream", Context.MODE_PRIVATE)
        _settings.value = load()
        save(_settings.value)
        sessions = SessionStore(prefs.getString("devices", null)) { prefs.edit().putString("devices", it).apply() }

        val folder = _settings.value.folderUri?.let(Uri::parse)
        val stillAllowed = folder != null &&
            context.contentResolver.persistedUriPermissions.any { it.uri == folder && it.isReadPermission }
        if (folder != null && stillAllowed) {
            _folderName.value = displayName(folder)
            rescan(context.applicationContext)
        }
    }

    fun update(transform: (ServerSettings) -> ServerSettings) {
        val updated = transform(_settings.value)
        _settings.value = updated
        save(updated)
        StreamingService.updateRules(updated.accessRules)
    }

    fun newPin(): String = (1000..9999).random().toString()

    fun chooseFolder(context: Context, folder: Uri) {
        StorageHelper.takePersistablePermissions(context, folder)
        update { it.copy(folderUri = folder.toString()) }
        _folderName.value = displayName(folder)
        _files.value = emptyList()
        rescan(context.applicationContext)
    }

    fun rescan(context: Context) {
        val folder = _settings.value.folderUri?.let(Uri::parse) ?: return
        scanJob?.cancel()
        scanJob = scope.launch {
            _scanning.value = true
            val found = try {
                StorageHelper.scanFolder(context, folder)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Could not read the folder", e)
                log("Could not read the folder: ${e.message}")
                emptyList()
            }
            withContext(Dispatchers.Main) {
                _files.value = found
                _scanning.value = false
                StreamingService.updateFiles(found)
            }
        }
    }

    fun log(message: String) {
        _logs.update { (it + message).takeLast(MAX_LOG_LINES) }
    }

    private fun displayName(folder: Uri): String = runCatching {
        DocumentsContract.getTreeDocumentId(folder).substringAfterLast(':').substringAfterLast('/')
    }.getOrNull()?.ifBlank { "Internal storage" } ?: "Selected folder"

    private fun load(): ServerSettings {
        val defaults = ServerSettings()
        return ServerSettings(
            useHttps = prefs.getBoolean("https", defaults.useHttps),
            pinAuthEnabled = prefs.getBoolean("pin_enabled", defaults.pinAuthEnabled),
            pin = prefs.getString("pin", null) ?: newPin(),
            requestsPerSecond = prefs.getInt("rate_limit", defaults.requestsPerSecond),
            maxFailedAttempts = prefs.getInt("max_failed", defaults.maxFailedAttempts),
            folderUri = prefs.getString("folder", null),
            themeMode = ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: defaults.themeMode
        )
    }

    private fun save(s: ServerSettings) {
        prefs.edit()
            .putBoolean("https", s.useHttps)
            .putBoolean("pin_enabled", s.pinAuthEnabled)
            .putString("pin", s.pin)
            .putInt("rate_limit", s.requestsPerSecond)
            .putInt("max_failed", s.maxFailedAttempts)
            .putString("folder", s.folderUri)
            .putString("theme", s.themeMode.name)
            .apply()
    }
}
