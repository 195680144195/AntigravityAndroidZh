/*
 * AntigravityAndroidZh - LSPosed Chinese localization module for Google Antigravity Android
 * Copyright (C) 2026 msls1441 (https://github.com/195680144195)
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.antigravity.zh

import java.util.regex.Pattern

/**
 * Runtime safety guard that prevents crashes when future Antigravity updates
 * change printf format specifiers, ICU MessageFormat placeholders, or HTML tags.
 */
object FormatGuard {

    // Strict java.util.Formatter specifier pattern
    private val PRINTF_PATTERN: Pattern = Pattern.compile(
        "%(?:(\\d+)\\$)?([-#+ 0,(]*)(\\d*(?:\\.\\d+)?)([bBhHsScCdoxXeEfgGaAn%]|[tT][HIklMSLNpzZsQBbhAaCYyjmdeRTrDFc])"
    )

    // Captures full 2-char date/time tokens (%tH) and any malformed percent specifiers (%0$s, %1$z, %1$tQ)
    private val ANY_PERCENT_TOKEN: Pattern = Pattern.compile(
        "%(?:(\\d+)\\$)?([-#+ 0,(]*)(\\d*(?:\\.\\d+)?)([tT][a-zA-Z]|[a-zA-Z%])?"
    )

    private val ICU_BLOCK_HEAD: Pattern = Pattern.compile(
        "\\{([a-zA-Z_][a-zA-Z0-9_]*)\\s*,\\s*(plural|select|selectordinal)\\s*,"
    )

    private val ICU_VAR_PATTERN: Pattern = Pattern.compile(
        "\\{([a-zA-Z_][a-zA-Z0-9_]*)\\}"
    )

    private val ICU_OTHER_BRANCH: Pattern = Pattern.compile("\\bother\\s*\\{")
    private val ICU_EQ1_BRANCH: Pattern = Pattern.compile("=1\\s*\\{")

    private val HTML_LINK_PATTERN: Pattern = Pattern.compile(
        "<a\\s+href=[^>]+>|</a>"
    )

