/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.Context
import android.content.SharedPreferences
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.XposedService

/**
 * Flavor-specific bridge (Modern libxposed API 101/102 implementation).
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

    private var boundListener: (() -> Unit)? = null

    fun attach(onChanged: () -> Unit) {
        boundListener?.let { ModuleApp.removeListener(it) }
        boundListener = onChanged
        ModuleApp.addListener(onChanged)
    }

    fun detach() {
        boundListener?.let { ModuleApp.removeListener(it) }
        boundListener = null
    }

    fun snapshot(context: Context): StatusSnapshot {
        val svc = ModuleApp.service
        if (svc == null) {
            return StatusSnapshot(
                isActive = false,
                modeBadge = "Modern API 102",
                headerDetail = "请在 LSPosed 管理器中启用「安卓反重力汉化」，确认作用域已勾选 " +
                    "${GeneratedZhDict.TARGET_PACKAGE}，然后重新打开本页面或重启 Antigravity。\n\n" +
                    "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数",
                prefs = null,
                unavailableHint = "当前尚未连接到 libxposed 框架服务（XposedService）。\n" +
                    "在 LSPosed 管理器中启用本模块并重新进入本页即可在线修改开关与热补丁词典。\n" +
                    "（即使不修改任何设置，启用模块后默认即全量生效。）"
            )
        }

        val apiVer = runCatching { svc.apiVersion }.getOrDefault(0)
        val fwName = runCatching { svc.frameworkName }.getOrDefault("LSPosed")
        val fwVer = runCatching { svc.frameworkVersion }.getOrDefault("")
        val props = runCatching { svc.frameworkProperties }.getOrDefault(0L)
        val hasRemote = (props and XposedService.PROP_CAP_REMOTE) != 0L
        val scope = runCatching { svc.scope }.getOrDefault(emptyList())
        val inScope = scope.contains(GeneratedZhDict.TARGET_PACKAGE)

        val remotePrefs = if (hasRemote) {
            runCatching { svc.getRemotePreferences(ModuleConfig.PREFS_NAME) }.getOrNull()
        } else {
            null
        }

        val targets = if (apiVer >= XposedService.API_102) {
            runCatching { svc.runningTargets }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val staleCount = targets.count { it.state == HookedTarget.State.STALE }

        val scopeText = if (inScope) "已勾选 Antigravity 作用域" else "尚未勾选 Antigravity 作用域"
        val targetLine = if (apiVer >= XposedService.API_102 && targets.isNotEmpty()) {
            val staleTag = if (staleCount > 0) "（其中 $staleCount 个可热重载）" else "（均为最新版本）"
            "\n运行中目标进程：${targets.size} 个$staleTag"
        } else {
            ""
        }

        val detail = "$fwName $fwVer · API $apiVer · $scopeText\n" +
            "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数" +
            "（英文回退 ${GeneratedZhDict.EN_FALLBACK_COUNT} 条）\n" +
            "适配基线：${GeneratedZhDict.SOURCE_VERSION}（支持远程配置实时同步与热重载）$targetLine"

        return StatusSnapshot(
            isActive = true,
            modeBadge = "Modern API $apiVer",
            headerDetail = detail,
            prefs = remotePrefs,
            unavailableHint = "当前框架未开启远程配置能力（PROP_CAP_REMOTE），模块将使用默认全量汉化配置运行。",
            canRequestScope = !inScope,
            canHotReload = apiVer >= XposedService.API_102 && targets.isNotEmpty(),
            runningTargetCount = targets.size,
            staleTargetCount = staleCount
        )
    }

    fun requestScope(onResult: (Boolean, String) -> Unit) {
        val svc = ModuleApp.service
        if (svc == null) {
            onResult(false, "框架服务未连接")
            return
        }
        try {
            svc.requestScope(
                listOf(GeneratedZhDict.TARGET_PACKAGE),
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: List<String>) {
                        onResult(true, "已批准作用域：${approved.joinToString()}")
                    }

                    override fun onScopeRequestFailed(message: String) {
                        onResult(false, "作用域申请失败：$message")
                    }
                }
            )
        } catch (t: Throwable) {
            onResult(false, "申请异常：${t.message}")
        }
    }

    fun hotReloadAll(onResult: (String) -> Unit) {
        val svc = ModuleApp.service
        if (svc == null) {
            onResult("框架服务未连接")
            return
        }
        try {
            if (svc.apiVersion < XposedService.API_102) {
                onResult("当前框架版本不支持 API 102 热重载")
                return
            }
            val targets = svc.runningTargets
            if (targets.isEmpty()) {
                onResult("当前没有运行中的 Antigravity 进程")
                return
            }
            for (target in targets) {
                svc.hotReloadModule(target, null) { proc, res ->
                    onResult("热重载 ${proc.processName}：${res.status}${res.message?.let { " ($it)" } ?: ""}")
                }
            }
        } catch (t: Throwable) {
            onResult("热重载失败：${t.message}")
        }
    }
}
