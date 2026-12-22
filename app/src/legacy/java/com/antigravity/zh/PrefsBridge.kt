/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Flavor-specific bridge (Legacy Xposed API 93 + XSharedPreferences implementation).
 * Runs SharedPreferences I/O off the Main Thread to avoid jank.
 */
object PrefsBridge {

    data class StatusSnapshot(
        val isActive: Boolean,
        val modeBadge: String,
        val headerDetail: String,
        val prefs: SharedPreferences?,
        val unavailableHint: String,
        val canHotReload: Boolean = false,
        val runningTargetCount: Int = 0,
        val staleTargetCount: Int = 0
    )

    private val ioExecutor: ExecutorService = Executors.newSingleThreadExecutor { r ->
        Thread(r, "AntigravityZh-Prefs").apply { isDaemon = true }
    }

    fun attach(onChanged: () -> Unit): Any = Unit

    fun detach(token: Any?) {
        // No async binder service in legacy API
    }

    fun loadSnapshotAsync(context: Context, onResult: (StatusSnapshot) -> Unit) {
        val appCtx = context.applicationContext
        ioExecutor.execute {
            onResult(buildSnapshot(appCtx))
        }
    }

    fun writePrefsAsync(
        prefs: SharedPreferences,
        mutate: (SharedPreferences.Editor) -> Unit,
        onResult: (Boolean) -> Unit
    ) {
        ioExecutor.execute {
            val ok = try {
                val editor = prefs.edit()
                mutate(editor)
                editor.commit()
            } catch (_: Throwable) {
                false
            }
            onResult(ok)
        }
    }

    fun hotReloadAllAsync(onSummary: (String) -> Unit) {
        onSummary("Legacy 版本不支持热重载，请重启 Antigravity")
    }

    private fun isTargetInstalled(context: Context): Boolean {
        return try {
            context.packageManager.getPackageInfo(GeneratedZhDict.TARGET_PACKAGE, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        } catch (_: Throwable) {
            true
        }
    }

    @Suppress("DEPRECATION")
    private fun buildSnapshot(context: Context): StatusSnapshot {
        val targetInstalled = isTargetInstalled(context)
        val sp = try {
            context.getSharedPreferences(ModuleConfig.PREFS_NAME, Context.MODE_WORLD_READABLE)
        } catch (_: SecurityException) {
            null
        }
        val selfHookActive = ModuleStatus.isActive()
        val active = selfHookActive || sp != null

        val apiText = if (selfHookActive && ModuleStatus.hookApiVersion() > 0) {
            "Legacy Xposed API ${ModuleStatus.hookApiVersion()}"
        } else {
            "Legacy XSharedPreferences 已就绪"
        }

        val scopeHint = if (targetInstalled) {
            "请确认作用域已勾选 Google Antigravity"
        } else {
            "尚未安装 Google Antigravity"
        }

        val detail = if (active) {
            "$apiText · $scopeHint\n" +
                "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数" +
                "（英文回退 ${GeneratedZhDict.EN_FALLBACK_COUNT} 条）\n" +
                "适配基线：${GeneratedZhDict.SOURCE_VERSION}（传统 API 93 兼容版，支持旧版 LSPosed / LSPatch）"
        } else {
            "请在 LSPosed 管理器中启用「安卓反重力汉化」，勾选作用域 " +
                "${GeneratedZhDict.TARGET_PACKAGE}，然后强行停止并重新打开 Antigravity。\n\n" +
                "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数"
        }

        return StatusSnapshot(
            isActive = active,
            modeBadge = "Legacy API 93",
            headerDetail = detail,
            prefs = sp,
            unavailableHint = "当前尚未通过 LSPosed 激活 XSharedPreferences（MODE_WORLD_READABLE）。\n" +
                "在 LSPosed 中启用本模块并重新打开本界面后即可修改开关与自定义覆盖词典。\n" +
                "（即使不修改任何设置，启用模块后默认即全量生效。）"
        )
    }
}
