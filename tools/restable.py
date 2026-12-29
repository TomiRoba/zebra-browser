"""Правка двоичных ресурсов Android на месте: строки и цвета.

Полная пересборка ресурсов теряет новые атрибуты манифеста (nativeService и др.),
поэтому меняются только пул строк и значения цветов.
"""
import re
import struct

COLOR_TYPES = range(0x1C, 0x20)
REFERENCE = 0x01


def _len8(b, i):
    n = b[i]
    return (((n & 0x7F) << 8) | b[i + 1], i + 2) if n & 0x80 else (n, i + 1)


def _enc8(n):
    return bytes([0x80 | (n >> 8), n & 0xFF]) if n > 0x7F else bytes([n])


def _enc16(n):
    return struct.pack("<HH", 0x8000 | (n >> 16), n & 0xFFFF) if n > 0x7FFF else struct.pack("<H", n)


def edit_pool(chunk, fn, fixed=None):
    """Пересобирает ResStringPool: строка идёт через fn либо через свою функцию из fixed по номеру."""
    _, head, _, count, styles, flags, start, style_start = struct.unpack("<HHIIIIII", chunk[:28])
    utf8 = flags & 0x100
    offs = struct.unpack(f"<{count}I", chunk[head:head + 4 * count])
    style_offs = struct.unpack(f"<{styles}I", chunk[head + 4 * count:head + 4 * (count + styles)])
    style_data = bytearray(chunk[style_start:]) if styles else bytearray()
    out, new_offs, changed = bytearray(), [], 0
    for idx, off in enumerate(offs):
        i = start + off
        if utf8:
            _, i = _len8(chunk, i)
            n, i = _len8(chunk, i)
            raw = chunk[i:i + n]
            enc = "utf-8"
        else:
            n = struct.unpack_from("<H", chunk, i)[0]
            i += 2
            if n & 0x8000:
                n = ((n & 0x7FFF) << 16) | struct.unpack_from("<H", chunk, i)[0]
                i += 2
            raw = chunk[i:i + 2 * n]
            enc = "utf-16-le"
        text = raw.decode(enc, "surrogatepass")
        new = fixed[idx](text) if fixed and idx in fixed else fn(text)
        if new != text:
            changed += 1
            raw = new.encode(enc, "surrogatepass")
            if idx < styles:
                _shift_spans(style_data, style_offs[idx], text, new)
        new_offs.append(len(out))
        units = len(new.encode("utf-16-le", "surrogatepass")) // 2
        out += (_enc8(units) + _enc8(len(raw)) + raw + b"\0") if utf8 else (_enc16(units) + raw + b"\0\0")
    out += b"\0" * (-len(out) % 4)
    start = head + 4 * (count + styles)
    style_start = start + len(out) if styles else 0
    body = struct.pack(f"<{count}I", *new_offs) + struct.pack(f"<{styles}I", *style_offs) + out + style_data
    header = struct.pack("<HHIIIIII", 1, head, head + len(body), count, styles, flags & ~1, start, style_start)
    return header + body, changed


def _shift_spans(data, off, old, new):
    """Сдвигает границы оформления после замен разной длины."""
    cuts, i, j = [], 0, 0
    for m in re.finditer(r"Bare", old):
        word = next((w for w in ("Zebra", "Зебра") if new.startswith(w, m.start() + j)), None)
        if word:
            j += len(word) - 4
            cuts.append((m.start(), len(word) - 4))
    if len(old) + j != len(new):
        raise ValueError(f"нестандартная замена в строке с оформлением: {old!r}")
    move = lambda pos, end: pos + sum(d for at, d in cuts if (at < pos if not end else at + 3 <= pos))
    while struct.unpack_from("<I", data, off)[0] != 0xFFFFFFFF:
        name, first, last = struct.unpack_from("<III", data, off)
        struct.pack_into("<III", data, off, name, move(first, False), move(last, True))
        off += 12


def edit_xml(data, fn):
    """Меняет строки в двоичном XML (например, в манифесте)."""
    size = struct.unpack_from("<I", data, 12)[0]
    pool, changed = edit_pool(data[8:8 + size], fn)
    body = pool + data[8 + size:]
    return struct.pack("<HHI", 3, 8, 8 + len(body)) + body, changed


def pool_strings(chunk):
    found = []
    edit_pool(chunk, lambda s: found.append(s) or s)
    return found


