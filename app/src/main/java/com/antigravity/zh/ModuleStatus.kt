/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 1568 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

/**
 * Self-hooked by [XposedEntry] inside the module's own process so SettingsActivity
 * can accurately display whether the module is active in LSPosed.
 */
object ModuleStatus {
    @JvmStatic
    fun isActive(): Boolean = System.nanoTime() == 0L

    @JvmStatic
    fun hookApiVersion(): Int = if (System.nanoTime() == 0L) -1 else 0
}
