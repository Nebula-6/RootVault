package com.bonklabs.rootvault

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class TrackedItem(val path: String, val label: String, val kind: String, val enabled: Boolean = true)
data class PendingRestore(val uri: String, val startedAt: Long)
data class SavedSecret(val value: String, val type: String)

class Prefs(ctx: Context) {
    private val sp = ctx.applicationContext.getSharedPreferences("rootvault_prefs", Context.MODE_PRIVATE)

    var setupDone: Boolean
        get() = sp.getBoolean("setup_done", false)
        set(v) { sp.edit().putBoolean("setup_done", v).apply() }

    var welcomeSeen: Boolean
        get() = sp.getBoolean("welcome_seen", false)
        set(v) { sp.edit().putBoolean("welcome_seen", v).apply() }

    fun loadTracked(): List<TrackedItem> {
        val raw = sp.getString("tracked", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                TrackedItem(
                    path = o.getString("path"),
                    label = o.optString("label", o.getString("path")),
                    kind = o.optString("kind", "custom"),
                    enabled = o.optBoolean("enabled", true)
                )
            }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun saveTracked(list: List<TrackedItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("path", it.path).put("label", it.label).put("kind", it.kind).put("enabled", it.enabled))
        }
        sp.edit().putString("tracked", arr.toString()).apply()
    }

    fun loadCustomApps(): List<String> {
        val raw = sp.getString("custom_apps", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        } catch (t: Throwable) {
            emptyList()
        }
    }

    fun saveCustomApps(list: List<String>) {
        sp.edit().putString("custom_apps", JSONArray(list).toString()).apply()
    }

    fun loadPendingRestore(): PendingRestore? {
        val uri = sp.getString("pending_restore_uri", null) ?: return null
        return PendingRestore(uri, sp.getLong("pending_restore_at", 0L))
    }

    fun savePendingRestore(uri: String) {
        sp.edit().putString("pending_restore_uri", uri).putLong("pending_restore_at", System.currentTimeMillis()).apply()
    }

    fun clearPendingRestore() {
        sp.edit().remove("pending_restore_uri").remove("pending_restore_at").apply()
    }

    fun loadSavedSecret(): SavedSecret? {
        val value = sp.getString("saved_secret", null) ?: return null
        if (value.isEmpty()) return null
        val type = if (sp.getString("saved_secret_type", "password") == "pin") "pin" else "password"
        return SavedSecret(value, type)
    }

    fun saveSavedSecret(s: SavedSecret) {
        sp.edit().putString("saved_secret", s.value).putString("saved_secret_type", s.type).apply()
    }
}