def set_attrs(data, choose):
    """choose(тег: {атрибут: (тип, значение)}, строки) возвращает новые значения атрибутов."""
    out = bytearray(data)
    size = struct.unpack_from("<I", out, 12)[0]
    names, i = pool_strings(bytes(out[8:8 + size])), 8
    while i < len(out):
        kind, head, csize = struct.unpack_from("<HHI", out, i)
        if kind == 0x0102:
            start, step, count = struct.unpack_from("<HHH", out, i + head + 8)
            places = {}
            for k in range(count):
                at = i + head + start + k * step
                places[names[struct.unpack_from("<I", out, at + 4)[0]]] = at
            attrs = {n: struct.unpack_from("<BI", out, at + 15) for n, at in places.items()}
            for name, new in choose(attrs, names).items():
                struct.pack_into("<i", out, places[name] + 8, -1)     # текстовая копия значения
                struct.pack_into("<BI", out, places[name] + 15, *new)
        i += csize
    return bytes(out)


def swap_ref(data, view, old, new):
    """В элементе с id view заменяет ссылку old на new (имена атрибутов в основе стёрты, ищем по значению)."""
    out, i, done = bytearray(data), 8, 0
    while i < len(out):
        kind, head, size = struct.unpack_from("<HHI", out, i)
        if kind == 0x0102:
            start, step, count = struct.unpack_from("<HHH", out, i + head + 8)
            at = [i + head + start + k * step + 15 for k in range(count)]
            values = [struct.unpack_from("<BI", out, a) for a in at]
            if (REFERENCE, view) in values:
                for a, v in zip(at, values):
                    if v == (REFERENCE, old):
                        struct.pack_into("<BI", out, a, REFERENCE, new)
                        done += 1
        i += size
    if done != 1:
        raise ValueError(f"ссылок {done} вместо одной")
    return bytes(out)


def recolor_xml(data, value):
    """Красит значения атрибутов в двоичном XML."""
    out, i, changed = bytearray(data), 8, 0
    while i < len(out):
        kind, head, size = struct.unpack_from("<HHI", out, i)
        if kind == 0x0102:
            a_start, a_size, a_count = struct.unpack_from("<HHH", out, i + head + 8)
            for k in range(a_count):
                changed += _patch(out, i + head + a_start + k * a_size + 12, value)
        i += size
    return bytes(out), changed


def _patch(buf, at, value):
    kind, data = struct.unpack_from("<BI", buf, at + 3)
    new = value(kind, data)
    if new is None or new == (kind, data):
        return 0
    struct.pack_into("<BI", buf, at + 3, *new)
    return 1


def edit_table(data, fn, value, special={}):
    """Меняет строки значений и цвета в resources.arsc; special задаёт свою функцию для отдельных id."""
    head = struct.unpack_from("<H", data, 2)[0]
    size = struct.unpack_from("<I", data, head + 4)[0]
    rest = bytearray(data[head + size:])
    colors, i, fixed = 0, 0, {}
    while i < len(rest):
        kind, phead, psize = struct.unpack_from("<HHI", rest, i)
        if kind == 0x0200:
            j = i + phead
            while j < i + psize:
                ckind, chead, csize = struct.unpack_from("<HHI", rest, j)
                if ckind == 0x0201:
                    colors += _recolor_type(rest, j, chead, value)
                    for rid, own in special.items():
                        if (rid >> 16 & 255) == rest[j + 8]:
                            ref = _string_ref(rest, j, chead, rid & 0xFFFF)
                            fixed |= {} if ref is None else {ref: own}
                j += csize
        i += psize
    pool, strings = edit_pool(data[head:head + size], fn, fixed)
    body = pool + bytes(rest)
    return data[:4] + struct.pack("<I", head + len(body)) + data[8:head] + body, strings, colors


def _entries(buf, at, head):
    """{номер ресурса: смещение записи} для одного ResTable_type."""
    flags = buf[at + 9]
    count, start = struct.unpack_from("<II", buf, at + 12)
    table, out = at + head, {}
    for k in range(count):
        if flags & 1:                                   # sparse
            n, o = struct.unpack_from("<HH", buf, table + 4 * k)
            out[n] = at + start + o * 4
        elif flags & 2:                                 # 16-битные смещения
            o = struct.unpack_from("<H", buf, table + 2 * k)[0]
            if o != 0xFFFF:
                out[k] = at + start + o * 4
        else:
            o = struct.unpack_from("<I", buf, table + 4 * k)[0]
            if o != 0xFFFFFFFF:
                out[k] = at + start + o
    return out


