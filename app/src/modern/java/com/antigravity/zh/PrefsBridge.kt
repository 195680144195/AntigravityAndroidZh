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
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/**
 * Flavor-specific bridge (Modern libxposed API 101/102 implementation).
 * All Binder IPC and preference writes execute on a single background executor so
 * the Main Thread is never blocked.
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
        Thread(r, "AntigravityZh-IPC").apply { isDaemon = true }
    }

    fun attach(onChanged: () -> Unit): Any {
        ModuleApp.addListener(onChanged)
        return onChanged
    }

    @Suppress("UNCHECKED_CAST")
    fun detach(token: Any?) {
        val listener = token as? (() -> Unit) ?: return
        ModuleApp.removeListener(listener)
    }

    fun loadSnapshotAsync(context: Context, onResult: (StatusSnapshot) -> Unit) {
        val appCtx = context.applicationContext
        ioExecutor.execute {
            val snap = buildSnapshot(appCtx)
            onResult(snap)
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

    private fun disconnectedSnapshot(targetInstalled: Boolean): StatusSnapshot {
        val installHint = if (targetInstalled) {
            "请在 LSPosed 管理器中启用「安卓反重力汉化」（静态作用域将自动生效），然后重启 Antigravity。"
        } else {
            "未检测到 Google Antigravity（${GeneratedZhDict.TARGET_PACKAGE}），安装并在 LSPosed 中启用模块后即可生效。"
        }
        return StatusSnapshot(
            isActive = false,
            modeBadge = "Modern API 102",
            headerDetail = "$installHint\n\n" +
                "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数",
            prefs = null,
            unavailableHint = "当前尚未连接到 libxposed 框架服务（XposedService）。\n" +
                "在 LSPosed 管理器中启用本模块并重新进入本页即可在线修改开关与热补丁词典。\n" +
                "（即使不修改任何设置，启用模块后默认即全量生效。）"
        )
    }

    private fun buildSnapshot(context: Context): StatusSnapshot {
        val targetInstalled = isTargetInstalled(context)
        val svc = ModuleApp.service ?: return disconnectedSnapshot(targetInstalled)

        // Probe Binder liveness first; never fabricate an "API 0" active state if Binder died
        val apiVer = try {
            svc.apiVersion
        } catch (_: Throwable) {
            return disconnectedSnapshot(targetInstalled)
        }
        if (apiVer <= 0) {
            return disconnectedSnapshot(targetInstalled)
        }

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

        val supportsHotReload = apiVer >= XposedService.API_102
        val targets = if (supportsHotReload) {
            runCatching { svc.runningTargets }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val staleCount = targets.count { it.state == HookedTarget.State.STALE }

        val scopeText = when {
            !targetInstalled -> "尚未安装 Google Antigravity"
            inScope -> "静态作用域已生效"
            else -> "请在 LSPosed 中确认已启用模块"
        }

        val caps = ArrayList<String>(2)
        if (hasRemote) caps.add("远程配置实时同步")
        if (supportsHotReload) caps.add("API 102 热重载")
        val capSuffix = if (caps.isNotEmpty()) "（支持${caps.joinToString("与")}）" else ""

        val targetLine = if (supportsHotReload && targets.isNotEmpty()) {
            val staleTag = if (staleCount > 0) "（其中 $staleCount 个待热重载）" else "（均为最新版本）"
            "\n运行中目标进程：${targets.size} 个$staleTag"
        } else {
            ""
        }

        val detail = "$fwName $fwVer · API $apiVer · $scopeText\n" +
            "内置词库：${GeneratedZhDict.STRINGS_COUNT} 条字符串 + ${GeneratedZhDict.PLURALS_COUNT} 条复数" +
            "（英文回退 ${GeneratedZhDict.EN_FALLBACK_COUNT} 条）\n" +
            "适配基线：${GeneratedZhDict.SOURCE_VERSION}$capSuffix$targetLine"

        return StatusSnapshot(
            isActive = true,
            modeBadge = "Modern API $apiVer",
            headerDetail = detail,
            prefs = remotePrefs,
            unavailableHint = "当前框架未开启远程配置能力（PROP_CAP_REMOTE），模块将使用默认全量汉化配置运行。",
            canHotReload = supportsHotReload && targets.isNotEmpty(),
            runningTargetCount = targets.size,
            staleTargetCount = staleCount
        )
    }

    fun hotReloadAllAsync(onSummary: (String) -> Unit) {
        ioExecutor.execute {
            val svc = ModuleApp.service
            if (svc == null) {
                onSummary("框架服务未连接")
                return@execute
            }
            try {
                if (svc.apiVersion < XposedService.API_102) {
                    onSummary("当前框架版本不支持 API 102 热重载")
                    return@execute
                }
                val targets = svc.runningTargets
                if (targets.isEmpty()) {
                    onSummary("当前没有运行中的 Antigravity 进程")
                    return@execute
                }
                val toReload = targets.filter { it.state == HookedTarget.State.STALE }.ifEmpty { targets }
                val remaining = AtomicInteger(toReload.size)
                val succeeded = AtomicInteger(0)
                val details = ArrayList<String>(toReload.size)

                for (target in toReload) {
                    svc.hotReloadModule(target, null) { proc, res ->
                        if (res.status == HotReloadResult.Status.SUCCEEDED) {
                            succeeded.incrementAndGet()
                        }
                        val statusText = localizeHotReloadStatus(res.status)
                        val msgPart = res.message?.let { "（$it）" } ?: ""
                        synchronized(details) {
                            details.add("${proc.processName}: $statusText$msgPart")
                        }
                        if (remaining.decrementAndGet() == 0) {
                            val okCount = succeeded.get()
                            val summary = if (toReload.size == 1) {
                                "热重载 ${details.firstOrNull().orEmpty()}"
                            } else {
                                "热重载完成：成功 $okCount/${toReload.size} 个进程"
                            }
                            onSummary(summary)
                        }
                    }
                }
            } catch (t: Throwable) {
                onSummary("热重载失败：${t.message}")
            }
        }
    }

    private fun localizeHotReloadStatus(status: HotReloadResult.Status): String = when (status) {
        HotReloadResult.Status.SUCCEEDED -> "成功"
        HotReloadResult.Status.FAILED -> "失败"
        HotReloadResult.Status.UNSUPPORTED -> "不支持"
        HotReloadResult.Status.IN_PROGRESS -> "正在重载中"
        HotReloadResult.Status.PROCESS_DIED -> "进程已退出"
    }
}
