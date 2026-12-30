package dev.coda.android.session

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

data class RemoteSessionState(
    val active: Boolean,
    val activeDeviceId: String,
    val activeDeviceName: String,
    val trackId: String?,
    val title: String?,
    val artist: String?,
    val album: String?,
    val artistId: String?,
    val albumId: String?,
    val queueIds: List<String>,
    val positionMs: Long,
    val durationMs: Long,
    val isPlaying: Boolean,
    val volume: Float,
    val updatedAt: String?,
)

data class RemoteCommandItem(
    val id: Long,
    val action: String,
    val positionMs: Long?,
    val volume: Float?,
    val queueIds: List<String>,
    val trackId: String?,
)

data class SessionPushResult(
    val ok: Boolean,
    val claimedByOther: Boolean,
    val session: RemoteSessionState?,
)

/**
 * Lightweight HTTP client for Terminal Hub's `/api/coda/` single-session relay.
 * Strictly zero hardcoded URLs, IPs, hostnames, or tokens.
 */
object SessionSyncClient {
    private const val TIMEOUT_MS = 4500

    private fun normalizeBase(raw: String): String? {
        val cleaned = raw.trim().trimEnd('/')
        if (cleaned.isEmpty()) return null
        if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) return null
        return cleaned
    }

    suspend fun fetchSession(baseUrl: String, token: String = ""): RemoteSessionState? = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl) ?: return@withContext null
        runCatching {
            val conn = openConnection("$base/api/coda/session", "GET", token)
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                parseSession(JSONObject(body))
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun pushSession(
        baseUrl: String,
        token: String = "",
        deviceId: String,
        deviceName: String,
        claim: Boolean,
        trackId: String? = null,
        title: String? = null,
        artist: String? = null,
        album: String? = null,
        artistId: String? = null,
        albumId: String? = null,
        queueIds: List<String>? = null,
        positionMs: Long? = null,
        durationMs: Long? = null,
        isPlaying: Boolean? = null,
        volume: Float? = null,
    ): SessionPushResult? = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl) ?: return@withContext null
        if (deviceId.isBlank()) return@withContext null
        runCatching {
            val payload = JSONObject().apply {
                put("device_id", deviceId)
                put("device_name", deviceName.ifBlank { "Android" })
                put("claim", claim)
                if (trackId != null) put("track_id", trackId)
                if (title != null) put("title", title)
                if (artist != null) put("artist", artist)
                if (album != null) put("album", album)
                if (artistId != null) put("artist_id", artistId)
                if (albumId != null) put("album_id", albumId)
                if (queueIds != null) put("queue_ids", JSONArray(queueIds.take(80)))
                if (positionMs != null) put("position_ms", positionMs.coerceAtLeast(0L))
                if (durationMs != null) put("duration_ms", durationMs.coerceAtLeast(0L))
                if (isPlaying != null) put("is_playing", isPlaying)
                if (volume != null) put("volume", volume.coerceIn(0f, 1f).toDouble())
            }
            val conn = openConnection("$base/api/coda/session", "POST", token)
            try {
                conn.doOutput = true
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) return@runCatching null
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val sessionObj = json.optJSONObject("session")
                SessionPushResult(
                    ok = json.optBoolean("ok", false),
                    claimedByOther = json.optBoolean("claimed_by_other", false),
                    session = sessionObj?.let(::parseSession),
                )
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    suspend fun sendCommand(
        baseUrl: String,
        token: String = "",
        action: String,
        targetDeviceId: String? = null,
        positionMs: Long? = null,
        volume: Float? = null,
    ): Boolean = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl) ?: return@withContext false
        runCatching {
            val payload = JSONObject().apply {
                put("action", action)
                if (!targetDeviceId.isNullOrBlank()) put("target_device_id", targetDeviceId)
                val cmdPayload = JSONObject().apply {
                    if (positionMs != null) put("position_ms", positionMs.coerceAtLeast(0L))
                    if (volume != null) put("volume", volume.coerceIn(0f, 1f).toDouble())
                }
                if (cmdPayload.length() > 0) put("payload", cmdPayload)
            }
            val conn = openConnection("$base/api/coda/command", "POST", token)
            try {
                conn.doOutput = true
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    suspend fun pollCommands(baseUrl: String, token: String = "", deviceId: String): List<RemoteCommandItem> = withContext(Dispatchers.IO) {
        val base = normalizeBase(baseUrl) ?: return@withContext emptyList()
        if (deviceId.isBlank()) return@withContext emptyList()
        runCatching {
            val encodedId = URLEncoder.encode(deviceId, "UTF-8")
            val conn = openConnection("$base/api/coda/commands?device_id=$encodedId", "GET", token)
            try {
                if (conn.responseCode !in 200..299) return@runCatching emptyList()
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val arr = json.optJSONArray("commands") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val p = obj.optJSONObject("payload")
                        val queueArr = p?.optJSONArray("queue_ids")
                        val queueIds = buildList {
                            if (queueArr != null) {
                                for (j in 0 until queueArr.length()) {
                                    queueArr.optString(j).takeIf { it.isNotBlank() }?.let(::add)
                                }
                            }
                        }
                        add(
                            RemoteCommandItem(
                                id = obj.optLong("id", 0L),
                                action = obj.optString("action", ""),
                                positionMs = if (p != null && p.has("position_ms") && !p.isNull("position_ms")) p.optLong("position_ms") else null,
                                volume = if (p != null && p.has("volume") && !p.isNull("volume")) p.optDouble("volume").toFloat() else null,
                                queueIds = queueIds,
                                trackId = p?.optString("track_id")?.takeIf { it.isNotBlank() },
                            )
                        )
                    }
                }
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(emptyList())
    }

    private fun openConnection(url: String, method: String, token: String): HttpURLConnection {
        val conn = URL(url).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = TIMEOUT_MS
        conn.readTimeout = TIMEOUT_MS
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("Content-Type", "application/json")
        val cleanedToken = token.trim()
        if (cleanedToken.isNotEmpty()) {
            conn.setRequestProperty("X-Push-Token", cleanedToken)
        }
        return conn
    }

    private fun parseSession(json: JSONObject): RemoteSessionState {
        val queueArr = json.optJSONArray("queue_ids")
        val queueIds = buildList {
            if (queueArr != null) {
                for (i in 0 until queueArr.length()) {
                    queueArr.optString(i).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        return RemoteSessionState(
            active = json.optBoolean("active", false),
            activeDeviceId = json.optString("active_device_id", ""),
            activeDeviceName = json.optString("active_device_name", ""),
            trackId = json.optString("track_id").takeIf { it.isNotBlank() && it != "null" },
            title = json.optString("title").takeIf { it.isNotBlank() && it != "null" },
            artist = json.optString("artist").takeIf { it.isNotBlank() && it != "null" },
            album = json.optString("album").takeIf { it.isNotBlank() && it != "null" },
            artistId = json.optString("artist_id").takeIf { it.isNotBlank() && it != "null" },
            albumId = json.optString("album_id").takeIf { it.isNotBlank() && it != "null" },
            queueIds = queueIds,
            positionMs = json.optLong("position_ms", 0L),
            durationMs = json.optLong("duration_ms", 0L),
            isPlaying = json.optBoolean("is_playing", false),
            volume = json.optDouble("volume", 0.85).toFloat(),
            updatedAt = json.optString("updated_at").takeIf { it.isNotBlank() && it != "null" },
        )
    }
}
