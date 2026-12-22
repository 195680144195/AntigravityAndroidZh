#!/usr/bin/env python3
"""Validate dict/zh_cn_dict.json using the exact same rules as FormatGuard.kt."""
import json
import re
import sys
from pathlib import Path

PRINTF_RE = re.compile(
    r'%(?:(\d+)\$)?([-#+ 0,(]*)(\d*(?:\.\d+)?)([bBhHsScCdoxXeEfgGaAn%]|[tT][HIklMSLNpzZsQBbhAaCYyjmdeRTrDFc])'
)
ANY_PERCENT_RE = re.compile(r'%(?:(\d+)\$)?([-#+ 0,(]*)(\d*(?:\.\d+)?)([tT][a-zA-Z]|[a-zA-Z%])?')
ICU_HEAD_RE = re.compile(r'\{([a-zA-Z_][a-zA-Z0-9_]*)\s*,\s*(plural|select|selectordinal)\s*,')
ICU_VAR_RE = re.compile(r'\{([a-zA-Z_][a-zA-Z0-9_]*)\}')
ICU_OTHER_RE = re.compile(r'\bother\s*\{')
ICU_EQ1_RE = re.compile(r'=1\s*\{')
HTML_A_RE = re.compile(r'<a\s+href=[^>]+>|</a>')


def flags_valid(flags: str, conv: str) -> bool:
    is_int = conv in ('d', 'o', 'x')
    is_float = conv in ('e', 'f', 'g', 'a')
    for f in flags:
        if f == '-' and conv == 'n':
            return False
        if f == '#' and not (conv in ('o', 'x') or is_float):
            return False
        if f in ('+', ' ', '(') and not (conv == 'd' or is_float):
            return False
        if f == '0' and not (is_int or is_float):
            return False
        if f == ',' and not (conv in ('d', 'f', 'g')):
            return False
    return True


def norm_conv(c: str) -> str:
    if c in ('d', 'o', 'x'):
        return 'd'
    if c in ('e', 'f', 'g', 'a'):
        return 'f'
    return c


def extract_printf_sig(text: str, strict: bool = False):
    pos = {}
    seq = []
    for m in PRINTF_RE.finditer(text):
        idx_s, flags, _, conv_raw = m.group(1), m.group(2) or '', m.group(3), m.group(4)
        conv = conv_raw[0].lower()
        if conv == '%':
            continue
        if idx_s is None and ' ' in flags and m.start() > 0 and text[m.start() - 1].isdigit():
            continue
        if not flags_valid(flags, conv):
            if strict or idx_s is not None:
                return None
            continue
        nc = norm_conv(conv)
        if idx_s is not None:
            idx = int(idx_s)
            if idx <= 0:
                return None
            if idx in pos and pos[idx] != nc:
                return None
            pos[idx] = nc
        else:
            seq.append(nc)
    return tuple(sorted(pos.items())), tuple(seq)


def has_stray_or_invalid_percent(text: str) -> bool:
    for m in ANY_PERCENT_RE.finditer(text):
        tok = m.group(0)
        if tok == '%%':
            continue
        fm = PRINTF_RE.fullmatch(tok)
        if not fm:
            return True
        if fm.group(1) is not None and int(fm.group(1)) <= 0:
            return True
        if not flags_valid(fm.group(2) or '', fm.group(4)[0].lower()):
            return True
    return False


def valid_icu_quoting_and_braces(text: str) -> bool:
    depth = 0
    in_quote = False
    i = 0
    n = len(text)
    while i < n:
        c = text[i]
        if c == "'":
            if i + 1 < n and text[i + 1] == "'":
                i += 2
                continue
            if in_quote:
                in_quote = False
            elif i + 1 < n and text[i + 1] in '{}#|':
                in_quote = True
        elif not in_quote:
            if c == '{':
                depth += 1
            elif c == '}':
                depth -= 1
                if depth < 0:
                    return False
        i += 1
    return (not in_quote) and depth == 0


def check_pair(label: str, en: str, zh: str, errors: list):
    en_sig = extract_printf_sig(en)
    if en_sig is None:
        errors.append(f'Invalid printf in source {label}: {en!r}')
        return
    is_formatted = bool(en_sig[0] or en_sig[1] or '%%' in en)
    zh_sig = extract_printf_sig(zh, strict=is_formatted)
    if zh_sig is None or en_sig != zh_sig:
        errors.append(f'Printf mismatch for {label}: en={en_sig} zh={zh_sig}')
    if is_formatted and has_stray_or_invalid_percent(zh):
        errors.append(f'Stray/invalid % in {label}: {zh!r}')

    en_heads = ICU_HEAD_RE.findall(en)
    zh_heads = ICU_HEAD_RE.findall(zh)
    en_vars = sorted(ICU_VAR_RE.findall(en))
    zh_vars = sorted(ICU_VAR_RE.findall(zh))
    if en_heads or zh_heads or en_vars or zh_vars:
        if en_heads != zh_heads:
            errors.append(f'ICU head mismatch in {label}: {en_heads} vs {zh_heads}')
        if en_vars != zh_vars:
            errors.append(f'ICU vars mismatch in {label}: {en_vars} vs {zh_vars}')
        if not valid_icu_quoting_and_braces(zh):
            errors.append(f'Invalid ICU quoting/braces in {label}: {zh!r}')
        if en_heads or zh_heads:
            if en.count('#') != zh.count('#'):
                errors.append(f'ICU # count mismatch in {label}')
            if bool(ICU_EQ1_RE.search(en)) != bool(ICU_EQ1_RE.search(zh)):
                errors.append(f'ICU =1 branch mismatch in {label}')
            if bool(ICU_OTHER_RE.search(en)) != bool(ICU_OTHER_RE.search(zh)):
                errors.append(f'ICU other branch mismatch in {label}')

    if HTML_A_RE.findall(en) != HTML_A_RE.findall(zh):
        errors.append(f'HTML <a> tag mismatch in {label}')


def validate(dict_path: Path) -> int:
    data = json.loads(dict_path.read_text(encoding='utf-8'))
    errors = []

    strings = data.get('strings', {})
    plurals = data.get('plurals', {})

    for key, item in strings.items():
        en = item.get('en', '')
        zh = item.get('zh', '')
        if not isinstance(zh, str) or not zh:
            errors.append(f'Empty/non-string zh for string:{key}')
            continue
        check_pair(f'string:{key}', en, zh, errors)

    for key, item in plurals.items():
        en_forms = item.get('en', [])
        zh = item.get('zh', '')
        if not isinstance(zh, str) or not zh:
            errors.append(f'Empty/non-string zh for plurals:{key}')
            continue
        for idx, form in enumerate(en_forms):
            check_pair(f'plurals:{key}[{idx}]', form, zh, errors)

    print(f'Validated {len(strings)} strings and {len(plurals)} plurals in {dict_path}')
    if errors:
        for err in errors:
            print(f'ERROR: {err}', file=sys.stderr)
        return 1
    print('All checks passed (0 errors).')
    return 0


if __name__ == '__main__':
    path = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(__file__).resolve().parent.parent / 'dict' / 'zh_cn_dict.json'
    sys.exit(validate(path))
