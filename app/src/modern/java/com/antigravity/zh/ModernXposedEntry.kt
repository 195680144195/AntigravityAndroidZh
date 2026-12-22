/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.SharedPreferences
import android.content.res.Resources
import android.content.res.TypedArray
import android.text.Annotation
import android.text.Spanned
import android.util.Log
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface
import java.lang.reflect.Method
import java.util.concurrent.atomic.AtomicInteger

/**
 * Modern libxposed (API 101 / 102) entry point for AntigravityAndroidZh.
 *
 * Highlights:
 *  - Zero legacy de.robv.android.xposed API usage (no LSPosed deprecation warnings).
 *  - Hooks ONLY stable Android Framework Resources & TypedArray methods with PROTECTIVE exception mode.
 *  - Live config synchronization via RemotePreferences + OnSharedPreferenceChangeListener.
 *  - Full API 102 atomic hot reload (onHotReloading / onHotReloaded with HookHandle.replaceHook).
 */
class ModernXposedEntry : XposedModule() {

    companion object {
        private const val TAG = "AntigravityAndroidZh"
        private const val TARGET_PACKAGE = GeneratedZhDict.TARGET_PACKAGE
        private const val MAX_ERROR_LOGS = 16

        private const val HOOK_RES_GET_TEXT_1 = "res_getText_1"
        private const val HOOK_RES_GET_TEXT_2 = "res_getText_2"
        private const val HOOK_RES_GET_STRING_1 = "res_getString_1"
        private const val HOOK_RES_GET_QTY_TEXT = "res_getQuantityText"
        private const val HOOK_RES_GET_QTY_STRING = "res_getQuantityString"
        private const val HOOK_TA_GET_TEXT = "ta_getText"
        private const val HOOK_TA_GET_STRING = "ta_getString"
    }

    private class ThreadHookState {
        var inHookDepth: Int = 0
        var delegatingDepth: Int = 0
        var lastTranslated: String? = null
    }

    private val lock = Any()
    private val threadState = ThreadLocal<ThreadHookState>()
    private val errorLogCount = AtomicInteger(0)

    @Volatile
    private var hooksInstalled = false

    @Volatile
    private var engine: TranslationEngine? = null

    @Volatile
    private var currentConfig: ModuleConfig.Config = ModuleConfig.Config()

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, _ ->
        currentConfig = ModuleConfig.fromSharedPreferences(prefs)
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        if (!param.isFirstPackage) return
        val pkg = param.packageName
        if (pkg != TARGET_PACKAGE && !pkg.startsWith("$TARGET_PACKAGE.")) return

