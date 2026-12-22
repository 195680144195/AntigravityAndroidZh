/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.res.AssetManager
import android.content.res.Resources
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap

/**
 * Update-resilient multi-layer localization engine:
 *  Layer 1: User custom override by resource entry name
 *  Layer 2: Built-in dictionary by stable resource entry name (cached per AssetManager)
 *  Layer 3: User custom override by exact English source text
 *  Layer 4: Built-in dictionary by exact English source text (survives key renames / obfuscation)
 *
 * Security & stability guards:
 *  - Cache is scoped per [AssetManager] so foreign package Resources (GMS, WebView, OneGoogle)
 *    with overlapping 0x7fxxxxxx IDs can never poison or be corrupted by Antigravity entries.
 *  - Verifies both resource package name AND resource type ("string" / "plurals") so non-string
 *    resources read via TypedArray.getString() (e.g. drawable/layout/font paths) are never altered.
 *  - Every candidate passes [FormatGuard.isCompatible] before being returned.
 */
class TranslationEngine(
    private val stringsByKey: Map<String, String> = GeneratedZhDict.buildStringsByKey(),
    private val stringsByEn: Map<String, String> = GeneratedZhDict.buildStringsByEn(),
    private val pluralsByKey: Map<String, String> = GeneratedZhDict.buildPluralsByKey(),
    private val pluralsByEn: Map<String, String> = GeneratedZhDict.buildPluralsByEn(),
    private val targetPackagePrefix: String = GeneratedZhDict.TARGET_PACKAGE,
    private val logger: (String) -> Unit = {}
) {
    private sealed class ResLookup {
        data class TargetKey(val entryName: String, val typeName: String) : ResLookup()
        data object NotTarget : ResLookup()
        data object Unknown : ResLookup()
    }

    private val perAssetsCache = Collections.synchronizedMap(
        WeakHashMap<AssetManager, ConcurrentHashMap<Int, ResLookup>>()
    )
    private val loggedMissing = Collections.newSetFromMap(ConcurrentHashMap<String, Boolean>())

    companion object {
        private const val MAX_CACHE_PER_ASSETS = 8192
        private const val MAX_MISSING_LOGS = 512

        // Known third-party / framework library key prefixes that should NOT fall back to Layer 4
        // generic single-word English matching (avoids mis-translating ExoPlayer/AndroidX on non-zh locales).
        private val LIBRARY_KEY_PREFIXES = arrayOf(
            "abc_",
            "androidx_",
            "billing_",
            "call_notification_",
            "chime_",
            "common_",
            "exo_",
            "fcm_",
            "firebase_",
            "gcm_",
            "gm3_",
            "gm_",
            "google_",
            "license_",
            "m3_",
            "m3c_",
            "material_",
            "mtrl_",
            "og_",
            "onegoogle_",
            "play_",
            "preferences_license",
            "status_bar_",
            "survey_",
            "switch_role"
        )
    }

    /**
     * Resolves a localized replacement for [original], or returns null to keep [original] untouched.
     */
    fun translate(
        resources: Resources?,
        resId: Int,
        original: CharSequence?,
        isPlural: Boolean,
        config: ModuleConfig.Config
    ): String? {
        if (!config.enabled || original == null || original.isEmpty()) return null

        // Ignore Android framework (0x01xxxxxx) and OEM shared resources (< 0x7f)
        if (resId == 0 || (resId ushr 24) < 0x7f) return null
        if (resources == null) return null

        val origStr = original.toString()

        // Respect Google's official Chinese translations (now or in future updates)
        if (config.respectOfficialZh && FormatGuard.containsCjk(origStr)) {
            return null
        }

        val lookup = resolveResource(resources, resId)
        val entryKey = when (lookup) {
            is ResLookup.TargetKey -> {
                val expectedType = if (isPlural) "plurals" else "string"
                if (lookup.typeName != expectedType) return null
                lookup.entryName
            }
            ResLookup.NotTarget, ResLookup.Unknown -> return null
        }

        return translateResolved(entryKey, origStr, isPlural, config)
    }

    /**
     * Pure lookup entry point (also directly unit-testable without Android Resources).
     */
    fun translateResolved(
        entryKey: String?,
        origStr: String,
        isPlural: Boolean,
        config: ModuleConfig.Config
    ): String? {
        if (!config.enabled || origStr.isEmpty()) return null
        if (config.respectOfficialZh && FormatGuard.containsCjk(origStr)) return null

        val custom = config.customOverrides

        // Layer 1: Custom override by entry name
        if (entryKey != null && custom.isNotEmpty()) {
            custom[entryKey]?.let { cand ->
                return validatedOrNull(origStr, cand)
            }
        }

        // Layer 2: Built-in dictionary by stable resource entry name
        if (entryKey != null) {
            val builtIn = if (isPlural) {
                pluralsByKey[entryKey] ?: stringsByKey[entryKey]
            } else {
                stringsByKey[entryKey]
            }
            if (builtIn != null) {
                return validatedOrNull(origStr, builtIn)
            }
        }

        // Layer 3: Custom override by exact English source text
        if (custom.isNotEmpty()) {
            custom[origStr]?.let { cand ->
                return validatedOrNull(origStr, cand)
            }
        }

        // Layer 4: Built-in exact English text fallback (survives key renames / obfuscation)
        // Guarded against known AndroidX/Material/GMS/ExoPlayer library keys to avoid contextual misfires.
        if (config.enableTextFallback && !isLibraryKey(entryKey)) {
            val fallback = if (isPlural) {
                pluralsByEn[origStr] ?: stringsByEn[origStr]
            } else {
                stringsByEn[origStr]
            }
            if (fallback != null) {
                return validatedOrNull(origStr, fallback)
            }
        }

        // Optional debug logging for discovering newly added strings in future app updates
        if (config.logMissing && entryKey != null && !isLibraryKey(entryKey) && loggedMissing.size < MAX_MISSING_LOGS) {
            if (FormatGuard.containsAsciiLetter(origStr) && !FormatGuard.containsCjk(origStr)) {
                val tag = if (isPlural) "plurals:$entryKey" else "string:$entryKey"
                if (loggedMissing.add(tag)) {
                    logger("[AntigravityZh][Missing] $tag = $origStr")
                }
            }
        }

        return null
    }

    private fun isLibraryKey(entryKey: String?): Boolean {
        if (entryKey == null) return false
        for (prefix in LIBRARY_KEY_PREFIXES) {
            if (entryKey.startsWith(prefix)) return true
        }
        return false
    }

    private fun validatedOrNull(original: String, candidate: String): String? {
        if (candidate == original) return null
        return if (FormatGuard.isCompatible(original, candidate)) {
            candidate
        } else {
            null
        }
    }

    private fun resolveResource(resources: Resources, resId: Int): ResLookup {
        val assets = try {
            resources.assets
        } catch (_: Throwable) {
            return ResLookup.Unknown
        }

        val map = synchronized(perAssetsCache) {
            perAssetsCache.getOrPut(assets) { ConcurrentHashMap(1024) }
        }

        map[resId]?.let { return it }

        val resolved = try {
            val pkg = resources.getResourcePackageName(resId)
            if (pkg != targetPackagePrefix && !pkg.startsWith("$targetPackagePrefix.")) {
                ResLookup.NotTarget
            } else {
                val typeName = resources.getResourceTypeName(resId)
                if (typeName != "string" && typeName != "plurals") {
                    ResLookup.NotTarget
                } else {
                    val entryName = resources.getResourceEntryName(resId)
                    ResLookup.TargetKey(entryName, typeName)
                }
            }
        } catch (_: Throwable) {
            ResLookup.Unknown
        }

        if (map.size < MAX_CACHE_PER_ASSETS) {
            map[resId] = resolved
        }
        return resolved
    }
}
