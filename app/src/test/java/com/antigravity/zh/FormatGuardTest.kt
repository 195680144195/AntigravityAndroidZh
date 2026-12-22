package com.antigravity.zh

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FormatGuardTest {

    @Test
    fun cjkDetectionWorks() {
        assertTrue(FormatGuard.containsCjk("你好世界"))
        assertTrue(FormatGuard.containsCjk("Antigravity 汉化"))
        assertFalse(FormatGuard.containsCjk("Antigravity Mobile 123"))
        assertFalse(FormatGuard.containsCjk("%1\$s · %2\$s"))
    }

    @Test
    fun printfCompatibilityAcceptsMatchingPlaceholders() {
        assertTrue(FormatGuard.isCompatible("Connecting to %1\$s…", "正在连接 %1\$s…"))
        assertTrue(FormatGuard.isCompatible("%1\$d/%2\$d steps", "%1\$d/%2\$d 步"))
        assertTrue(FormatGuard.isCompatible("%1\$s and %2\$d more", "已使用 %1\$s 及其他 %2\$d 项"))
        assertTrue(FormatGuard.isCompatible("Progress: %1\$d%%", "进度：%1\$d%%"))
        // Positional reordering in Chinese is valid and safe
        assertTrue(FormatGuard.isCompatible("Used %1\$s on %2\$s", "在 %2\$s 上使用了 %1\$s"))
    }

    @Test
    fun plainEnglishPercentagesAreNotMisclassifiedAsPrintf() {
        assertTrue(FormatGuard.isCompatible("100% done", "已完成 100%"))
        assertTrue(FormatGuard.isCompatible("50% off", "五折优惠（50%）"))
        assertTrue(FormatGuard.isCompatible("90% used", "已使用 90%"))
        assertTrue(FormatGuard.isCompatible("50% faster", "速度提升 50%"))
    }

    @Test
    fun printfCompatibilityRejectsMismatchedAndCrashProneSpecifiers() {
        // Type mismatch (%1$s vs %1$d)
        assertFalse(FormatGuard.isCompatible("Step %1\$d", "步骤 %1\$s"))
        // Count mismatch (future app update added %2$d)
        assertFalse(FormatGuard.isCompatible("Hello %1\$s (%2\$d)", "你好 %1\$s"))
        // Unescaped stray '%' in formatted string
        assertFalse(FormatGuard.isCompatible("Used %1\$d%%", "已用 %1\$d%"))
        // Sequential mismatch
        assertFalse(FormatGuard.isCompatible("%d step skipped", "%s 步已跳过"))
        // Duplicate positional index with conflicting conversion types
        assertFalse(FormatGuard.isCompatible("Hello %1\$s", "%1\$d 你好 %1\$s"))
        // Invalid positional index 0
        assertFalse(FormatGuard.isCompatible("Hello %1\$s", "你好 %0\$s"))
        // Invalid conversion letter
        assertFalse(FormatGuard.isCompatible("Hello %1\$s", "你好 %1\$z"))
        // Illegal flag/conversion combination
        assertFalse(FormatGuard.isCompatible("Hello %1\$s", "你好 %1\$,s"))
        assertFalse(FormatGuard.isCompatible("Count %1\$d", "数量 %1\$#d"))
    }

    @Test
    fun icuMessageFormatCompatibilityWorks() {
        val en = "{total, plural, =1 {Showing the first {shown} of 1 diff line.} other {Showing the first {shown} of # diff lines.}}"
        val goodZh = "{total, plural, =1 {当前显示前 {shown} 行（共 1 行变更）。} other {当前显示前 {shown} 行（共 # 行变更）。}}"
        val brokenBraces = "{total, plural, =1 {当前显示前 {shown} 行 other {共 # 行}}"
        val missingVar = "{total, plural, =1 {共 1 行} other {共 # 行}}"
        val wrongHead = "{count, plural, =1 {前 {shown} 行} other {前 {shown} 行共 # 行}}"
        val unclosedQuote = "{total, plural, =1 {Don'{shown} 1 行} other {共 # 行}}"
        val escapedQuote = "{total, plural, =1 {前 ''{shown}'' 行（共 1 行）} other {前 ''{shown}'' 行（共 # 行）}}"

        assertTrue(FormatGuard.isCompatible(en, goodZh))
        assertTrue(FormatGuard.isCompatible(en, escapedQuote))
        assertFalse(FormatGuard.isCompatible(en, brokenBraces))
        assertFalse(FormatGuard.isCompatible(en, missingVar))
        assertFalse(FormatGuard.isCompatible(en, wrongHead))
        assertFalse(FormatGuard.isCompatible(en, unclosedQuote))
    }

    @Test
    fun dateTimeSpecifiersAndStandaloneIcuVarsWork() {
        // Valid Java date/time specifiers (%tH, %1$tY, etc.)
        assertTrue(FormatGuard.isCompatible("Updated at %1\$tH:%1\$tM", "更新于 %1\$tH:%1\$tM"))
        assertTrue(FormatGuard.isCompatible("Date: %tY-%tm-%td", "日期：%tY-%tm-%td"))
        // Invalid date/time conversion %1$tW must be rejected (%tQ is valid epoch millis in Java Formatter)
        assertFalse(FormatGuard.isCompatible("Updated at %1\$tH", "更新于 %1\$tW"))

        // Standalone ICU named placeholders ({name}) without plural/select block
        assertTrue(FormatGuard.isCompatible("Hello {name}", "你好 {name}"))
        assertFalse(FormatGuard.isCompatible("Hello {name}", "你好 {other_var}"))
        assertFalse(FormatGuard.isCompatible("Hello {name}", "你好 {name"))
    }

    @Test
    fun htmlAnchorTagCompatibilityWorks() {
        val en = "Read <a href=https://antigravity.google/terms>Terms</a> and <a href=https://policies.google.com/privacy>Privacy</a>."
        val goodZh = "请阅读<a href=https://antigravity.google/terms>服务条款</a>和<a href=https://policies.google.com/privacy>隐私权政策</a>。"
        val badZh = "请阅读<a href=https://wrong.example>服务条款</a>和<a href=https://policies.google.com/privacy>隐私权政策</a>。"

        assertTrue(FormatGuard.isCompatible(en, goodZh))
        assertFalse(FormatGuard.isCompatible(en, badZh))
    }
}
