/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.Context
import android.content.SharedPreferences

/**
 * Flavor-specific bridge (Legacy Xposed API 82/93 + XSharedPreferences implementation).
 */
object PrefsBridge {

    data class StatusSnapshot(
        val isActive: Boolean,
        val modeBadge: String,
        val headerDetail: String,
        val prefs: SharedPreferences?,
        val unavailableHint: String,
        val canRequestScope: Boolean = false,
        val canHotReload: Boolean = false,
        val runningTargetCount: Int = 0,
        val staleTargetCount: Int = 0
    )

    fun attach(onChanged: () -> Unit) {
        // No async binder service in legacy API
    }

    fun detach() {
        // No-op
    }

    @Suppress("DEPRECATION")
    fun snapshot(context: Context): StatusSnapshot {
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

        val detail = if (active) {
            "$apiText · 请确认作用域已勾选 Google Antigravity\n" +
                "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数" +
                "（英文回退 ${GeneratedZhDict.EN_FALLBACK_COUNT} 条）\n" +
                "适配基线：${GeneratedZhDict.SOURCE_VERSION}（传统 API 兼容版，支持旧版 LSPosed / LSPatch）"
        } else {
            "请在 LSPosed 管理器中启用「安卓反重力汉化」，勾选作用域 " +
                "${GeneratedZhDict.TARGET_PACKAGE}，然后强行停止并重新打开 Antigravity。\n\n" +
                "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数"
        }

        return StatusSnapshot(
            isActive = active,
            modeBadge = "Legacy API 82/93",
            headerDetail = detail,
            prefs = sp,
            unavailableHint = "当前尚未通过 LSPosed 激活 XSharedPreferences（MODE_WORLD_READABLE）。\n" +
                "在 LSPosed 中启用本模块并重新打开本界面后即可修改开关与自定义覆盖词典。\n" +
                "（即使不修改任何设置，启用模块后默认即全量生效。）"
        )
    }

    fun requestScope(onResult: (Boolean, String) -> Unit) {
        onResult(false, "Legacy 版本不支持应用内申请作用域")
    }

    fun hotReloadAll(onResult: (String) -> Unit) {
        onResult("Legacy 版本不支持热重载，请重启 Antigravity")
    }
}
