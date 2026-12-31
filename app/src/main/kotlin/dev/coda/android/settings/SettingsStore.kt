package dev.coda.android.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.coda.android.ui.theme.AppThemePreset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * ReplayGain and the "Only complete albums" persistence (requirements 3a), in the app settings DataStore.
 * Reads and writes run off the main thread. The defaults (Off) hold until a saved choice is read; an explicit toggle
 * never loses to that read. [scope] must be a main-thread scope.
 */
class SettingsStore internal constructor(private val store: DataStore<Preferences>, private val scope: CoroutineScope) {
    constructor(context: Context, scope: CoroutineScope) : this(context.applicationContext.appSettings, scope)

    private val replayGain = MutableStateFlow(false)
    private var touched = false
    val replayGainEnabled: StateFlow<Boolean> = replayGain.asStateFlow()
    /** Offline, hide the albums with tracks missing on this phone. Off by default. */
    private val completeOnly = MutableStateFlow(false)
    private var completeOnlyTouched = false
    val completeAlbumsOnly: StateFlow<Boolean> = completeOnly.asStateFlow()

    private val syncUrl = MutableStateFlow("")
    private var syncUrlTouched = false
    val sessionSyncUrl: StateFlow<String> = syncUrl.asStateFlow()

    private val deviceName = MutableStateFlow(defaultDeviceName())
    private var deviceNameTouched = false
    val sessionDeviceName: StateFlow<String> = deviceName.asStateFlow()

    private val deviceId = MutableStateFlow("")
    val sessionDeviceId: StateFlow<String> = deviceId.asStateFlow()

    private val syncToken = MutableStateFlow("")
    private var syncTokenTouched = false
    val sessionToken: StateFlow<String> = syncToken.asStateFlow()

    private val themeFlow = MutableStateFlow(AppThemePreset.TOKYO_STORM)
    private var themeTouched = false
    val appTheme: StateFlow<AppThemePreset> = themeFlow.asStateFlow()

    init {
        scope.launch {
            val saved = store.readOrDefaults()
            if (!touched) replayGain.value = saved[SettingsKeys.REPLAY_GAIN] ?: false
            if (!completeOnlyTouched) completeOnly.value = saved[SettingsKeys.COMPLETE_ALBUMS_ONLY] ?: false
            if (!syncUrlTouched) syncUrl.value = saved[SettingsKeys.SESSION_SYNC_URL].orEmpty()
            if (!deviceNameTouched) deviceName.value = saved[SettingsKeys.SESSION_DEVICE_NAME]?.takeIf { it.isNotBlank() } ?: defaultDeviceName()
            if (!syncTokenTouched) syncToken.value = saved[SettingsKeys.SESSION_TOKEN].orEmpty()
            if (!themeTouched) themeFlow.value = AppThemePreset.fromKey(saved[SettingsKeys.APP_THEME])
            val storedId = saved[SettingsKeys.SESSION_DEVICE_ID]?.takeIf { it.isNotBlank() }
            if (storedId != null) {
                deviceId.value = storedId
            } else {
                val generated = "android-${java.util.UUID.randomUUID().toString().take(8)}"
                deviceId.value = generated
                store.save { it[SettingsKeys.SESSION_DEVICE_ID] = generated }
            }
        }
    }

    fun setReplayGainEnabled(enabled: Boolean) {
        touched = true
        replayGain.value = enabled
        // Writes the latest value when it runs, so quick consecutive toggles cannot persist a stale one.
        scope.launch { store.save { it[SettingsKeys.REPLAY_GAIN] = replayGain.value } }
    }

    fun setCompleteAlbumsOnly(enabled: Boolean) {
        completeOnlyTouched = true
        completeOnly.value = enabled
        scope.launch { store.save { it[SettingsKeys.COMPLETE_ALBUMS_ONLY] = completeOnly.value } }
    }

    fun setSessionSync(url: String, name: String, token: String) {
        syncUrlTouched = true
        deviceNameTouched = true
        syncTokenTouched = true
        val cleanedUrl = url.trim().trimEnd('/')
        val cleanedName = name.trim().ifEmpty { defaultDeviceName() }
        val cleanedToken = token.trim()
        syncUrl.value = cleanedUrl
        deviceName.value = cleanedName
        syncToken.value = cleanedToken
        scope.launch {
            store.save {
                it[SettingsKeys.SESSION_SYNC_URL] = cleanedUrl
                it[SettingsKeys.SESSION_DEVICE_NAME] = cleanedName
                it[SettingsKeys.SESSION_TOKEN] = cleanedToken
            }
        }
    }

    fun setAppTheme(preset: AppThemePreset) {
        themeTouched = true
        themeFlow.value = preset
        scope.launch { store.save { it[SettingsKeys.APP_THEME] = preset.key } }
    }

    private fun defaultDeviceName(): String =
        android.os.Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
}
