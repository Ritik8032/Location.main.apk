package com.example.data

import android.content.Context
import android.content.SharedPreferences

class LocalPrefsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /**
     * Returns the permanent device code stored for this user. Generates a code
     * only once if neither a user-scoped code nor legacy code exists.
     */
    fun getOrCreatePermanentCode(userId: String): String {
        val userKey = "$KEY_DEVICE_CODE_PREFIX$userId"
        val userScoped = prefs.getString(userKey, null)
        if (!userScoped.isNullOrBlank() && DeviceCodeUtils.isValidCode(userScoped)) {
            return userScoped
        }
        // Migrate legacy code so existing users keep the exact same code
        val legacy = prefs.getString(KEY_LEGACY_DEVICE_CODE, null)
        if (!legacy.isNullOrBlank() && DeviceCodeUtils.isValidCode(legacy)) {
            prefs.edit().putString(userKey, legacy).apply()
            return legacy
        }
        val generated = DeviceCodeUtils.generateCode()
        prefs.edit()
            .putString(userKey, generated)
            .putString(KEY_LEGACY_DEVICE_CODE, generated)
            .apply()
        return generated
    }

    fun savePermanentCode(userId: String, code: String) {
        val normalized = DeviceCodeUtils.normalizeCode(code)
        if (!DeviceCodeUtils.isValidCode(normalized)) return
        prefs.edit()
            .putString("$KEY_DEVICE_CODE_PREFIX$userId", normalized)
            .putString(KEY_LEGACY_DEVICE_CODE, normalized)
            .apply()
    }

    fun getDeviceLabel(): String {
        return prefs.getString(KEY_DEVICE_LABEL, "My Device")
            ?.takeIf { it.isNotBlank() }
            ?: "My Device"
    }

    fun setDeviceLabel(label: String) {
        prefs.edit().putString(KEY_DEVICE_LABEL, label.trim().take(40)).apply()
    }

    fun isSharingPersisted(): Boolean = prefs.getBoolean(KEY_SHARING_ACTIVE, false)

    fun setSharingPersisted(active: Boolean) {
        prefs.edit().putBoolean(KEY_SHARING_ACTIVE, active).apply()
    }

    fun getMapLayer(): MapLayer {
        val saved = prefs.getString(KEY_MAP_LAYER_V2, MapLayer.HYBRID.id)
        return MapLayer.entries.firstOrNull { it.id == saved } ?: MapLayer.HYBRID
    }

    fun setMapLayer(layer: MapLayer) {
        prefs.edit().putString(KEY_MAP_LAYER_V2, layer.id).apply()
    }

    private companion object {
        const val PREFS_NAME = "starlight_prefs"
        const val KEY_DEVICE_CODE_PREFIX = "permanent_code_"
        const val KEY_LEGACY_DEVICE_CODE = "my_device_code"
        const val KEY_DEVICE_LABEL = "my_device_label"
        const val KEY_SHARING_ACTIVE = "is_sharing_active"
        const val KEY_MAP_LAYER_V2 = "map_layer_v2"
    }
}
