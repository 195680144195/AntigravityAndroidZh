/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 1568 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.content.res.Resources
import android.content.res.TypedArray
import android.text.Annotation
import android.text.Spanned
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * LSPosed / Xposed entry point for AntigravityAndroidZh.
 *
 * Compatibility design:
 *  - Hooks ONLY stable public Android Framework APIs (Resources & TypedArray).
 *  - ZERO obfuscated target-app class hooks, ZERO hardcoded resource IDs.
 *  - Does NOT require XResources / "Enable Resources Hook", so it works across
 *    LSPosed, JingMatrix LSPosed, LSPatch, and Android 8–16 out of the box.
 */
class XposedEntry : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "[AntigravityAndroidZh]"
        private const val TARGET_PACKAGE = GeneratedZhDict.TARGET_PACKAGE

        @Volatile
        private var hooksInstalled = false

        private val inHook: ThreadLocal<Boolean> = ThreadLocal.withInitial { false }

        // Tracks exact String reference just returned by getText/getQuantityText so
        // delegating getString/getQuantityString calls never double-translate.
        private val lastTranslatedText: ThreadLocal<String?> = ThreadLocal()

        @Volatile
        private var engine: TranslationEngine? = null
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName ?: return

        // 1. Optional self-hook (if self-scoped in legacy Xposed / EdXposed)
        if (pkg == BuildConfig.APPLICATION_ID) {
            installSelfHook(lpparam.classLoader)
            return
        }

        // 2. Hook target Google Antigravity package (and any variant sharing package prefix)
        if (pkg != TARGET_PACKAGE && !pkg.startsWith("$TARGET_PACKAGE.")) {
            return
        }

        synchronized(XposedEntry::class.java) {
            if (hooksInstalled) return
            try {
                ModulePrefs.init()
                engine = TranslationEngine(logger = { msg -> XposedBridge.log(msg) })
                installResourceHooks()
                installTypedArrayHooks()
                hooksInstalled = true
                XposedBridge.log(
                    "$TAG Loaded for $pkg (process=${lpparam.processName}): " +
                        "${GeneratedZhDict.STRINGS_COUNT} strings, ${GeneratedZhDict.PLURALS_COUNT} plurals"
                )
            } catch (t: Throwable) {
                XposedBridge.log("$TAG Failed to initialize hooks: $t")
            }
        }
    }

    private fun installSelfHook(classLoader: ClassLoader) {
        try {
            XposedHelpers.findAndHookMethod(
                ModuleStatus::class.java.name,
                classLoader,
                "isActive",
                XC_MethodReplacement.returnConstant(true)
            )
            XposedHelpers.findAndHookMethod(
                ModuleStatus::class.java.name,
                classLoader,
                "hookApiVersion",
                XC_MethodReplacement.returnConstant(XposedBridge.getXposedVersion())
            )
        } catch (t: Throwable) {
            XposedBridge.log("$TAG Self-hook failed: $t")
        }
    }

    private fun installResourceHooks() {
        val resClass = Resources::class.java

        // Resources.getText(int id) -> primary entry for getText, getString(id), getString(id, args), Compose stringResource
        safeHook(resClass, "getText", Int::class.javaPrimitiveType!!) { param ->
            handleResourceResult(param, isPlural = false, defaultValue = null, isDelegatingStringWrapper = false)
        }

        // Resources.getText(int id, CharSequence def) -> calls AssetManager directly in AOSP
        safeHook(resClass, "getText", Int::class.javaPrimitiveType!!, CharSequence::class.java) { param ->
            handleResourceResult(
                param,
                isPlural = false,
                defaultValue = param.args[1] as? CharSequence,
                isDelegatingStringWrapper = false
            )
        }

        // Resources.getString(int id) -> idempotent safety net for OEM/custom Resources subclasses
        safeHook(resClass, "getString", Int::class.javaPrimitiveType!!) { param ->
            handleResourceResult(param, isPlural = false, defaultValue = null, isDelegatingStringWrapper = true)
        }

        // Resources.getQuantityText(int id, int quantity) -> primary entry for plurals & Compose pluralStringResource
        safeHook(resClass, "getQuantityText", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!) { param ->
            handleResourceResult(param, isPlural = true, defaultValue = null, isDelegatingStringWrapper = false)
        }

        // Resources.getQuantityString(int id, int quantity) -> idempotent safety net for OEM/custom Resources subclasses
        safeHook(resClass, "getQuantityString", Int::class.javaPrimitiveType!!, Int::class.javaPrimitiveType!!) { param ->
            handleResourceResult(param, isPlural = true, defaultValue = null, isDelegatingStringWrapper = true)
        }
    }

    private fun installTypedArrayHooks() {
        val taClass = TypedArray::class.java

        // XML-inflated Android views read attributes via TypedArray without calling Resources.getText
        safeHook(taClass, "getText", Int::class.javaPrimitiveType!!) { param ->
            handleTypedArrayResult(param)
        }

        safeHook(taClass, "getString", Int::class.javaPrimitiveType!!) { param ->
            handleTypedArrayResult(param)
        }
    }

    private fun safeHook(
        clazz: Class<*>,
        methodName: String,
        vararg paramTypes: Any,
        afterAction: (XC_MethodHook.MethodHookParam) -> Unit
    ) {
        try {
            val args = Array<Any>(paramTypes.size + 1) { i ->
                if (i < paramTypes.size) {
                    paramTypes[i]
                } else {
                    object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            if (inHook.get() == true) return
                            inHook.set(true)
                            try {
                                afterAction(param)
                            } catch (_: Throwable) {
                                // Never crash target app
                            } finally {
                                inHook.set(false)
                            }
                        }
                    }
                }
            }
            XposedHelpers.findAndHookMethod(clazz, methodName, *args)
        } catch (t: Throwable) {
            XposedBridge.log("$TAG Failed to hook ${clazz.simpleName}.$methodName: $t")
        }
    }

    private fun handleResourceResult(
        param: XC_MethodHook.MethodHookParam,
        isPlural: Boolean,
        defaultValue: CharSequence?,
        isDelegatingStringWrapper: Boolean
    ) {
        val eng = engine ?: return
        val res = param.thisObject as? Resources ?: return
        val resId = (param.args.firstOrNull() as? Int) ?: return
        val result = param.result as? CharSequence ?: return

        // Avoid double-translating when getString()/getQuantityString() simply returns getText().toString()
        if (isDelegatingStringWrapper) {
            val last = lastTranslatedText.get()
            if (last != null && last === result) {
                lastTranslatedText.set(null)
                return
            }
        }

        // If getText(id, def) returned the caller-provided default (not found), skip
        if (defaultValue != null && result === defaultValue) return

        // Preserve future Compose AnnotatedString XML <annotation> spans if Google introduces them
        if (hasAnnotationSpans(result)) return

        val translated = eng.translate(
            resources = res,
            resId = resId,
            original = result,
            isPlural = isPlural,
            config = ModulePrefs.get()
        )
        if (translated != null) {
            param.result = translated
            if (!isDelegatingStringWrapper) {
                lastTranslatedText.set(translated)
            }
        }
    }

    private fun handleTypedArrayResult(param: XC_MethodHook.MethodHookParam) {
        val eng = engine ?: return
        val ta = param.thisObject as? TypedArray ?: return
        val index = (param.args.firstOrNull() as? Int) ?: return
        val result = param.result as? CharSequence ?: return

        if (hasAnnotationSpans(result)) return

        val resId = try {
            ta.getResourceId(index, 0)
        } catch (_: Throwable) {
            0
        }
        if (resId == 0) return

        val translated = eng.translate(
            resources = ta.resources,
            resId = resId,
            original = result,
            isPlural = false,
            config = ModulePrefs.get()
        )
        if (translated != null) {
            param.result = translated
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
