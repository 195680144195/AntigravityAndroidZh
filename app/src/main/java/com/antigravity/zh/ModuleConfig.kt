/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.SharedPreferences
import org.json.JSONObject

/**
 * Shared configuration model and strict JSON custom override parser used by both
 * modern (libxposed API 101/102) and legacy (Xposed API 82/93) flavors.
 */
object ModuleConfig {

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

    fun fromSharedPreferences(prefs: SharedPreferences): Config {
        return try {
            val enabled = prefs.getBoolean(KEY_ENABLED, true)
            val respectOfficial = prefs.getBoolean(KEY_RESPECT_OFFICIAL_ZH, true)
            val textFallback = prefs.getBoolean(KEY_ENABLE_TEXT_FALLBACK, true)
            val logMissing = prefs.getBoolean(KEY_LOG_MISSING, false)
            val rawJson = prefs.getString(KEY_CUSTOM_OVERRIDES, "") ?: ""
            Config(
                enabled = enabled,
                respectOfficialZh = respectOfficial,
                enableTextFallback = textFallback,
                logMissing = logMissing,
                customOverrides = parseCustomOverrides(rawJson)
            )
        } catch (_: Throwable) {
            Config()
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
