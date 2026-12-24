package com.kora.app.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.kora.app.core.i18n.AppLanguage
import com.kora.app.core.ui.InterfaceMode
import com.kora.app.domain.model.MediaItem
import com.kora.app.domain.model.MediaSource
import com.kora.app.domain.model.SortOrder
import com.kora.app.domain.model.SourceType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

private val Context.koraDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "kora_settings"
)

data class AppSettings(
    val lockEnabled: Boolean = true,
    val biometricEnabled: Boolean = false,
    val pinHash: String = DEFAULT_PIN_HASH,
    val lockOnBackground: Boolean = true,
    val secureScreen: Boolean = true,
    val defaultFileManagerPackage: String = "",
    val defaultFileManagerName: String = "",
    val vlcGesturesEnabled: Boolean = true,
    val alwaysBestQuality: Boolean = true,
    val minDurationMinutes: Int = 5,
    val rememberMuteState: Boolean = true,
    val muteLocked: Boolean = false,
    val lanCastReceiverEnabled: Boolean = true,
    val lanCastRequireApproval: Boolean = true,
    val trustedCastSenders: Set<String> = emptySet(),
    val sortOrderBySource: Map<String, SortOrder> = emptyMap(),
    val phoneGridColumns: Int = 2,
    val interfaceMode: InterfaceMode = InterfaceMode.AUTO,
    val language: AppLanguage = AppLanguage.RU,
    val customSources: List<MediaSource> = emptyList(),
    val favorites: List<MediaItem> = emptyList()
) {
    val hasPin: Boolean get() = pinHash.isNotEmpty()

    companion object {
        // SHA-256 of "kora_pin_v1:0000"
        val DEFAULT_PIN_HASH: String = hashPinStatic("0000")

        fun hashPinStatic(rawPin: String): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val bytes = digest.digest("kora_pin_v1:$rawPin".toByteArray(Charsets.UTF_8))
            return bytes.joinToString("") { "%02x".format(it) }
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        val BIOMETRIC_ENABLED = booleanPreferencesKey("biometric_enabled")
        val PIN_HASH = stringPreferencesKey("pin_hash")
        val LOCK_ON_BACKGROUND = booleanPreferencesKey("lock_on_background")
        val SECURE_SCREEN = booleanPreferencesKey("secure_screen")
        val FILE_MANAGER_PKG = stringPreferencesKey("file_manager_pkg")
        val FILE_MANAGER_NAME = stringPreferencesKey("file_manager_name")
        val VLC_GESTURES = booleanPreferencesKey("vlc_gestures")
        val ALWAYS_BEST_QUALITY = booleanPreferencesKey("always_best_quality")
        val MIN_DURATION_MINUTES = intPreferencesKey("min_duration_minutes")
        val REMEMBER_MUTE_STATE = booleanPreferencesKey("remember_mute_state")
        val MUTE_LOCKED = booleanPreferencesKey("mute_locked")
        val LAN_CAST_RECEIVER_ENABLED = booleanPreferencesKey("lan_cast_receiver_enabled")
        val LAN_CAST_REQUIRE_APPROVAL = booleanPreferencesKey("lan_cast_require_approval")
        val TRUSTED_CAST_SENDERS = stringSetPreferencesKey("trusted_cast_senders")
        val SORT_ORDER_BY_SOURCE = stringPreferencesKey("sort_order_by_source_json")
        val PHONE_GRID_COLUMNS = intPreferencesKey("phone_grid_columns")
        val INTERFACE_MODE = stringPreferencesKey("interface_mode")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val CUSTOM_SOURCES = stringPreferencesKey("custom_sources_json")
        val FAVORITES = stringPreferencesKey("favorites_json")
    }

    val settings: Flow<AppSettings> = context.koraDataStore.data.map { prefs ->
        AppSettings(
            // Default PIN "0000" is enabled out of the box; biometric is OFF until enabled by user in Settings
            lockEnabled = prefs[Keys.LOCK_ENABLED] ?: true,
            biometricEnabled = prefs[Keys.BIOMETRIC_ENABLED] ?: false,
            pinHash = prefs[Keys.PIN_HASH] ?: AppSettings.DEFAULT_PIN_HASH,
            lockOnBackground = prefs[Keys.LOCK_ON_BACKGROUND] ?: true,
            secureScreen = prefs[Keys.SECURE_SCREEN] ?: true,
            defaultFileManagerPackage = prefs[Keys.FILE_MANAGER_PKG] ?: "",
            defaultFileManagerName = prefs[Keys.FILE_MANAGER_NAME] ?: "",
            vlcGesturesEnabled = prefs[Keys.VLC_GESTURES] ?: true,
            alwaysBestQuality = prefs[Keys.ALWAYS_BEST_QUALITY] ?: true,
            minDurationMinutes = prefs[Keys.MIN_DURATION_MINUTES] ?: 5,
            rememberMuteState = prefs[Keys.REMEMBER_MUTE_STATE] ?: true,
            muteLocked = if (prefs[Keys.REMEMBER_MUTE_STATE] ?: true) (prefs[Keys.MUTE_LOCKED] ?: false) else false,
            lanCastReceiverEnabled = prefs[Keys.LAN_CAST_RECEIVER_ENABLED] ?: true,
            lanCastRequireApproval = prefs[Keys.LAN_CAST_REQUIRE_APPROVAL] ?: true,
            trustedCastSenders = prefs[Keys.TRUSTED_CAST_SENDERS] ?: emptySet(),
            sortOrderBySource = deserializeSortOrders(prefs[Keys.SORT_ORDER_BY_SOURCE].orEmpty()),
            phoneGridColumns = (prefs[Keys.PHONE_GRID_COLUMNS] ?: 2).coerceIn(2, 3),
            interfaceMode = runCatching {
                InterfaceMode.valueOf(prefs[Keys.INTERFACE_MODE] ?: InterfaceMode.AUTO.name)
            }.getOrDefault(InterfaceMode.AUTO),
            language = runCatching {
                AppLanguage.valueOf(prefs[Keys.APP_LANGUAGE] ?: AppLanguage.RU.name)
            }.getOrDefault(AppLanguage.RU),
            customSources = deserializeSources(prefs[Keys.CUSTOM_SOURCES].orEmpty()),
            favorites = deserializeFavorites(prefs[Keys.FAVORITES].orEmpty())
        )
    }

    suspend fun setLockEnabled(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.LOCK_ENABLED] = enabled }
    }

    suspend fun setBiometricEnabled(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.BIOMETRIC_ENABLED] = enabled }
    }

    suspend fun setPin(rawPin: String) {
        context.koraDataStore.edit {
            it[Keys.PIN_HASH] = hashPin(rawPin)
            it[Keys.LOCK_ENABLED] = true
        }
    }

    suspend fun clearPin() {
        context.koraDataStore.edit {
            it[Keys.PIN_HASH] = ""
            it[Keys.LOCK_ENABLED] = false
        }
    }

    fun verifyPin(rawPin: String, expectedHash: String): Boolean {
        return expectedHash.isNotEmpty() && hashPin(rawPin) == expectedHash
    }

    suspend fun setLockOnBackground(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.LOCK_ON_BACKGROUND] = enabled }
    }

    suspend fun setSecureScreen(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.SECURE_SCREEN] = enabled }
    }

    suspend fun setDefaultFileManager(packageName: String, appName: String) {
        context.koraDataStore.edit {
            it[Keys.FILE_MANAGER_PKG] = packageName
            it[Keys.FILE_MANAGER_NAME] = appName
        }
    }

    suspend fun setVlcGesturesEnabled(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.VLC_GESTURES] = enabled }
    }

    suspend fun setAlwaysBestQuality(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.ALWAYS_BEST_QUALITY] = enabled }
    }

    suspend fun setMinDurationMinutes(minutes: Int) {
        context.koraDataStore.edit { it[Keys.MIN_DURATION_MINUTES] = minutes.coerceAtLeast(0) }
    }

    suspend fun setRememberMuteState(remember: Boolean) {
        context.koraDataStore.edit {
            it[Keys.REMEMBER_MUTE_STATE] = remember
            if (!remember) {
                it[Keys.MUTE_LOCKED] = false
            }
        }
    }

    suspend fun setMuteLocked(muted: Boolean) {
        context.koraDataStore.edit { it[Keys.MUTE_LOCKED] = muted }
    }

    suspend fun setLanCastReceiverEnabled(enabled: Boolean) {
        context.koraDataStore.edit { it[Keys.LAN_CAST_RECEIVER_ENABLED] = enabled }
    }

    suspend fun setLanCastRequireApproval(require: Boolean) {
        context.koraDataStore.edit { it[Keys.LAN_CAST_REQUIRE_APPROVAL] = require }
    }

    suspend fun addTrustedCastSender(senderIp: String) {
        val clean = senderIp.trim()
        if (clean.isBlank()) return
        context.koraDataStore.edit { prefs ->
            val current = prefs[Keys.TRUSTED_CAST_SENDERS] ?: emptySet()
            prefs[Keys.TRUSTED_CAST_SENDERS] = current + clean
        }
    }

    suspend fun clearTrustedCastSenders() {
        context.koraDataStore.edit { it[Keys.TRUSTED_CAST_SENDERS] = emptySet() }
    }

    suspend fun setSortOrderForSource(sourceId: String, sort: SortOrder) {
        context.koraDataStore.edit { prefs ->
            val current = deserializeSortOrders(prefs[Keys.SORT_ORDER_BY_SOURCE].orEmpty()).toMutableMap()
            if (sort == SortOrder.DEFAULT) {
                current.remove(sourceId)
            } else {
                current[sourceId] = sort
            }
            prefs[Keys.SORT_ORDER_BY_SOURCE] = serializeSortOrders(current)
        }
    }

    private fun serializeSortOrders(map: Map<String, SortOrder>): String {
        val obj = JSONObject()
        map.forEach { (k, v) -> obj.put(k, v.name) }
        return obj.toString()
    }

    private fun deserializeSortOrders(json: String): Map<String, SortOrder> {
        if (json.isBlank()) return emptyMap()
        return runCatching {
            val obj = JSONObject(json)
            val result = mutableMapOf<String, SortOrder>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                runCatching { SortOrder.valueOf(obj.optString(key)) }.getOrNull()?.let { sort ->
                    result[key] = sort
                }
            }
            result
        }.getOrDefault(emptyMap())
    }

    suspend fun setPhoneGridColumns(columns: Int) {
        context.koraDataStore.edit { it[Keys.PHONE_GRID_COLUMNS] = columns.coerceIn(2, 3) }
    }

    suspend fun setInterfaceMode(mode: InterfaceMode) {
        context.koraDataStore.edit { it[Keys.INTERFACE_MODE] = mode.name }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.koraDataStore.edit { it[Keys.APP_LANGUAGE] = language.name }
    }

    suspend fun addCustomSource(source: MediaSource) {
        context.koraDataStore.edit { prefs ->
            val current = deserializeSources(prefs[Keys.CUSTOM_SOURCES].orEmpty()).toMutableList()
            current.add(source)
            prefs[Keys.CUSTOM_SOURCES] = serializeSources(current)
        }
    }

    suspend fun removeCustomSource(sourceId: String) {
        context.koraDataStore.edit { prefs ->
            val updated = deserializeSources(prefs[Keys.CUSTOM_SOURCES].orEmpty())
                .filterNot { it.id == sourceId }
            prefs[Keys.CUSTOM_SOURCES] = serializeSources(updated)
        }
    }

    suspend fun toggleFavorite(item: MediaItem): Boolean {
        var added = false
        context.koraDataStore.edit { prefs ->
            val current = deserializeFavorites(prefs[Keys.FAVORITES].orEmpty()).toMutableList()
            val existingIdx = current.indexOfFirst { it.id == item.id || it.pageUrl == item.pageUrl }
            if (existingIdx >= 0) {
                current.removeAt(existingIdx)
                added = false
            } else {
                current.add(0, item)
                added = true
            }
            prefs[Keys.FAVORITES] = serializeFavorites(current)
        }
        return added
    }

    suspend fun removeFavorite(itemId: String) {
        context.koraDataStore.edit { prefs ->
            val updated = deserializeFavorites(prefs[Keys.FAVORITES].orEmpty())
                .filterNot { it.id == itemId }
            prefs[Keys.FAVORITES] = serializeFavorites(updated)
        }
    }

    private fun hashPin(rawPin: String): String = AppSettings.hashPinStatic(rawPin)

    private fun serializeSources(sources: List<MediaSource>): String {
        val array = JSONArray()
        sources.forEach { src ->
            array.put(
                JSONObject().apply {
                    put("id", src.id)
                    put("name", src.name)
                    put("shortBadge", src.shortBadge)
                    put("baseUrl", src.baseUrl)
                    put("type", src.type.name)
                    put("accentHex", src.accentHex)
                    put("secondaryHex", src.secondaryHex)
                }
            )
        }
        return array.toString()
    }

    private fun deserializeSources(json: String): List<MediaSource> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                MediaSource(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    shortBadge = obj.getString("shortBadge"),
                    baseUrl = obj.getString("baseUrl"),
                    type = runCatching { SourceType.valueOf(obj.getString("type")) }
                        .getOrDefault(SourceType.VIDEO),
                    accentHex = obj.optLong("accentHex", 0xFF00D2FF),
                    secondaryHex = obj.optLong("secondaryHex", 0xFF151C28),
                    isCustom = true
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun serializeFavorites(items: List<MediaItem>): String {
        val array = JSONArray()
        items.forEach { item ->
            array.put(
                JSONObject().apply {
                    put("id", item.id)
                    put("sourceId", item.sourceId)
                    put("title", item.title)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("previewVideoUrl", item.previewVideoUrl.orEmpty())
                    put("pageUrl", item.pageUrl)
                    put("durationLabel", item.durationLabel.orEmpty())
                    put("qualityLabel", item.qualityLabel.orEmpty())
                    put("isLive", item.isLive)
                }
            )
        }
        return array.toString()
    }

    private fun deserializeFavorites(json: String): List<MediaItem> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { idx ->
                val obj = array.getJSONObject(idx)
                MediaItem(
                    id = obj.getString("id"),
                    sourceId = obj.getString("sourceId"),
                    title = obj.getString("title"),
                    thumbnailUrl = obj.getString("thumbnailUrl"),
                    previewVideoUrl = obj.optString("previewVideoUrl").ifBlank { null },
                    pageUrl = obj.getString("pageUrl"),
                    durationLabel = obj.optString("durationLabel").ifBlank { null },
                    qualityLabel = obj.optString("qualityLabel").ifBlank { null },
                    isLive = obj.optBoolean("isLive", false)
                )
            }
        }.getOrDefault(emptyList())
    }
}
