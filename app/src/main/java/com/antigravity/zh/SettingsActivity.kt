/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.annotation.SuppressLint
import android.app.Activity
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * Lightweight zero-dependency settings screen shared across Modern (API 101/102)
 * and Legacy (API 82/93) flavors via [PrefsBridge].
 */
class SettingsActivity : Activity() {

    private var lastActiveState: Boolean? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        renderUi()
    }

    override fun onStart() {
        super.onStart()
        PrefsBridge.attach {
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    renderUi()
                }
            }
        }
    }

    override fun onStop() {
        PrefsBridge.detach()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val snap = PrefsBridge.snapshot(this)
        if (lastActiveState != null && lastActiveState != snap.isActive) {
            renderUi()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun renderUi() {
        val snap = PrefsBridge.snapshot(this)
        lastActiveState = snap.isActive

        val root = ScrollView(this).apply {
            isFillViewport = true
            clipToPadding = false
        }

        val basePad = dp(16)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(basePad, basePad, basePad, basePad)
        }

        root.setOnApplyWindowInsetsListener { _, insets ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val mask = WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime()
                val ins = insets.getInsets(mask)
                container.setPadding(
                    basePad + ins.left,
                    basePad + ins.top,
                    basePad + ins.right,
                    basePad + ins.bottom
                )
            } else {
                @Suppress("DEPRECATION")
                container.setPadding(
                    basePad + insets.systemWindowInsetLeft,
                    basePad + insets.systemWindowInsetTop,
                    basePad + insets.systemWindowInsetRight,
                    basePad + insets.systemWindowInsetBottom
                )
            }
            insets
        }

        // Top header
        container.addView(
            TextView(this).apply {
                text = "安卓反重力汉化"
                setTypeface(typeface, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            }
        )
        container.addView(
            makeSubtitle(
                "Google Antigravity Android · ${snap.modeBadge} · v${BuildConfig.VERSION_NAME}"
            )
        )
        container.addView(spacer(14))

        // Status card
        val statusCard = makeCard(
            bgColor = if (snap.isActive) 0x221E8E3E else 0x22E37400,
            strokeColor = if (snap.isActive) 0xFF1E8E3E.toInt() else 0xFFE37400.toInt()
        ).apply {
            addView(makeTitle(if (snap.isActive) "模块已激活" else "模块尚未激活"))
            addView(makeSubtitle(snap.headerDetail))

            if (snap.canRequestScope || snap.canHotReload) {
                addView(spacer(10))
                val actionRow = LinearLayout(this@SettingsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                if (snap.canRequestScope) {
                    val reqBtn = Button(this@SettingsActivity).apply {
                        text = "申请添加作用域"
                        setOnClickListener {
                            PrefsBridge.requestScope { ok, msg ->
                                runOnUiThread {
                                    toast(msg)
                                    if (ok) renderUi()
                                }
                            }
                        }
                    }
                    actionRow.addView(reqBtn)
                }
                if (snap.canHotReload) {
                    if (snap.canRequestScope) {
                        actionRow.addView(spacerHorizontal(8))
                    }
                    val reloadBtn = Button(this@SettingsActivity).apply {
                        text = if (snap.staleTargetCount > 0) {
                            "热重载模块 (${snap.staleTargetCount})"
                        } else {
                            "热重载运行进程"
                        }
                        setOnClickListener {
                            PrefsBridge.hotReloadAll { msg ->
                                runOnUiThread {
                                    toast(msg)
                                    renderUi()
                                }
                            }
                        }
                    }
                    actionRow.addView(reloadBtn)
                }
                addView(actionRow)
            }
        }
        container.addView(statusCard)
        container.addView(spacer(12))

        val sp = snap.prefs
        if (sp == null) {
            val notice = makeCard(0x14808080, 0x44808080).apply {
                addView(makeTitle("配置暂不可写入"))
                addView(makeSubtitle(snap.unavailableHint))
            }
            container.addView(notice)
        } else {
            val syncHint = if (BuildConfig.IS_MODERN_API) {
                "修改设置后通过 RemotePreferences 实时同步至 Antigravity，重新打开界面即可生效。"
            } else {
                "修改设置后，强行停止并重新打开 Antigravity 即可生效（部分界面几秒内自动刷新）。"
            }

            val optionsCard = makeCard(0x12808080, 0x33808080).apply {
                addView(makeTitle("汉化与兼容选项"))
                addView(makeSubtitle(syncHint))
                addView(spacer(8))

                addView(
                    makeSwitchRow(
                        title = "启用汉化",
                        subtitle = "关闭后立即恢复 Antigravity 原始文本",
                        checked = sp.getBoolean(ModuleConfig.KEY_ENABLED, true)
                    ) { sp.edit().putBoolean(ModuleConfig.KEY_ENABLED, it).commit() }
                )

                addView(
                    makeSwitchRow(
                        title = "优先保留官方中文翻译",
                        subtitle = "推荐开启：若未来官方更新补全了中文，自动让位给官方译文",
                        checked = sp.getBoolean(ModuleConfig.KEY_RESPECT_OFFICIAL_ZH, true)
                    ) { sp.edit().putBoolean(ModuleConfig.KEY_RESPECT_OFFICIAL_ZH, it).commit() }
                )

                addView(
                    makeSwitchRow(
                        title = "启用英文原文回退匹配",
                        subtitle = "推荐开启：即使未来版本改名或混淆资源名，仍能按英文原文汉化",
                        checked = sp.getBoolean(ModuleConfig.KEY_ENABLE_TEXT_FALLBACK, true)
                    ) { sp.edit().putBoolean(ModuleConfig.KEY_ENABLE_TEXT_FALLBACK, it).commit() }
                )

                addView(
                    makeSwitchRow(
                        title = "记录未汉化词条（调试）",
                        subtitle = "在 LSPosed 日志中输出新版本新增的未汉化资源名与英文原文",
                        checked = sp.getBoolean(ModuleConfig.KEY_LOG_MISSING, false)
                    ) { sp.edit().putBoolean(ModuleConfig.KEY_LOG_MISSING, it).commit() }
                )
            }
            container.addView(optionsCard)
            container.addView(spacer(12))

            val customCard = makeCard(0x12808080, 0x33808080).apply {
                addView(makeTitle("自定义热补丁词典（JSON）"))
                addView(
                    makeSubtitle(
                        "未来 App 更新新增文案时，可直接在此添加覆盖条目（键支持资源名或英文原文，值必须为非空字符串），无需重新编译模块。\n" +
                            "示例：{\"new_button_label\": \"新按钮\", \"New feature\": \"新功能\"}"
                    )
                )
                addView(spacer(8))

                val editor = EditText(this@SettingsActivity).apply {
                    setText(sp.getString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "") ?: "")
                    hint = "{\n  \"example_key\": \"自定义译文\"\n}"
                    inputType = InputType.TYPE_CLASS_TEXT or
                        InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                        InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                    minLines = 4
                    maxLines = 10
                    isVerticalScrollBarEnabled = true
                    gravity = Gravity.TOP or Gravity.START
                    typeface = Typeface.MONOSPACE
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                    setOnTouchListener { v, event ->
                        if (v.canScrollVertically(1) || v.canScrollVertically(-1)) {
                            v.parent?.requestDisallowInterceptTouchEvent(
                                event.action != MotionEvent.ACTION_UP && event.action != MotionEvent.ACTION_CANCEL
                            )
                        }
                        false
                    }
                }
                addView(editor)
                addView(spacer(8))

                val btnRow = LinearLayout(this@SettingsActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                val saveBtn = Button(this@SettingsActivity).apply {
                    text = "校验并保存"
                    setOnClickListener {
                        val raw = editor.text.toString().trim()
                        if (raw.isEmpty()) {
                            sp.edit().putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "").commit()
                            toast("已保存（自定义覆盖已清空）")
                            return@setOnClickListener
                        }
                        try {
                            val obj = JSONObject(raw)
                            val sanitized = JSONObject()
                            val iter = obj.keys()
                            while (iter.hasNext()) {
                                val k = iter.next()
                                val v = obj.opt(k)
                                if (k.isEmpty() || v !is String || v.isEmpty()) {
                                    toast("格式错误：键 \"$k\" 的值必须为非空字符串")
                                    return@setOnClickListener
                                }
                                sanitized.put(k, v)
                            }
                            val pretty = sanitized.toString(2)
                            sp.edit().putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, pretty).commit()
                            editor.setText(pretty)
                            toast("保存成功：共 ${sanitized.length()} 条自定义覆盖")
                        } catch (e: Throwable) {
                            toast("JSON 格式错误：${e.message}")
                        }
                    }
                }
                val clearBtn = Button(this@SettingsActivity).apply {
                    text = "清空"
                    setOnClickListener {
                        editor.setText("")
                        sp.edit().putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "").commit()
                        toast("已清空自定义覆盖")
                    }
                }
                btnRow.addView(saveBtn)
                btnRow.addView(spacerHorizontal(8))
                btnRow.addView(clearBtn)
                addView(btnRow)
            }
            container.addView(customCard)
        }

        container.addView(spacer(12))
        container.addView(
            makeCard(0x0D808080, 0x22808080).apply {
                addView(makeTitle("防失效兼容设计说明"))
                addView(
                    makeSubtitle(
                        "1. 仅 Hook Android 系统框架层 Resources / TypedArray 稳定 API，不依赖任何混淆类或资源 ID。\n" +
                            "2. 无需开启 LSPosed「资源钩子」，同时提供 Modern API 101/102 版与 Legacy API 82/93 版。\n" +
                            "3. 按 AssetManager 独立缓存并校验包名与资源类型，防止跨包污染与非文本资源误替换。\n" +
                            "4. 优先按未混淆资源名匹配，未命中时自动回退至英文原文精确匹配，并内置运行时占位符安全守卫。"
                    )
                )
            }
        )

        container.addView(spacer(12))
        container.addView(
            makeCard(0x0D808080, 0x22808080).apply {
                addView(makeTitle("开源协议与作者"))
                addView(
                    makeSubtitle(
                        "原作者：msls1441（github.com/195680144195/AntigravityAndroidZh）\n" +
                            "协议：GNU GPL v3.0 — 任何修改与二次分发均须保持开源并保留原作者署名。"
                    )
                )
            }
        )

        root.addView(container)
        setContentView(root)
    }

    private fun makeCard(bgColor: Int, strokeColor: Int): LinearLayout {
        val bg = GradientDrawable().apply {
            setColor(bgColor)
            setStroke(dp(1), strokeColor)
            cornerRadius = dp(12).toFloat()
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = bg
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
        }
    }

    private fun makeTitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTypeface(typeface, Typeface.BOLD)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
    }

    private fun makeSubtitle(text: String): TextView = TextView(this).apply {
        this.text = text
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
        alpha = 0.85f
        setPadding(0, dp(4), 0, 0)
    }

    private fun makeSwitchRow(
        title: String,
        subtitle: String,
        checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(8))
        }
        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        textCol.addView(
            TextView(this).apply {
                text = title
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            }
        )
        textCol.addView(makeSubtitle(subtitle))

        val sw = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked -> onChange(isChecked) }
        }
        row.addView(textCol)
        row.addView(spacerHorizontal(8))
        row.addView(sw)
        return row
    }

    private fun spacer(heightDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(heightDp))
    }

    private fun spacerHorizontal(widthDp: Int): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(dp(widthDp), LinearLayout.LayoutParams.WRAP_CONTENT)
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }
}
