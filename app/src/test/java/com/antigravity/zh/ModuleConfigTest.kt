package com.antigravity.zh

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModuleConfigTest {

    @Test
    fun parseCustomOverridesAcceptsValidStringsOnly() {
        val raw = """
            {
              "signin_retry": "自定义重试",
              "New button": "新按钮",
              "null_entry": null,
              "num_entry": 123,
              "bool_entry": true,
              "obj_entry": {"nested": "bad"},
              "arr_entry": ["a", "b"],
              "empty_val": "",
              "": "empty_key"
            }
        """.trimIndent()

        val parsed = ModuleConfig.parseCustomOverrides(raw)
        assertEquals(2, parsed.size)
        assertEquals("自定义重试", parsed["signin_retry"])
        assertEquals("新按钮", parsed["New button"])
    }

    @Test
    fun parseCustomOverridesHandlesMalformedAndBlankJson() {
        assertTrue(ModuleConfig.parseCustomOverrides("").isEmpty())
        assertTrue(ModuleConfig.parseCustomOverrides("   ").isEmpty())
        assertTrue(ModuleConfig.parseCustomOverrides("{not valid json").isEmpty())
        assertTrue(ModuleConfig.parseCustomOverrides("[1, 2, 3]").isEmpty())
    }
}
