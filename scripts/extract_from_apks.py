#!/usr/bin/env python3
"""Extract untranslated strings from a newer Antigravity .apks or .apk and diff against dict/zh_cn_dict.json."""
import json
import re
import struct
import sys
import zipfile
from pathlib import Path


def read_u16(b, o):
    return struct.unpack_from('<H', b, o)[0]


def read_u32(b, o):
    return struct.unpack_from('<I', b, o)[0]


def parse_string_pool(data, offset):
    _, hsize, size = struct.unpack_from('<HHI', data, offset)
    scount, _, flags, sstart, _ = struct.unpack_from('<IIIII', data, offset + 8)
    is_utf8 = (flags & (1 << 8)) != 0
    offsets = [read_u32(data, offset + hsize + i * 4) for i in range(scount)]
    out = []
    base = offset + sstart
    for off in offsets:
        pos = base + off
        if is_utf8:
            u16 = data[pos]; pos += 1
            if u16 & 0x80:
                pos += 1
            u8 = data[pos]; pos += 1
            if u8 & 0x80:
                u8 = ((u8 & 0x7F) << 8) | data[pos]; pos += 1
            out.append(data[pos:pos + u8].decode('utf-8', errors='replace'))
        else:
            u16 = read_u16(data, pos); pos += 2
            if u16 & 0x8000:
                u16 = ((u16 & 0x7FFF) << 16) | read_u16(data, pos); pos += 2
            out.append(data[pos:pos + u16 * 2].decode('utf-16le', errors='replace'))
    return out, size


def decode_locale(data, cfg_off):
    cfg_size = read_u32(data, cfg_off)
    lang = ''.join(chr(c) for c in data[cfg_off + 8:cfg_off + 10] if c != 0)
    ctry = ''.join(chr(c) for c in data[cfg_off + 10:cfg_off + 12] if c != 0)
    script = ''
    if cfg_size >= 48:
        script = ''.join(chr(c) for c in data[cfg_off + 36:cfg_off + 40] if c != 0)
    if not lang:
        return 'default'
    parts = [lang]
    if script:
        parts.append(script)
    if ctry:
        parts.append(ctry)
    return '-'.join(parts)


def is_zh_cn_locale(locale: str) -> bool:
    return locale in ('zh-CN', 'zh-Hans', 'zh-Hans-CN', 'zh')


