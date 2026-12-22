/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.app.Application
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import java.util.concurrent.CopyOnWriteArraySet

/**
 * Application entry for the Modern (libxposed API 101/102) flavor.
 * Registers with [XposedServiceHelper] to receive the framework Binder service for
 * RemotePreferences, scope inspection, and API 102 live hot reload.
 */
class ModuleApp : Application(), XposedServiceHelper.OnServiceListener {

    companion object {
        @Volatile
        var service: XposedService? = null
            private set

        private val listeners = CopyOnWriteArraySet<() -> Unit>()

        fun addListener(listener: () -> Unit) {
            listeners.add(listener)
        }

        fun removeListener(listener: () -> Unit) {
            listeners.remove(listener)
        }

        private fun notifyListeners() {
            for (l in listeners) {
                try {
                    l()
                } catch (_: Throwable) {
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        XposedServiceHelper.registerListener(this)
    }

    override fun onServiceBind(service: XposedService) {
        Companion.service = service
        notifyListeners()
    }

    override fun onServiceDied(service: XposedService) {
        if (Companion.service === service) {
            Companion.service = null
        }
        notifyListeners()
    }
}
