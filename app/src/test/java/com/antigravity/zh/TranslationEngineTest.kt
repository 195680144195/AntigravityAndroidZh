package com.antigravity.zh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TranslationEngineTest {

    private val engine = TranslationEngine()
    private val defaultConfig = ModuleConfig.Config()

    @Test
    fun generatedDictIsPopulated() {
        assertTrue(GeneratedZhDict.STRINGS_COUNT >= 1490)
        assertTrue(GeneratedZhDict.PLURALS_COUNT >= 16)
        assertTrue(GeneratedZhDict.EN_FALLBACK_COUNT > 1200)
    }

    @Test
    fun primaryLookupByResourceKeyWorks() {
        val zh = engine.translateResolved(
            entryKey = "signin_network_unavailable_title",
            origStr = "Connection unavailable",
            isPlural = false,
            config = defaultConfig
        )
        assertNotNull(zh)
        assertTrue(FormatGuard.containsCjk(zh!!))
    }

    @Test
    fun orchestratorStringsAreConsistent() {
        assertEquals(
            "编排器",
            engine.translateResolved("composer_orchestrator_title", "Orchestrator", false, defaultConfig)
        )
        assertEquals(
            "编排器 · %1\$s",
            engine.translateResolved("composer_orchestrator_with_planner", "Orchestrator · %1\$s", false, defaultConfig)
        )
        assertEquals(
            "编排器",
            engine.translateResolved("models_orchestrator_title", "Orchestrator", false, defaultConfig)
        )
    }

    @Test
    fun pluralLookupWorks() {
        val zh = engine.translateResolved(
            entryKey = "conversation_background_tasks_count",
            origStr = "%1\$d background tasks",
            isPlural = true,
            config = defaultConfig
        )
        assertNotNull(zh)
        assertTrue(zh!!.contains("%1\$d"))
        assertTrue(FormatGuard.containsCjk(zh))
    }

    @Test
    fun englishFallbackSurvivesKeyRenameOrObfuscation() {
        // Simulates a future update renaming or obfuscating a resource key
        val zh = engine.translateResolved(
            entryKey = "obfuscated_key_xyz_999",
            origStr = "Connection unavailable",
            isPlural = false,
            config = defaultConfig
        )
        assertNotNull(zh)
        assertTrue(FormatGuard.containsCjk(zh!!))

        // Canonical tie-breaking chooses general UI terms
        assertEquals(
            "连接",
            engine.translateResolved("renamed_connect_btn", "Connect", false, defaultConfig)
        )
        assertEquals(
            "返回",
            engine.translateResolved("renamed_back_btn", "Back", false, defaultConfig)
        )
    }

    @Test
    fun libraryKeysAreProtectedFromLayer4Fallback() {
        assertNull(
            engine.translateResolved("exo_controls_next_description", "Next", false, defaultConfig)
        )
        assertNull(
            engine.translateResolved("call_notification_answer_action", "Answer", false, defaultConfig)
        )
        assertNull(
            engine.translateResolved("switch_role", "Switch", false, defaultConfig)
        )
    }

    @Test
    fun respectsOfficialChineseByDefault() {
        val zh = engine.translateResolved(
            entryKey = "signin_retry",
            origStr = "官方重试文案",
            isPlural = false,
            config = defaultConfig
        )
        assertNull(zh)
    }

    @Test
    fun formatGuardProtectsAgainstFuturePlaceholderChanges() {
        // Simulates a future update changing %1$d to %1$s on a known plural key
        val zh = engine.translateResolved(
            entryKey = "conversation_background_tasks_count",
            origStr = "%1\$s background tasks",
            isPlural = true,
            config = defaultConfig
        )
        assertNull(zh)
    }

    @Test
    fun customOverridesTakePriorityAndSupportHotPatching() {
        val cfg = ModuleConfig.Config(
            customOverrides = mapOf(
                "brand_new_key_2027" to "2027 新功能",
                "Brand new English text" to "全新英文热补丁"
            )
        )
        assertEquals(
            "2027 新功能",
            engine.translateResolved("brand_new_key_2027", "New 2027 feature", false, cfg)
        )
        assertEquals(
            "全新英文热补丁",
            engine.translateResolved("unknown_key", "Brand new English text", false, cfg)
        )
    }

    @Test
    fun disabledConfigReturnsNull() {
        val disabled = ModuleConfig.Config(enabled = false)
        assertNull(engine.translateResolved("signin_retry", "Retry", false, disabled))
    }
}
