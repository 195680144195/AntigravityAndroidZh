/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import de.robv.android.xposed.XSharedPreferences
import java.util.concurrent.atomic.AtomicLong

/**
 * Legacy XSharedPreferences reader with throttled thread-safe reload and graceful fallback.
 */
object LegacyPrefsReader {

    @Volatile
    private var cachedConfig: ModuleConfig.Config = ModuleConfig.Config()

    @Volatile
    private var xPrefs: XSharedPreferences? = null

    private val lastReloadCheckMs = AtomicLong(0L)
    private val reloadLock = Any()

    private const val RELOAD_INTERVAL_MS = 5000L

    fun init() {
        try {
            val prefs = XSharedPreferences(BuildConfig.APPLICATION_ID, ModuleConfig.PREFS_NAME)
            xPrefs = prefs
            cachedConfig = ModuleConfig.fromSharedPreferences(prefs)
            lastReloadCheckMs.set(System.currentTimeMillis())
        } catch (_: Throwable) {
            cachedConfig = ModuleConfig.Config()
        }
    }

    fun get(): ModuleConfig.Config {
        val prefs = xPrefs ?: return cachedConfig
        val now = System.currentTimeMillis()
        val prev = lastReloadCheckMs.get()
        if (now - prev > RELOAD_INTERVAL_MS && lastReloadCheckMs.compareAndSet(prev, now)) {
            synchronized(reloadLock) {
                try {
                    if (prefs.hasFileChanged()) {
                        prefs.reload()
                        cachedConfig = ModuleConfig.fromSharedPreferences(prefs)
                    }
                } catch (_: Throwable) {
                }
            }
        }
        return cachedConfig
    }
}
