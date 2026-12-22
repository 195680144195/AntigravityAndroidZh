/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import android.annotation.SuppressLint
import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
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
import java.lang.ref.WeakReference

/**
 * Lightweight zero-dependency settings screen shared across Modern (API 101/102)
 * and Legacy (API 93) flavors via [PrefsBridge].
 *
 * - All Binder IPC and preference writes run off the Main Thread.
 * - Status updates refresh in-place without wiping unsaved JSON editor drafts.
 * - Unsaved JSON drafts survive screen rotation and theme changes via onSaveInstanceState.
 */
class SettingsActivity : Activity() {

    companion object {
        private const val STATE_DRAFT_JSON = "draft_json"
        private const val STATE_DRAFT_DIRTY = "draft_dirty"
    }

    private var listenerToken: Any? = null
    private var hotReloadInFlight = false
    private var currentPrefs: SharedPreferences? = null

    private var draftJson: String? = null
    private var draftDirty: Boolean = false

    // Persistent view references updated in place
    private lateinit var subtitleView: TextView
    private lateinit var statusCardView: LinearLayout
    private lateinit var statusTitleView: TextView
    private lateinit var statusDetailView: TextView
    private lateinit var statusActionRow: LinearLayout
    private lateinit var hotReloadButton: Button
    private lateinit var prefsHostContainer: LinearLayout
    private var mountedPrefsAvailable: Boolean? = null
    private var editorView: EditText? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) {
            draftDirty = savedInstanceState.getBoolean(STATE_DRAFT_DIRTY, false)
            if (draftDirty) {
                draftJson = savedInstanceState.getString(STATE_DRAFT_JSON)
            }
        }
        buildBaseLayout()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_DRAFT_DIRTY, draftDirty)
        if (draftDirty) {
            outState.putString(STATE_DRAFT_JSON, editorView?.text?.toString() ?: draftJson)
        }
    }

    override fun onStart() {
        super.onStart()
        val ref = WeakReference(this)
        listenerToken = PrefsBridge.attach {
            val act = ref.get() ?: return@attach
            act.runOnUiThread {
                if (!act.isFinishing && !act.isDestroyed) {
                    act.refreshSnapshot()
                }
            }
        }
        refreshSnapshot()
    }

    override fun onStop() {
        PrefsBridge.detach(listenerToken)
        listenerToken = null
        super.onStop()
    }

    private fun refreshSnapshot() {
        val ref = WeakReference(this)
        PrefsBridge.loadSnapshotAsync(this) { snap ->
            val act = ref.get() ?: return@loadSnapshotAsync
            act.runOnUiThread {
                if (!act.isFinishing && !act.isDestroyed) {
                    act.applySnapshot(snap)
                }
            }
        }
    }

    private fun buildBaseLayout() {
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
                // On API 35+, edge-to-edge is enforced so we include IME insets directly;
                // on API 30-34, adjustResize already resizes the window, avoiding double padding.
                val mask = if (Build.VERSION.SDK_INT >= 35) {
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                } else {
                    WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
                }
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

        container.addView(
            TextView(this).apply {
                text = "安卓反重力汉化"
                setTypeface(typeface, Typeface.BOLD)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            }
        )
        subtitleView = makeSubtitle(
            "Google Antigravity Android · 加载中… · v${BuildConfig.VERSION_NAME}"
        )
        container.addView(subtitleView)
        container.addView(spacer(14))

        // Status card (updated in-place without recreating editor)
        statusTitleView = makeTitle("正在检测模块状态…")
        statusDetailView = makeSubtitle("正在连接框架服务并检查配置状态…")
        hotReloadButton = Button(this).apply {
            text = "热重载运行进程"
            setOnClickListener { triggerHotReload() }
        }
        statusActionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
            addView(hotReloadButton)
        }
        statusCardView = makeCard(0x14808080, 0x44808080).apply {
            addView(statusTitleView)
            addView(statusDetailView)
            addView(statusActionRow)
        }
        container.addView(statusCardView)
        container.addView(spacer(12))

        // Host container for either "unavailable notice" or "options + JSON editor"
        prefsHostContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        container.addView(prefsHostContainer)

        container.addView(spacer(12))
        container.addView(
            makeCard(0x0D808080, 0x22808080).apply {
                addView(makeTitle("防失效兼容设计说明"))
                addView(
                    makeSubtitle(
                        "1. 仅 Hook Android 系统框架层 Resources / TypedArray 稳定 API，不依赖任何混淆类或资源 ID。\n" +
                            "2. 无需开启 LSPosed「资源钩子」，同时提供 Modern API 101/102 版与 Legacy API 93 版。\n" +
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

    private fun applySnapshot(snap: PrefsBridge.StatusSnapshot) {
        subtitleView.text = "Google Antigravity Android · ${snap.modeBadge} · v${BuildConfig.VERSION_NAME}"
        statusCardView.background = makeCardDrawable(
            bgColor = if (snap.isActive) 0x221E8E3E else 0x22E37400,
            strokeColor = if (snap.isActive) 0xFF1E8E3E.toInt() else 0xFFE37400.toInt()
        )
        statusTitleView.text = if (snap.isActive) "模块已激活" else "模块尚未激活"
        statusDetailView.text = snap.headerDetail

        if (snap.canHotReload) {
            statusActionRow.visibility = View.VISIBLE
            hotReloadButton.isEnabled = !hotReloadInFlight
            hotReloadButton.text = when {
                hotReloadInFlight -> "正在热重载…"
                snap.staleTargetCount > 0 -> "热重载已更新模块 (${snap.staleTargetCount})"
                else -> "热重载运行进程 (${snap.runningTargetCount})"
            }
        } else {
            statusActionRow.visibility = View.GONE
        }

        val prefsAvailable = snap.prefs != null
        currentPrefs = snap.prefs
        if (mountedPrefsAvailable != prefsAvailable) {
            mountedPrefsAvailable = prefsAvailable
            mountPrefsSection(snap)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun mountPrefsSection(snap: PrefsBridge.StatusSnapshot) {
        prefsHostContainer.removeAllViews()
        editorView = null

        val sp = snap.prefs
        if (sp == null) {
            val notice = makeCard(0x14808080, 0x44808080).apply {
                addView(makeTitle("配置暂不可写入"))
                addView(makeSubtitle(snap.unavailableHint))
            }
            prefsHostContainer.addView(notice)
            return
        }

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
                ) { sw, value -> saveBooleanPref(sp, sw, ModuleConfig.KEY_ENABLED, value) }
            )

            addView(
                makeSwitchRow(
                    title = "优先保留官方中文翻译",
                    subtitle = "推荐开启：若未来官方更新补全了中文，自动让位给官方译文",
                    checked = sp.getBoolean(ModuleConfig.KEY_RESPECT_OFFICIAL_ZH, true)
                ) { sw, value -> saveBooleanPref(sp, sw, ModuleConfig.KEY_RESPECT_OFFICIAL_ZH, value) }
            )

            addView(
                makeSwitchRow(
                    title = "启用英文原文回退匹配",
                    subtitle = "推荐开启：即使未来版本改名或混淆资源名，仍能按英文原文汉化",
                    checked = sp.getBoolean(ModuleConfig.KEY_ENABLE_TEXT_FALLBACK, true)
                ) { sw, value -> saveBooleanPref(sp, sw, ModuleConfig.KEY_ENABLE_TEXT_FALLBACK, value) }
            )

            addView(
                makeSwitchRow(
                    title = "记录未汉化词条（调试）",
                    subtitle = "在 LSPosed 日志中输出新版本新增的未汉化资源名与英文原文",
                    checked = sp.getBoolean(ModuleConfig.KEY_LOG_MISSING, false)
                ) { sw, value -> saveBooleanPref(sp, sw, ModuleConfig.KEY_LOG_MISSING, value) }
            )
        }
        prefsHostContainer.addView(optionsCard)
        prefsHostContainer.addView(spacer(12))

        val savedJson = sp.getString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "") ?: ""
        val initialText = if (draftDirty && draftJson != null) draftJson!! else savedJson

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
                setText(initialText)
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
                        val action = event.actionMasked
                        v.parent?.requestDisallowInterceptTouchEvent(
                            action != MotionEvent.ACTION_UP && action != MotionEvent.ACTION_CANCEL
                        )
                    }
                    false
                }
                addTextChangedListener(object : TextWatcher {
                    override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                    override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                    override fun afterTextChanged(s: Editable?) {
                        draftJson = s?.toString().orEmpty()
                        draftDirty = true
                    }
                })
            }
            editorView = editor
            addView(editor)
            addView(spacer(8))

            val btnRow = LinearLayout(this@SettingsActivity).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val saveBtn = Button(this@SettingsActivity).apply {
                text = "校验并保存"
                setOnClickListener {
                    val activePrefs = currentPrefs ?: return@setOnClickListener
                    val raw = editor.text.toString().trim()
                    if (raw.isEmpty()) {
                        isEnabled = false
                        val ref = WeakReference(this@SettingsActivity)
                        PrefsBridge.writePrefsAsync(
                            activePrefs,
                            mutate = { it.putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "") },
                            onResult = { ok ->
                                val act = ref.get() ?: return@writePrefsAsync
                                act.runOnUiThread {
                                    isEnabled = true
                                    if (!act.isFinishing && !act.isDestroyed) {
                                        if (ok) {
                                            act.draftDirty = false
                                            act.draftJson = ""
                                            act.toast("已保存（自定义覆盖已清空）")
                                        } else {
                                            act.toast("保存失败：配置写入异常，请重试")
                                        }
                                    }
                                }
                            }
                        )
                        return@setOnClickListener
                    }

                    val pretty: String
                    val count: Int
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
                        pretty = sanitized.toString(2)
                        count = sanitized.length()
                    } catch (e: Throwable) {
                        toast("JSON 格式错误：${e.message}")
                        return@setOnClickListener
                    }

                    isEnabled = false
                    val ref = WeakReference(this@SettingsActivity)
                    PrefsBridge.writePrefsAsync(
                        activePrefs,
                        mutate = { it.putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, pretty) },
                        onResult = { ok ->
                            val act = ref.get() ?: return@writePrefsAsync
                            act.runOnUiThread {
                                isEnabled = true
                                if (!act.isFinishing && !act.isDestroyed) {
                                    if (ok) {
                                        editor.setText(pretty)
                                        act.draftDirty = false
                                        act.draftJson = pretty
                                        act.toast("保存成功：共 $count 条自定义覆盖")
                                    } else {
                                        act.toast("保存失败：配置写入异常，请重试")
                                    }
                                }
                            }
                        }
                    )
                }
            }
            val clearBtn = Button(this@SettingsActivity).apply {
                text = "清空"
                setOnClickListener {
                    val activePrefs = currentPrefs ?: return@setOnClickListener
                    isEnabled = false
                    val ref = WeakReference(this@SettingsActivity)
                    PrefsBridge.writePrefsAsync(
                        activePrefs,
                        mutate = { it.putString(ModuleConfig.KEY_CUSTOM_OVERRIDES, "") },
                        onResult = { ok ->
                            val act = ref.get() ?: return@writePrefsAsync
                            act.runOnUiThread {
                                isEnabled = true
                                if (!act.isFinishing && !act.isDestroyed) {
                                    if (ok) {
                                        editor.setText("")
                                        act.draftDirty = false
                                        act.draftJson = ""
                                        act.toast("已清空自定义覆盖")
                                    } else {
                                        act.toast("清空失败：配置写入异常，请重试")
                                    }
                                }
                            }
                        }
                    )
                }
            }
            btnRow.addView(saveBtn)
            btnRow.addView(spacerHorizontal(8))
            btnRow.addView(clearBtn)
            addView(btnRow)
        }
        prefsHostContainer.addView(customCard)
    }

    private fun saveBooleanPref(sp: SharedPreferences, sw: Switch, key: String, newValue: Boolean) {
        sw.isEnabled = false
        val ref = WeakReference(this)
        PrefsBridge.writePrefsAsync(
            sp,
            mutate = { it.putBoolean(key, newValue) },
            onResult = { ok ->
                val act = ref.get() ?: return@writePrefsAsync
                act.runOnUiThread {
                    if (act.isFinishing || act.isDestroyed) return@runOnUiThread
                    sw.isEnabled = true
                    if (!ok) {
                        // Revert switch without re-triggering listener loop
                        sw.tag = true
                        sw.isChecked = !newValue
                        sw.tag = null
                        act.toast("保存失败：配置写入异常，请重试")
                    }
                }
            }
        )
    }

    private fun triggerHotReload() {
        if (hotReloadInFlight) return
        hotReloadInFlight = true
        hotReloadButton.isEnabled = false
        hotReloadButton.text = "正在热重载…"
        val ref = WeakReference(this)
        PrefsBridge.hotReloadAllAsync { summary ->
            val act = ref.get() ?: return@hotReloadAllAsync
            act.runOnUiThread {
                act.hotReloadInFlight = false
                if (!act.isFinishing && !act.isDestroyed) {
                    act.toast(summary)
                    act.refreshSnapshot()
                }
            }
        }
    }

    private fun makeCardDrawable(bgColor: Int, strokeColor: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(bgColor)
            setStroke(dp(1), strokeColor)
            cornerRadius = dp(12).toFloat()
        }

    private fun makeCard(bgColor: Int, strokeColor: Int): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = makeCardDrawable(bgColor, strokeColor)
            val pad = dp(14)
            setPadding(pad, pad, pad, pad)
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
        onChange: (Switch, Boolean) -> Unit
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
            setOnCheckedChangeListener { _, isChecked ->
                if (tag == true) return@setOnCheckedChangeListener
                onChange(this, isChecked)
            }
        }
        row.setOnClickListener {
            if (sw.isEnabled) sw.toggle()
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