    fun containsCjk(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if ((c in '\u4E00'..'\u9FFF') || (c in '\u3400'..'\u4DBF')) {
                return true
            }
        }
        return false
    }

    fun containsAsciiLetter(text: CharSequence): Boolean {
        for (i in 0 until text.length) {
            val c = text[i]
            if ((c in 'A'..'Z') || (c in 'a'..'z')) {
                return true
            }
        }
        return false
    }

    /**
     * Verifies that replacing [original] with [candidate] cannot cause a
     * String.format / MessageFormat / HTML rendering crash.
     */
    fun isCompatible(original: String, candidate: String): Boolean {
        if (original == candidate) return true

        // 1. Printf format specifier compatibility
        val origSig = extractPrintfSignature(original) ?: return false
        val isFormatted = origSig.positional.isNotEmpty() ||
            origSig.sequential.isNotEmpty() ||
            original.contains("%%")

        val candSig = extractPrintfSignature(candidate, strictInvalidCheck = isFormatted) ?: return false
        if (origSig != candSig) return false

        if (isFormatted && hasStrayOrInvalidPercent(candidate)) {
            return false
        }

        // 2. ICU MessageFormat compatibility (both plural/select blocks and standalone {var} placeholders)
        val origHeads = findIcuHeads(original)
        val candHeads = findIcuHeads(candidate)
        val origVars = findAllGroup1(ICU_VAR_PATTERN, original).sorted()
        val candVars = findAllGroup1(ICU_VAR_PATTERN, candidate).sorted()
        val hasIcuBlocks = origHeads.isNotEmpty() || candHeads.isNotEmpty()
        val hasIcuVars = origVars.isNotEmpty() || candVars.isNotEmpty()

        if (hasIcuBlocks || hasIcuVars) {
            if (origHeads != candHeads) return false
            if (origVars != candVars) return false
            if (!isValidIcuQuotingAndBraces(candidate)) return false
            if (hasIcuBlocks) {
                if (countChar(original, '#') != countChar(candidate, '#')) return false
                if (ICU_EQ1_BRANCH.matcher(original).find() != ICU_EQ1_BRANCH.matcher(candidate).find()) return false
                if (ICU_OTHER_BRANCH.matcher(original).find() != ICU_OTHER_BRANCH.matcher(candidate).find()) return false
            }
        }

        // 3. HTML anchor tags compatibility
        if (original.contains("<a ") || candidate.contains("<a ")) {
            if (findAllMatches(HTML_LINK_PATTERN, original) != findAllMatches(HTML_LINK_PATTERN, candidate)) {
                return false
            }
        }

        return true
    }

    private data class PrintfSignature(
        val positional: Map<Int, Char>,
        val sequential: List<Char>
    )

    private fun extractPrintfSignature(
        text: String,
        strictInvalidCheck: Boolean = false
    ): PrintfSignature? {
        val pos = HashMap<Int, Char>()
        val seq = ArrayList<Char>()
        val m = PRINTF_PATTERN.matcher(text)
        while (m.find()) {
            val idxStr = m.group(1)
            val flags = m.group(2) ?: ""
            val convRaw = m.group(4) ?: continue
            val convChar = convRaw[0].lowercaseChar()
            if (convChar == '%') continue

            // Avoid misclassifying plain English percentages like "100% done" or "50% off" as printf "% d" / "% o"
            if (idxStr == null && flags.contains(' ') && m.start() > 0 && text[m.start() - 1].isDigit()) {
                continue
            }

            if (!areFlagsValidForConversion(flags, convChar)) {
                if (strictInvalidCheck || idxStr != null) return null
                continue
            }

            val norm = normalizeConversion(convChar)
            if (idxStr != null) {
                val idx = idxStr.toIntOrNull() ?: return null
                if (idx <= 0) return null
                val prev = pos.put(idx, norm)
                if (prev != null && prev != norm) {
                    return null
                }
            } else {
                seq.add(norm)
            }
        }
        return PrintfSignature(pos, seq)
    }

    private fun areFlagsValidForConversion(flags: String, conv: Char): Boolean {
        if (flags.isEmpty()) return true
        val isInt = conv == 'd' || conv == 'o' || conv == 'x'
        val isFloat = conv == 'e' || conv == 'f' || conv == 'g' || conv == 'a'
        for (f in flags) {
            when (f) {
                '-' -> if (conv == 'n') return false
                '#' -> if (!(conv == 'o' || conv == 'x' || isFloat)) return false
                '+', ' ', '(' -> if (!(conv == 'd' || isFloat)) return false
                '0' -> if (!(isInt || isFloat)) return false
                ',' -> if (!(conv == 'd' || conv == 'f' || conv == 'g')) return false
            }
        }
        return true
    }

    private fun normalizeConversion(c: Char): Char = when (c) {
        'd', 'o', 'x' -> 'd'
        'e', 'f', 'g', 'a' -> 'f'
        else -> c
    }

    private fun hasStrayOrInvalidPercent(text: String): Boolean {
        val m = ANY_PERCENT_TOKEN.matcher(text)
        while (m.find()) {
            val token = m.group()
            if (token == "%%") continue
            val full = PRINTF_PATTERN.matcher(token)
            if (!full.matches()) return true
            val idxStr = full.group(1)
            if (idxStr != null && (idxStr.toIntOrNull() ?: 0) <= 0) return true
            val flags = full.group(2) ?: ""
            val convChar = full.group(4)?.get(0)?.lowercaseChar() ?: return true
            if (!areFlagsValidForConversion(flags, convChar)) return true
        }
        return false
    }

    /**
     * Checks ICU MessageFormat quoting and brace balance.
     * In ICU, an apostrophe immediately before syntax chars ({, }, #, |) starts a quoted literal;
     * an unclosed quote causes IllegalArgumentException("Unmatched braces in the pattern").
     */
    private fun isValidIcuQuotingAndBraces(text: String): Boolean {
        var depth = 0
        var inQuote = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c == '\'') {
                if (i + 1 < text.length && text[i + 1] == '\'') {
                    i += 2
                    continue
                }
                if (inQuote) {
                    inQuote = false
                } else if (i + 1 < text.length && text[i + 1] in charArrayOf('{', '}', '#', '|')) {
                    inQuote = true
                }
            } else if (!inQuote) {
                if (c == '{') {
                    depth++
                } else if (c == '}') {
                    depth--
                    if (depth < 0) return false
                }
            }
            i++
        }
        return !inQuote && depth == 0
    }

    private fun findIcuHeads(text: String): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        val m = ICU_BLOCK_HEAD.matcher(text)
        while (m.find()) {
            val name = m.group(1) ?: continue
            val kind = m.group(2) ?: continue
            out.add(name to kind)
        }
        return out
    }

    private fun findAllGroup1(pattern: Pattern, text: String): List<String> {
        val out = ArrayList<String>()
        val m = pattern.matcher(text)
        while (m.find()) {
            m.group(1)?.let { out.add(it) }
        }
        return out
    }

    private fun findAllMatches(pattern: Pattern, text: String): List<String> {
        val out = ArrayList<String>()
        val m = pattern.matcher(text)
        while (m.find()) {
            out.add(m.group())
        }
        return out
    }

    private fun countChar(text: String, target: Char): Int {
        var count = 0
        for (c in text) {
            if (c == target) count++
        }
        return count
    }
}