        synchronized(lock) {
            if (hooksInstalled) return
            initRuntime()
            installAllHooks(existingHandles = emptyList())
            hooksInstalled = true
            log(
                Log.INFO,
                TAG,
                "Loaded (API $apiVersion) for $pkg: " +
                    "${GeneratedZhDict.STRINGS_COUNT} strings, ${GeneratedZhDict.PLURALS_COUNT} plurals"
            )
        }
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        synchronized(lock) {
            // Pass classloader-neutral Boolean state so the new generation knows whether hooks were active
            param.setSavedInstanceState(hooksInstalled)
            try {
                remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
            } catch (_: Throwable) {
            }
            remotePrefs = null
            threadState.remove()
        }
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        synchronized(lock) {
            if (param.isSystemServer) {
                param.oldHookHandles.forEach { runCatching { it.unhook() } }
                return
            }
            val wasActive = (param.savedInstanceState as? Boolean) == true || param.oldHookHandles.isNotEmpty()
            val proc = param.processName
            val matchesTarget = proc == TARGET_PACKAGE || proc.startsWith("$TARGET_PACKAGE:")
            if (!wasActive && !matchesTarget) {
                param.oldHookHandles.forEach { runCatching { it.unhook() } }
                return
            }

            initRuntime()
            installAllHooks(existingHandles = param.oldHookHandles)
            hooksInstalled = true
            log(
                Log.INFO,
                TAG,
                "Hot-reloaded (API $apiVersion) in $proc: " +
                    "${GeneratedZhDict.STRINGS_COUNT} strings, ${GeneratedZhDict.PLURALS_COUNT} plurals"
            )
        }
    }

    private fun initRuntime() {
        engine = TranslationEngine(logger = { msg -> log(Log.INFO, TAG, msg) })
        initRemotePrefs()
    }

    private fun initRemotePrefs() {
        try {
            if ((frameworkProperties and XposedInterface.PROP_CAP_REMOTE) == 0L) {
                remotePrefs = null
                currentConfig = ModuleConfig.Config()
                return
            }
            val prefs = getRemotePreferences(ModuleConfig.PREFS_NAME)
            // Register listener BEFORE initial read so concurrent updates are never missed
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
            remotePrefs = prefs
            currentConfig = ModuleConfig.fromSharedPreferences(prefs)
        } catch (t: Throwable) {
            remotePrefs = null
            currentConfig = ModuleConfig.Config()
            log(Log.WARN, TAG, "Failed to initialize RemotePreferences; using defaults", t)
        }
    }

    private data class HookSpec(
        val id: String,
        val owner: Class<*>,
        val methodName: String,
        val paramTypes: Array<Class<*>>,
        val hooker: XposedInterface.Hooker
    )

    private fun buildHookSpecs(): List<HookSpec> = listOf(
        HookSpec(
            id = HOOK_RES_GET_TEXT_1,
            owner = Resources::class.java,
            methodName = "getText",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!),
            hooker = makeResourceHooker(isPlural = false, hasDefaultArg = false, isDelegatingStringWrapper = false)
        ),
        HookSpec(
            id = HOOK_RES_GET_TEXT_2,
            owner = Resources::class.java,
            methodName = "getText",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!, CharSequence::class.java),
            hooker = makeResourceHooker(isPlural = false, hasDefaultArg = true, isDelegatingStringWrapper = false)
        ),
        HookSpec(
            id = HOOK_RES_GET_STRING_1,
            owner = Resources::class.java,
            methodName = "getString",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!),
            hooker = makeResourceHooker(isPlural = false, hasDefaultArg = false, isDelegatingStringWrapper = true)
        ),
        HookSpec(
            id = HOOK_RES_GET_QTY_TEXT,
            owner = Resources::class.java,
            methodName = "getQuantityText",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
            hooker = makeResourceHooker(isPlural = true, hasDefaultArg = false, isDelegatingStringWrapper = false)
        ),
        HookSpec(
            id = HOOK_RES_GET_QTY_STRING,
            owner = Resources::class.java,
            methodName = "getQuantityString",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!),
            hooker = makeResourceHooker(isPlural = true, hasDefaultArg = false, isDelegatingStringWrapper = true)
        ),
        HookSpec(
            id = HOOK_TA_GET_TEXT,
            owner = TypedArray::class.java,
            methodName = "getText",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!),
            hooker = makeTypedArrayHooker()
        ),
        HookSpec(
            id = HOOK_TA_GET_STRING,
            owner = TypedArray::class.java,
            methodName = "getString",
            paramTypes = arrayOf(Int::class.javaPrimitiveType!!),
            hooker = makeTypedArrayHooker()
        )
    )

    private fun installAllHooks(existingHandles: List<XposedInterface.HookHandle>) {
        val specs = buildHookSpecs()
        val specsById = specs.associateBy { it.id }
        val replacedIds = HashSet<String>()

        if (existingHandles.isNotEmpty() && apiVersion >= XposedInterface.API_102) {
            for (oldHandle in existingHandles) {
                val id = oldHandle.id
                val spec = if (id != null) specsById[id] else null
                if (spec != null) {
                    try {
                        oldHandle.replaceHook(spec.hooker)
                        replacedIds.add(spec.id)
                    } catch (t: Throwable) {
                        log(Log.WARN, TAG, "Failed to replace hook $id, reinstalling", t)
                        runCatching { oldHandle.unhook() }
                    }
                } else {
                    runCatching { oldHandle.unhook() }
                }
            }
        } else {
            for (oldHandle in existingHandles) {
                runCatching { oldHandle.unhook() }
            }
        }

        for (spec in specs) {
            if (spec.id in replacedIds) continue
            installSingleHook(spec)
        }
    }

    private fun installSingleHook(spec: HookSpec) {
        val method: Method = try {
            spec.owner.getDeclaredMethod(spec.methodName, *spec.paramTypes)
        } catch (_: NoSuchMethodException) {
            try {
                spec.owner.getMethod(spec.methodName, *spec.paramTypes)
            } catch (t: Throwable) {
                log(Log.WARN, TAG, "Method not found: ${spec.owner.simpleName}.${spec.methodName}", t)
                return
            }
        }

        try {
            val builder = hook(method)
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            if (apiVersion >= XposedInterface.API_102) {
                builder.setId(spec.id)
            }
            builder.intercept(spec.hooker)
        } catch (t: Throwable) {
            log(Log.ERROR, TAG, "Failed to hook ${spec.owner.simpleName}.${spec.methodName}", t)
        }
    }

    private fun obtainState(): ThreadHookState {
        var st = threadState.get()
        if (st == null) {
            st = ThreadHookState()
            threadState.set(st)
        }
        return st
    }

    private fun cleanupStateIfIdle(st: ThreadHookState) {
        if (st.inHookDepth <= 0 && st.delegatingDepth <= 0) {
            st.lastTranslated = null
            threadState.remove()
        }
    }

    private fun logHookErrorThrottled(context: String, e: Exception) {
        if (errorLogCount.incrementAndGet() <= MAX_ERROR_LOGS) {
            log(Log.WARN, TAG, "Hook error in $context", e)
        }
    }

    private fun makeResourceHooker(
        isPlural: Boolean,
        hasDefaultArg: Boolean,
        isDelegatingStringWrapper: Boolean
    ): XposedInterface.Hooker = XposedInterface.Hooker { chain ->
        val originalResult: Any? = if (isDelegatingStringWrapper) {
            val st = obtainState()
            st.delegatingDepth++
            st.lastTranslated = null
            try {
                chain.proceed()
            } catch (t: Throwable) {
                st.delegatingDepth--
                if (st.delegatingDepth <= 0) {
                    st.lastTranslated = null
                }
                cleanupStateIfIdle(st)
                throw t
            }.also {
                st.delegatingDepth--
            }
        } else {
            chain.proceed()
        }

        val st = obtainState()
        if (st.inHookDepth > 0) {
            cleanupStateIfIdle(st)
            return@Hooker originalResult
        }

        st.inHookDepth++
        try {
            val eng = engine ?: return@Hooker originalResult
            val res = chain.thisObject as? Resources ?: return@Hooker originalResult
            val resId = chain.getArg(0) as? Int ?: return@Hooker originalResult
            val result = originalResult as? CharSequence ?: return@Hooker originalResult

            if (isDelegatingStringWrapper) {
                val last = st.lastTranslated
                st.lastTranslated = null
                if (last != null && last === result) {
                    return@Hooker originalResult
                }
            }

            if (hasDefaultArg) {
                val defaultValue = chain.getArg(1) as? CharSequence
                if (defaultValue != null && result === defaultValue) {
                    return@Hooker originalResult
                }
            }

            if (hasAnnotationSpans(result)) return@Hooker originalResult

            val translated = eng.translate(
                resources = res,
                resId = resId,
                original = result,
                isPlural = isPlural,
                config = currentConfig
            )
            if (translated != null) {
                if (!isDelegatingStringWrapper && st.delegatingDepth > 0) {
                    st.lastTranslated = translated
                }
                return@Hooker translated
            }
            originalResult
        } catch (e: Exception) {
            logHookErrorThrottled("Resources", e)
            originalResult
        } finally {
            st.inHookDepth--
            if (isDelegatingStringWrapper && st.delegatingDepth <= 0) {
                st.lastTranslated = null
            }
            cleanupStateIfIdle(st)
        }
    }

    private fun makeTypedArrayHooker(): XposedInterface.Hooker = XposedInterface.Hooker { chain ->
        val originalResult = chain.proceed()
        val st = obtainState()
        if (st.inHookDepth > 0) {
            cleanupStateIfIdle(st)
            return@Hooker originalResult
        }

        st.inHookDepth++
        try {
            val eng = engine ?: return@Hooker originalResult
            val ta = chain.thisObject as? TypedArray ?: return@Hooker originalResult
            val index = chain.getArg(0) as? Int ?: return@Hooker originalResult
            val result = originalResult as? CharSequence ?: return@Hooker originalResult

            if (hasAnnotationSpans(result)) return@Hooker originalResult

            val resId = try {
                ta.getResourceId(index, 0)
            } catch (_: Exception) {
                0
            }
            if (resId == 0) return@Hooker originalResult

            val translated = eng.translate(
                resources = ta.resources,
                resId = resId,
                original = result,
                isPlural = false,
                config = currentConfig
            )
            translated ?: originalResult
        } catch (e: Exception) {
            logHookErrorThrottled("TypedArray", e)
            originalResult
        } finally {
            st.inHookDepth--
            cleanupStateIfIdle(st)
        }
    }

    private fun hasAnnotationSpans(cs: CharSequence): Boolean {
        if (cs !is Spanned) return false
        return try {
            cs.getSpans(0, cs.length, Annotation::class.java).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }
}