def _string_ref(buf, at, head, entry):
    e = _entries(buf, at, head).get(entry)
    if e is None:
        return None
    size, flags = struct.unpack_from("<HH", buf, e)
    kind, data = (flags >> 8, struct.unpack_from("<I", buf, e + 4)[0]) if flags & 8 else struct.unpack_from("<BI", buf, e + size + 3)
    return data if kind == 3 else None


def _recolor_type(buf, at, head, value):
    changed = 0
    for e in set(_entries(buf, at, head).values()):
        size, eflags = struct.unpack_from("<HH", buf, e)
        if eflags & 8:                                  # компактная запись
            data = struct.unpack_from("<I", buf, e + 4)[0]
            new = value(eflags >> 8, data)
            if new and new != (eflags >> 8, data):
                struct.pack_into("<HI", buf, e + 2, (eflags & 0xFF) | new[0] << 8, new[1])
                changed += 1
        elif eflags & 1:                                # стиль: набор значений
            n = struct.unpack_from("<I", buf, e + 12)[0]
            changed += sum(_patch(buf, e + size + 12 * k + 4, value) for k in range(n))
        else:
            changed += _patch(buf, e + size, value)
    return changed


def edit_pak(data, fn):
    """Меняет строки в .pak (версия 5, UTF-8)."""
    version, enc, count, aliases = struct.unpack_from("<IIHH", data)
    if (version, enc) != (5, 1):
        raise ValueError(f"неизвестный pak: {version}/{enc}")
    rows = [struct.unpack_from("<HI", data, 12 + 6 * i) for i in range(count + 1)]
    alias = data[12 + 6 * (count + 1):][:4 * aliases]
    table, body, changed = b"", bytearray(), 0
    base = 12 + 6 * (count + 1) + 4 * aliases
    for i, (rid, off) in enumerate(rows):
        table += struct.pack("<HI", rid, base + len(body))
        if i < count:
            raw = data[off:rows[i + 1][1]]
            try:
                new = fn(raw.decode()).encode()
            except UnicodeDecodeError:
                new = raw
            changed += new != raw
            body += new
    return data[:12] + table + alias + body, changed


def _split(table):
    head = struct.unpack_from("<H", table, 2)[0]
    size = struct.unpack_from("<I", table, head + 4)[0]
    return table[:head], table[head:head + size], bytearray(table[head + size:])


def _types(packages):
    """Все ResTable_type в пакетах: (номер пакета, начало, размер заголовка)."""
    i = 0
    while i < len(packages):
        _, head, size = struct.unpack_from("<HHI", packages, i)
        j = i + head
        while j < i + size:
            kind, chead, csize = struct.unpack_from("<HHI", packages, j)
            if kind == 0x0201:
                yield packages[i + 8], j, chead
            j += csize
        i += size


def set_parent(table, style, parent):
    """Меняет родителя стиля."""
    head, pool, rest = _split(table)
    for package, at, chead in _types(rest):
        entry = _entries(rest, at, chead).get(style & 0xFFFF)
        if package == style >> 24 and rest[at + 8] == style >> 16 & 255 and entry is not None:
            struct.pack_into("<I", rest, entry + 8, parent)
    return head + pool + bytes(rest)


def merge(table, other):
    """Дописывает к таблице пакеты из другой таблицы вместе с их строками."""
    head, pool, rest = _split(table)
    _, add_pool, add = _split(other)
    first = struct.unpack_from("<I", pool, 8)[0]
    shift = lambda kind, data: (kind, data + first) if kind == 3 else None
    for _, at, chead in _types(add):
        _recolor_type(add, at, chead, shift)
    pool = _append(pool, pool_strings(add_pool))
    count = struct.unpack_from("<I", head, 8)[0] + struct.unpack_from("<I", other, 8)[0]
    body = pool + bytes(rest) + bytes(add)
    return head[:4] + struct.pack("<II", len(head) + len(body), count) + head[12:] + body


def _append(chunk, strings):
    """Дописывает строки в конец пула."""
    _, head, _, count, styles, flags, start, style_start = struct.unpack("<HHIIIIII", chunk[:28])
    end = style_start if styles else len(chunk)
    data, offs = bytearray(chunk[start:end]), []
    for s in strings:
        offs.append(len(data))
        units = len(s.encode("utf-16-le")) // 2
        raw = s.encode("utf-8" if flags & 0x100 else "utf-16-le")
        data += _enc8(units) + _enc8(len(raw)) + raw + b"\0" if flags & 0x100 else _enc16(units) + raw + b"\0\0"
    data += b"\0" * (-len(data) % 4)
    more = 4 * len(strings)
    body = (chunk[head:head + 4 * count] + struct.pack(f"<{len(offs)}I", *offs)
            + chunk[head + 4 * count:head + 4 * (count + styles)] + data + (chunk[style_start:] if styles else b""))
    return struct.pack("<HHIIIIII", 1, head, head + len(body), count + len(strings), styles, flags & ~1, start + more,
                       start + more + len(data) if styles else 0) + body


