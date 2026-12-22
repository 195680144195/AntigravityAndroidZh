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

        private const val HOOK_RES_GET_TEXT_1 = "res_getText_1"
        private const val HOOK_RES_GET_TEXT_2 = "res_getText_2"
        private const val HOOK_RES_GET_STRING_1 = "res_getString_1"
        private const val HOOK_RES_GET_QTY_TEXT = "res_getQuantityText"
        private const val HOOK_RES_GET_QTY_STRING = "res_getQuantityString"
        private const val HOOK_TA_GET_TEXT = "ta_getText"
        private const val HOOK_TA_GET_STRING = "ta_getString"
    }

    private val lock = Any()
    private val inHook: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }
    private val lastTranslatedText: ThreadLocal<String?> = ThreadLocal()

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
            try {
                remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefListener)
            } catch (_: Throwable) {
            }
            remotePrefs = null
            inHook.remove()
            lastTranslatedText.remove()
        }
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        synchronized(lock) {
            initRuntime()
            installAllHooks(existingHandles = param.oldHookHandles)
            hooksInstalled = true
            log(
                Log.INFO,
                TAG,
                "Hot-reloaded (API $apiVersion) in ${param.processName}: " +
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
                currentConfig = ModuleConfig.Config()
                return
            }
            val prefs = getRemotePreferences(ModuleConfig.PREFS_NAME)
            remotePrefs = prefs
            currentConfig = ModuleConfig.fromSharedPreferences(prefs)
            prefs.registerOnSharedPreferenceChangeListener(prefListener)
        } catch (_: Throwable) {
            currentConfig = ModuleConfig.Config()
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

    private fun makeResourceHooker(
        isPlural: Boolean,
        hasDefaultArg: Boolean,
        isDelegatingStringWrapper: Boolean
    ): XposedInterface.Hooker = XposedInterface.Hooker { chain ->
        val originalResult = chain.proceed()
        if (inHook.get() == true) return@Hooker originalResult
        inHook.set(true)
        try {
            val eng = engine ?: return@Hooker originalResult
            val res = chain.thisObject as? Resources ?: return@Hooker originalResult
            val resId = chain.getArg(0) as? Int ?: return@Hooker originalResult
            val result = originalResult as? CharSequence ?: return@Hooker originalResult

            if (isDelegatingStringWrapper) {
                val last = lastTranslatedText.get()
                if (last != null && last === result) {
                    lastTranslatedText.set(null)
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
                if (!isDelegatingStringWrapper) {
                    lastTranslatedText.set(translated)
                }
                return@Hooker translated
            }
            originalResult
        } catch (_: Throwable) {
            originalResult
        } finally {
            inHook.set(false)
        }
    }

    private fun makeTypedArrayHooker(): XposedInterface.Hooker = XposedInterface.Hooker { chain ->
        val originalResult = chain.proceed()
        if (inHook.get() == true) return@Hooker originalResult
        inHook.set(true)
        try {
            val eng = engine ?: return@Hooker originalResult
            val ta = chain.thisObject as? TypedArray ?: return@Hooker originalResult
            val index = chain.getArg(0) as? Int ?: return@Hooker originalResult
            val result = originalResult as? CharSequence ?: return@Hooker originalResult

            if (hasAnnotationSpans(result)) return@Hooker originalResult

            val resId = try {
                ta.getResourceId(index, 0)
            } catch (_: Throwable) {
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
        } catch (_: Throwable) {
            originalResult
        } finally {
            inHook.set(false)
        }
    }

    private fun hasAnnotationSpans(cs: CharSequence): Boolean {
        if (cs !is Spanned) return false
        return try {
            cs.getSpans(0, cs.length, Annotation::class.java).isNotEmpty()
        } catch (_: Throwable) {
            false
        }
    }
}