def parse_arsc(data):
    _, hsize, size = struct.unpack_from('<HHI', data, 0)
    pos = hsize
    global_strings = []
    entries = []
    while pos < size:
        ct, chs, cs = struct.unpack_from('<HHI', data, pos)
        if ct == 0x0001:
            global_strings, _ = parse_string_pool(data, pos)
        elif ct == 0x0200:
            type_strings, _ = parse_string_pool(data, pos + read_u32(data, pos + 268))
            key_strings, _ = parse_string_pool(data, pos + read_u32(data, pos + 276))
            subpos = pos + chs
            while subpos < pos + cs:
                sct, schs, scs = struct.unpack_from('<HHI', data, subpos)
                if sct == 0x0201:
                    tid = data[subpos + 8]
                    flags = data[subpos + 9]
                    entry_count = read_u32(data, subpos + 12)
                    entries_start = read_u32(data, subpos + 16)
                    locale = decode_locale(data, subpos + 20)
                    tname = type_strings[tid - 1] if 0 < tid <= len(type_strings) else f'type_{tid}'
                    if tname in ('string', 'plurals'):
                        is_sparse = (flags & 0x01) != 0
                        is_off16 = (flags & 0x02) != 0
                        offsets_pos = subpos + schs
                        entries_base = subpos + entries_start
                        pairs = []
                        if is_sparse:
                            for idx in range(entry_count):
                                e_idx, e_off = struct.unpack_from('<HH', data, offsets_pos + idx * 4)
                                pairs.append((e_idx, e_off * 4))
                        elif is_off16:
                            for idx in range(entry_count):
                                e_off = read_u16(data, offsets_pos + idx * 2)
                                if e_off != 0xFFFF:
                                    pairs.append((idx, e_off * 4))
                        else:
                            for idx in range(entry_count):
                                e_off = read_u32(data, offsets_pos + idx * 4)
                                if e_off != 0xFFFFFFFF:
                                    pairs.append((idx, e_off))
                        for _, e_off in pairs:
                            epos = entries_base + e_off
                            esize, eflags = struct.unpack_from('<HH', data, epos)
                            is_compact = (eflags & 0x0008) != 0
                            is_complex = (eflags & 0x0001) != 0
                            if is_compact:
                                kname = key_strings[esize]
                                v_type = (eflags >> 8) & 0xFF
                                v_data = read_u32(data, epos + 4)
                                if v_type == 3 and v_data < len(global_strings):
                                    entries.append((tname, kname, locale, global_strings[v_data]))
                            elif not is_complex:
                                kname = key_strings[read_u32(data, epos + 4)]
                                _, _, v_type, v_data = struct.unpack_from('<HBBI', data, epos + esize)
                                if v_type == 3 and v_data < len(global_strings):
                                    entries.append((tname, kname, locale, global_strings[v_data]))
                            else:
                                kname = key_strings[read_u32(data, epos + 4)]
                                count = read_u32(data, epos + 12)
                                mpos = epos + 16
                                vals = []
                                for _ in range(count):
                                    v_size, _, v_type, v_data = struct.unpack_from('<HBBI', data, mpos + 4)
                                    if v_type == 3 and v_data < len(global_strings):
                                        vals.append(global_strings[v_data])
                                    mpos += 4 + v_size
                                if vals:
                                    entries.append((tname, kname, locale, vals))
                subpos += scs
        pos += cs
    return entries


def load_arsc_from_package(path: Path):
    base_entries, zh_keys = [], set()
    with zipfile.ZipFile(path) as z:
        names = z.namelist()
        if 'base.apk' in names:
            with zipfile.ZipFile(z.open('base.apk')) as bz:
                all_base = parse_arsc(bz.read('resources.arsc'))
                base_entries = [e for e in all_base if e[2] == 'default']
                for tname, k, loc, _ in all_base:
                    if is_zh_cn_locale(loc):
                        zh_keys.add((tname, k))
            for zh_split in [n for n in names if re.match(r'^split_config\.zh([_-].+)?\.apk$', n)]:
                with zipfile.ZipFile(z.open(zh_split)) as zz:
                    for tname, k, loc, _ in parse_arsc(zz.read('resources.arsc')):
                        if is_zh_cn_locale(loc):
                            zh_keys.add((tname, k))
        else:
            all_entries = parse_arsc(z.read('resources.arsc'))
            base_entries = [e for e in all_entries if e[2] == 'default']
            zh_keys = {(e[0], e[1]) for e in all_entries if is_zh_cn_locale(e[2])}
    return base_entries, zh_keys


def main():
    if len(sys.argv) < 2:
        print('Usage: extract_from_apks.py <path/to/Antigravity.apks|.apk>')
        sys.exit(2)
    pkg = Path(sys.argv[1])
    dict_path = Path(__file__).resolve().parent.parent / 'dict' / 'zh_cn_dict.json'
    cur = json.loads(dict_path.read_text(encoding='utf-8'))
    known_strings = set(cur['strings'].keys())
    known_plurals = set(cur['plurals'].keys())

    base_entries, zh_keys = load_arsc_from_package(pkg)
    new_items = []
    for tname, key, _, val in base_entries:
        if (tname, key) in zh_keys:
            continue
        if tname == 'string' and key in known_strings:
            continue
        if tname == 'plurals' and key in known_plurals:
            continue
        if isinstance(val, str) and not re.search(r'[A-Za-z]', val):
            continue
        new_items.append({'type': tname, 'key': key, 'en': val})

    print(f'Found {len(new_items)} new untranslated items not yet in {dict_path.name}:')
    print(json.dumps(new_items, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