def set_color(table, color, argb):
    """Задаёт цвет ресурса во всех его вариантах."""
    head, pool, rest = _split(table)
    found = 0
    for package, at, chead in _types(rest):
        entry = _entries(rest, at, chead).get(color & 0xFFFF)
        if package != color >> 24 or rest[at + 8] != color >> 16 & 255 or entry is None:
            continue
        size, flags = struct.unpack_from("<HH", rest, entry)
        if flags & 8:                                   # компактная запись
            struct.pack_into("<HI", rest, entry + 2, (flags & 0xFF) | 0x1C << 8, argb)
        else:
            struct.pack_into("<BI", rest, entry + size + 3, 0x1C, argb)
        found += 1
    if not found:
        raise ValueError(f"нет цвета {color:#x}")
    return head + pool + bytes(rest)


def rename_table(table, name):
    """Имя пакета внутри таблицы. Если оно не совпадает с пакетом приложения, Honor не скругляет значок."""
    head, pool, rest = _split(table)
    raw = name.encode("utf-16-le")
    if len(raw) > 254:
        raise ValueError("слишком длинное имя пакета")
    rest[12:268] = raw.ljust(256, b"\0")
    return head + pool + bytes(rest)


def _xml(data):
    """Части двоичного XML: пул строк, id атрибутов, тело."""
    size = struct.unpack_from("<I", data, 12)[0]
    at = 8 + size
    kind, head, length = struct.unpack_from("<HHI", data, at)
    if kind != 0x0180:
        raise ValueError("нет карты атрибутов")
    return data[8:at], struct.unpack_from(f"<{(length - head) // 4}I", data, at + head), data[at:at + length], data[at + length:]


def add_components(manifest, other):
    """Дописывает содержимое <application> из манифеста other в конец <application> манифеста."""
    pool, ids, id_chunk, body = _xml(manifest)
    add_pool, add_ids, _, add = _xml(other)
    names, add_names, fresh = pool_strings(pool), pool_strings(add_pool), []
    plain = {s: i for i, s in reversed(list(enumerate(names))) if i >= len(ids)}

    def index(i):
        if i == 0xFFFFFFFF:
            return i
        if i < len(add_ids):                            # имя атрибута узнаём по его id
            return ids.index(add_ids[i])
        s = add_names[i]
        if s not in plain:
            plain[s] = len(names) + len(fresh)
            fresh.append(s)
        return plain[s]

    def chunks(data):
        i = 0
        while i < len(data):
            kind, _, size = struct.unpack_from("<HHI", data, i)
            yield kind, i, size
            i += size

    extra, inside = bytearray(), False
    for kind, i, size in chunks(add):
        tag = add_names[struct.unpack_from("<I", add, i + 20)[0]] if kind in (0x0102, 0x0103) else None
        if tag == "application":
            inside = kind == 0x0102
            continue
        if not inside:
            continue
        c = bytearray(add[i:i + size])
        for at in (12, 16, 20) if tag else ():
            struct.pack_into("<I", c, at, index(struct.unpack_from("<I", c, at)[0]))
        if kind == 0x0102:
            start, step, count = struct.unpack_from("<HHH", c, 24)
            for k in range(count):
                at = 16 + start + k * step
                for off in (0, 4, 8):
                    struct.pack_into("<I", c, at + off, index(struct.unpack_from("<I", c, at + off)[0]))
                if c[at + 15] == 3:
                    struct.pack_into("<I", c, at + 16, index(struct.unpack_from("<I", c, at + 16)[0]))
        elif kind != 0x0103:
            raise ValueError(f"неожиданный узел {kind:#x}")
        extra += c
    end = [i for kind, i, _ in chunks(body) if kind == 0x0103 and names[struct.unpack_from("<I", body, i + 20)[0]] == "application"]
    if len(end) != 1:
        raise ValueError("не найден конец <application>")
    out = _append(pool, fresh) + id_chunk + body[:end[0]] + bytes(extra) + body[end[0]:]
    return struct.pack("<HHI", 3, 8, 8 + len(out)) + out
