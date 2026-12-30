"""Профиль для Android: какие методы скомпилировать заранее, прямо при установке.

Без него новая версия первые часы работает на интерпретаторе и подтормаживает: телефон компилирует
приложения сам, но только ночью на зарядке. Формат 015 из ART (libprofile), файл
assets/art-profile/baseline.prof внутри APK читает установщик Android 15 и новее.
"""
import struct
import zlib

HOT, STARTUP, POST_STARTUP = 1, 2, 4


def counts(dex):
    """Контрольная сумма, число типов, число методов и классы (номера типов), у которых есть код."""
    if dex[:4] != b"dex\n":
        raise SystemExit("это не dex")
    checksum = zlib.crc32(dex)          # ART сверяет CRC записи в APK, а не сумму из заголовка dex
    types, = struct.unpack_from("<I", dex, 0x40)
    methods, = struct.unpack_from("<I", dex, 0x58)
    class_count, class_at = struct.unpack_from("<II", dex, 0x60)
    classes, hot = [], set()

    def uleb(at):
        value = shift = 0
        while True:
            byte = dex[at]
            at += 1
            value |= (byte & 127) << shift
            if byte < 128:
                return value, at
            shift += 7

    for i in range(class_count):
        kind, _, _, _, _, _, data, _ = struct.unpack_from("<8I", dex, class_at + 32 * i)
        classes.append(kind)
        if not data:
            continue
        sizes, at = [], data
        for _ in range(4):
            n, at = uleb(at)
            sizes.append(n)
        for _ in range(2 * (sizes[0] + sizes[1])):
            _, at = uleb(at)
        for n in sizes[2:]:
            index = 0
            for _ in range(n):
                step, at = uleb(at)
                _, at = uleb(at)
                code, at = uleb(at)
                index += step
                if code:
                    hot.add(index)
    return checksum, types, methods, sorted(classes), sorted(hot)


def deltas(numbers, tail=b""):
    out, last = [], 0
    for n in numbers:
        out.append(struct.pack("<H", n - last) + tail)
        last = n
    return b"".join(out)


def build(dexes):
    """dexes: [(имя в APK, байты)] в порядке classes.dex, classes2.dex, …"""
    files, classes, methods = [struct.pack("<H", len(dexes))], [], []
    for number, (name, dex) in enumerate(dexes):
        checksum, types, total, kinds, hot = counts(dex)
        key = name.encode()
        files.append(struct.pack("<IIIH", checksum, types, total, len(key)) + key)
        classes.append(struct.pack("<HH", number, len(kinds)) + deltas(kinds))
        body = struct.pack("<H", HOT) + deltas(hot, b"\0\0")          # по два байта: данных о вызовах нет
        methods.append(struct.pack("<HI", number, len(body)) + body)
    sections = [(0, b"".join(files), False), (2, b"".join(classes), True), (3, b"".join(methods), True)]
    at = 4 + 4 + 4 + 16 * len(sections)
    table, data = [], []
    for kind, raw, packed in sections:
        body = zlib.compress(raw, 9) if packed else raw
        table.append(struct.pack("<IIII", kind, at, len(body), len(raw) if packed else 0))
        data.append(body)
        at += len(body)
    return b"pro\0" + b"015\0" + struct.pack("<I", len(sections)) + b"".join(table) + b"".join(data)
