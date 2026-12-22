/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 1568 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import de.robv.android.xposed.XSharedPreferences
import org.json.JSONObject
import java.util.concurrent.atomic.AtomicLong

/**
 * Reads module settings safely inside the hooked target app via LSPosed's New XSharedPreferences.
 * Falls back cleanly to defaults if XSharedPreferences is unavailable (e.g. LSPatch or first boot).
 */
object ModulePrefs {

    const val PREFS_NAME = "antigravity_zh_prefs"

    const val KEY_ENABLED = "enabled"
    const val KEY_RESPECT_OFFICIAL_ZH = "respect_official_zh"
    const val KEY_ENABLE_TEXT_FALLBACK = "enable_text_fallback"
    const val KEY_LOG_MISSING = "log_missing"
    const val KEY_CUSTOM_OVERRIDES = "custom_overrides_json"

    data class Config(
        val enabled: Boolean = true,
        val respectOfficialZh: Boolean = true,
        val enableTextFallback: Boolean = true,
        val logMissing: Boolean = false,
        val customOverrides: Map<String, String> = emptyMap()
    )

    @Volatile
    private var cachedConfig: Config = Config()

    @Volatile
    private var xPrefs: XSharedPreferences? = null

    private val lastReloadCheckMs = AtomicLong(0L)
    private val reloadLock = Any()

    private const val RELOAD_INTERVAL_MS = 5000L

    fun init() {
        try {
            // XSharedPreferences constructor already performs initial file load
            val prefs = XSharedPreferences(BuildConfig.APPLICATION_ID, PREFS_NAME)
            xPrefs = prefs
            readFrom(prefs)
            lastReloadCheckMs.set(System.currentTimeMillis())
        } catch (_: Throwable) {
            cachedConfig = Config()
        }
    }

    fun get(): Config {
        val prefs = xPrefs ?: return cachedConfig
        val now = System.currentTimeMillis()
        val prev = lastReloadCheckMs.get()
        if (now - prev > RELOAD_INTERVAL_MS && lastReloadCheckMs.compareAndSet(prev, now)) {
            synchronized(reloadLock) {
                try {
                    if (prefs.hasFileChanged()) {
                        prefs.reload()
                        readFrom(prefs)
                    }
                } catch (_: Throwable) {
                    // Keep last known good config
                }
            }
        }
        return cachedConfig
    }

    private fun readFrom(prefs: XSharedPreferences) {
        try {
            val enabled = prefs.getBoolean(KEY_ENABLED, true)
            val respectOfficial = prefs.getBoolean(KEY_RESPECT_OFFICIAL_ZH, true)
            val textFallback = prefs.getBoolean(KEY_ENABLE_TEXT_FALLBACK, true)
            val logMissing = prefs.getBoolean(KEY_LOG_MISSING, false)
            val rawJson = prefs.getString(KEY_CUSTOM_OVERRIDES, "") ?: ""
            cachedConfig = Config(
                enabled = enabled,
                respectOfficialZh = respectOfficial,
                enableTextFallback = textFallback,
                logMissing = logMissing,
                customOverrides = parseCustomOverrides(rawJson)
            )
        } catch (_: Throwable) {
            // Keep existing config
        }
    }

    /**
     * Strictly parses a JSON object mapping non-empty string keys to non-empty string values.
     * Rejects JSON null / numbers / booleans / nested objects so null never becomes literal "null".
     */
    fun parseCustomOverrides(rawJson: String): Map<String, String> {
        val trimmed = rawJson.trim()
        if (trimmed.isEmpty()) return emptyMap()
        return try {
            val obj = JSONObject(trimmed)
            val map = HashMap<String, String>(obj.length())
            val iter = obj.keys()
            while (iter.hasNext()) {
                val k = iter.next()
                val rawVal = obj.opt(k)
                if (k.isNotEmpty() && rawVal is String && rawVal.isNotEmpty()) {
                    map[k] = rawVal
                }
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }
}
