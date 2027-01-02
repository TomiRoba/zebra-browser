"""Собирает «Зебру» из готового APK Bare Browser.  Запуск: python build.py"""
import base64
import hashlib
import io
import json
import os
import re
import secrets
import shutil
import struct
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent
os.chdir(ROOT)
sys.path.insert(0, str(ROOT / "tools"))
sys.stdout.reconfigure(encoding="utf-8")
sys.stderr.reconfigure(encoding="utf-8")
import icon  # noqa: E402
import leaf  # noqa: E402
import restable  # noqa: E402
import artprofile  # noqa: E402
import splash  # noqa: E402
import voice  # noqa: E402
import zebra  # noqa: E402

VERSION = "1.7.3"
PACKAGE = "app.zebra.browser"
REPO = "https://github.com/TomiRoba/zebra-browser"
APK = "Zebra-arm64.apk"     # имя в релизе: по нему приложение скачивает обновление
BASE = Path("base/Bare-2.3.0-arm64-v8a.apk")
BASE_SHA = "d4c85c667ad76bb744a277ebf2becc99443c8b35aea4ede73d5bfa2731db31f2"
UBLOCK = Path("base/uBlock0_1.77.4.chromium.crx")
UBLOCK_SHA = "a61935b3d43bb6cae673aadb1f3ed25a26b6dcfa2b875d7b2fc97d8dafe2c807"
COOKIES = Path("base/cookies-1.1.9.crx")
COOKIES_SHA = "46b6cdc30343dd297c6d34d9179c5e1cc1ee404c8e63b154def158e13010c37d"
UBLOCK_OLD, UBLOCK_NEW = b"1.75.0", b"1.77.4"

# python build.py --test собирает отдельное приложение, которое ставится рядом с основным.
if "--test" in sys.argv:
    # Старая версия, чтобы на ней проверять обновление до последнего релиза.
    PACKAGE, APK_OUT, VERSION = PACKAGE + ".test", "Zebra-test.apk", "0.9.0"
else:
    APK_OUT = APK

ADDRESS_BAR = "res/89H.xml"
WORK, OUT, KEYS = Path("work"), Path("out"), Path("keys")
SDK = Path(os.environ["ANDROID_HOME"])
BT = SDK / "build-tools/36.0.0"
ANDROID_JAR = SDK / "platforms/android-36/android.jar"


def run(*cmd, **kw):
    r = subprocess.run([str(c) for c in cmd], capture_output=True, text=True, errors="replace", **kw)
    if r.returncode:
        sys.exit(f"Ошибка: {Path(str(cmd[0])).name}\n{r.stdout[-3000:]}\n{r.stderr[-3000:]}")
    return r.stdout


def check(path, sha):
    if hashlib.sha256(path.read_bytes()).hexdigest() != sha:
        sys.exit(f"{path}: хеш не совпал, файл повреждён или подменён")


# --- строки -----------------------------------------------------------------
NAME = re.compile(r"(?<![A-Za-z0-9_./-])Bare(?![A-Za-z0-9_])")


def rename(text):
    if text == "Bare":
        return "Зебра"
    if text == "BARE":
        return "ЗЕБРА"
    if text == "Bare is built on Chromium.":
        return "Zebra is built on Bare Browser and Chromium."
    return NAME.sub("Zebra", text)


def rename_package(text):
    if text == "2.3.0":
        return VERSION
    # Имён может быть несколько через «;». Действия push зашиты и в коде, их не трогаем.
    return re.sub(r"(?<![\w.])org\.barebrowser(?!\.push\.)(?![\w])", PACKAGE, text)


# --- цвета ------------------------------------------------------------------
def tone(l):
    """Серый с заданной светлотой L* (0-100)."""
    y = ((l + 16) / 116) ** 3 if l > 8 else l / 903.3
    v = 12.92 * y if y <= 0.0031308 else 1.055 * y ** (1 / 2.4) - 0.055
    return round(max(0, min(1, v)) * 255)


# роль: (светлая тема, тёмная тема)
ROLES = {
    "primary": (8, 96), "on_primary": (100, 8), "primary_container": (88, 26), "on_primary_container": (8, 94),
    "secondary": (20, 88), "on_secondary": (100, 10), "secondary_container": (90, 22), "on_secondary_container": (8, 94),
    "tertiary": (20, 88), "on_tertiary": (100, 10), "tertiary_container": (90, 22), "on_tertiary_container": (8, 94),
    "error": (25, 85), "on_error": (100, 10), "error_container": (88, 28), "on_error_container": (8, 94),
    "background": (100, 0), "on_background": (6, 95), "surface": (100, 0), "on_surface": (6, 95),
    "surface_variant": (92, 22), "on_surface_variant": (28, 80), "surface_tint": (8, 96),
    "surface_bright": (100, 20), "surface_dim": (88, 0), "surface_container_lowest": (100, 0),
    "surface_container_low": (97, 6), "surface_container": (95, 9), "surface_container_high": (93, 13),
    "surface_container_highest": (90, 18), "outline": (45, 60), "outline_variant": (82, 28),
    "inverse_surface": (18, 92), "inverse_on_surface": (96, 12), "inverse_primary": (90, 20),
}


def version_code():
    major, minor, patch = map(int, VERSION.split("."))
    return 802100000 + major * 10000 + minor * 100 + patch


def set_version(attrs, _):
    return {"versionCode": (0x10, version_code())} if "versionCode" in attrs else {}


# --- логотип ----------------------------------------------------------------
BLACK, WHITE, CLEAR = (0x1C, 0xFF000000), (0x1C, 0xFFFFFFFF), (0x1C, 0)
OLD_BACK, OLD_FRONT, OLD_LETTER = "M 235.0 840.7 C 199.5", "M 235.0 840.7 C 255.8", "M778 -24C1055"
LETTERS = (OLD_LETTER, "M410 -19C545", "M86 0H486V506", "M607 -24C885")



def made_in(english):
    """Подпись про Сан-Франциско относится к Bare: «Зебра» сделана в Ташкенте."""
    return lambda text: text.replace("Сан-Франциско", "Ташкенте") if "Франциско" in text else english


MADE_IN = {0x7F14079A: made_in("Made with ❤️ in Tashkent"), 0x7F1409E6: made_in("in Tashkent"),
           0x7F1409E9: made_in("Made with love in Tashkent"),
           0x7F1407A5: lambda text:             # подсказка в редакторе меню, не длиннее четырёх строк
               "Нажмите пункт, чтобы скрыть или вернуть. Перетащите за ≡, чтобы переставить. "
               "Кнопки у адресной строки меняются удержанием." if "Нажмите" in text else text}


def relogo(data):
    """Меняет логотип Bare на букву Z с ушками, если он есть в этом векторе."""
    if OLD_BACK.encode("utf-16-le") not in data and OLD_BACK.encode() not in data and \
            OLD_FRONT.encode("utf-16-le") not in data and OLD_FRONT.encode() not in data and \
            OLD_LETTER.encode("utf-16-le") not in data and OLD_LETTER.encode() not in data:
        return data, 0
    mono = []

    def paint(attrs, names):
        if "pathData" not in attrs or "fillColor" not in attrs:
            return {}
        path = names[attrs["pathData"][1]]
        if path.startswith((OLD_BACK, OLD_FRONT)):
            if attrs["fillColor"][0] != restable.REFERENCE:     # одноцветный значок
                mono.append(1)
                return {}
            return {"fillColor": BLACK if path.startswith(OLD_BACK) else WHITE}
        if path.startswith(LETTERS):
            return {"fillColor": CLEAR, "strokeWidth": (0x04, struct.unpack("<I", struct.pack("<f", 190))[0])}
        return {}

    def path(text):
        if text.startswith(OLD_BACK):
            return "M 0 0" if mono else zebra.BACK
        if text.startswith(OLD_FRONT):
            return zebra.FRONT
        if text.startswith(OLD_LETTER):
            return leaf.WORD
        return "M 0 0" if text.startswith(LETTERS) else text

    data = restable.set_attrs(data, paint)
    return restable.edit_xml(data, path)[0], 1


def system_colors():
    """Системные цвета зависят от обоев: заменяем их фиксированными серыми."""
    table = {}
    for line in Path("tools/system_colors.txt").read_text().splitlines():
        name, rid = line.split()
        name = name.removeprefix("system_")
        if m := re.fullmatch(r"(accent|neutral)[123]_(\d+)|error_(\d+)", name):
            l = 100 - int(m[2] or m[3]) / 10
            if m[1] == "accent":            # акценты уводим к чёрному и белому
                l = l * 0.35 if l < 50 else (96 if 75 <= l <= 85 else l)
        elif m := re.fullmatch(r"(.+)_(light|dark)", name):
            if m[1] not in ROLES:
                continue
            l = ROLES[m[1]][m[2] == "dark"]
        elif name.endswith(("_fixed", "_fixed_dim", "_fixed_variant")):
            l = {"fixed": 90, "dim": 80, "variant": 30}[name.rsplit("_", 1)[1]]
            if name.startswith("on_") and name.endswith("_fixed"):
                l = 10
        else:
            continue
        table[int(rid)] = 0xFF000000 | tone(l) * 0x010101
    return table


SYSTEM = system_colors()


def gray(kind, data):
    if kind == restable.REFERENCE:
        return (0x1C, SYSTEM[data]) if data in SYSTEM else None
    if kind not in restable.COLOR_TYPES:
        return None
    r, g, b = data >> 16 & 255, data >> 8 & 255, data & 255
    if r == g == b:
        return None
    v = round(0.299 * r + 0.587 * g + 0.114 * b)
    return 0x1C, data & 0xFF000000 | v * 0x010101


# --- расширения -------------------------------------------------------------
def crx_parts(blob):
    """Возвращает zip и открытый ключ, от которого посчитан id расширения."""
    def varint(b, i):
        n = shift = 0
        while True:
            c = b[i]
            i, n, shift = i + 1, n | (c & 127) << shift, shift + 7
            if c < 128:
                return n, i

    def fields(b):
        i = 0
        while i < len(b):
            tag, i = varint(b, i)
            size, i = varint(b, i)
            yield tag >> 3, b[i:i + size]
            i += size

    size = struct.unpack_from("<I", blob, 8)[0]
    top = list(fields(blob[12:12 + size]))
    cid = dict(fields(next(v for k, v in top if k == 10000)))[1]
    keys = [dict(fields(v))[1] for k, v in top if k in (2, 3)]
    return blob[12 + size:], next(k for k in keys if hashlib.sha256(k).digest()[:16] == cid)


def pack(files):
    buf = io.BytesIO()
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED) as z:
        for name in sorted(files):
            z.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), files[name], zipfile.ZIP_DEFLATED)
    return buf.getvalue()


def with_key(files, key):
    manifest = json.loads(files["manifest.json"])
    manifest["key"] = base64.b64encode(key).decode()    # постоянный id
    manifest.pop("update_url", None)
    files["manifest.json"] = json.dumps(manifest, ensure_ascii=False, indent=2).encode()
    return files


def png(im, size=None):
    buf = io.BytesIO()
    (im.resize((size, size), icon.Image.LANCZOS) if size else im).save(buf, "PNG", optimize=True)
    return buf.getvalue()


# Chromium 159 и после обновления расширения запускает старый фоновый скрипт, пока не сменится id.
# Поэтому вместе с фоновым кодом меняют ключ расширения (и id в Boot), а потом хеш здесь.
WORKERS = {
    "anchor": (("background.js", "sites.js"), "14532cfa6fea080b"),
    "lastik": (("background.js", "core.js"), "09513a7e8ef9c779"),
}


def check_workers():
    for name, (files, known) in WORKERS.items():
        code = b"".join(Path("extension", name, f).read_bytes() for f in files)
        if hashlib.sha256(code).hexdigest()[:16] != known:
            sys.exit(f"{name}: фоновый код изменился, расширению нужен новый ключ (см. WORKERS в build.py)")


def extensions():
    check_workers()
    blob, key = crx_parts(COOKIES.read_bytes())
    with zipfile.ZipFile(io.BytesIO(blob)) as z:
        cookies = {n: z.read(n) for n in z.namelist() if not n.endswith("/") and not n.startswith("_metadata/")}
    src = Path("extension/lastik")
    lastik = {p.name: p.read_bytes() for p in src.iterdir()}
    lastik.update({f"icon{s}.png": png(icon.eraser(s)) for s in (16, 32, 48, 128)})
    pub = subprocess.run(["openssl", "rsa", "-in", str(KEYS / "lastik.pem"), "-pubout", "-outform", "DER"],
                         capture_output=True, check=True).stdout
    # У этих двух открытый ключ лежит в manifest.json, от него постоянный id (он же в Boot).
    own = {}
    for name, draw in (("jump", icon.jump), ("anchor", icon.anchor)):
        own[name] = {p.name: p.read_bytes() for p in Path("extension", name).iterdir()}
        own[name].update({f"icon{s}.png": png(draw(s)) for s in (16, 32, 48, 128)})
    out = {"assets/zebra/leaf.txt": f"{leaf.BACK}\n{leaf.FRONT}\n".encode()}
    for name, files in (("lastik", with_key(lastik, pub)), ("cookies", with_key(cookies, key)), *own.items()):
        blob = pack(files)
        out[f"assets/zebra/{name}.zip"] = blob
        out[f"assets/zebra/{name}.sha256"] = hashlib.sha256(blob).hexdigest().encode()
    return out


# --- код --------------------------------------------------------------------
HOOK = """    sget-object v1, Lh14;->a:Landroid/content/Context;
    invoke-static {v1}, Lorg/zebra/Boot;->extensions(Landroid/content/Context;)Ljava/lang/String;
    move-result-object v1
    if-eqz v1, :zebra_none
    const-string v4, "load-extension"
    invoke-virtual {v0, v4, v1}, Lorg/chromium/base/CommandLine;->a(Ljava/lang/String;Ljava/lang/String;)V
    :zebra_none
"""


def patch_once(path, old, new):
    text = path.read_text(encoding="utf-8")
    if text.count(old) != 1:
        sys.exit(f"{path.name}: место правки найдено {text.count(old)} раз вместо одного")
    path.write_text(text.replace(old, new), encoding="utf-8", newline="\n")


def logo_code(path):
    """Тот же логотип в классе, который рисует анимированный логотип."""
    text = path.read_text(encoding="utf-8")
    for old, new in ((OLD_BACK, zebra.BACK), (OLD_FRONT, zebra.FRONT)):
        text, n = re.subn('"' + re.escape(old) + '[^"]*"', '"' + new + '"', text)
        if n != 1:
            sys.exit("логотип в коде не найден")
    # Рисует теперь src/org/zebra/Zebra.java: зебра появляется и моргает.
    text, n = re.subn(r"(\.method public final draw\(Landroid/graphics/Canvas;\)V\n).*?(\.end method)",
                      lambda m: m[1] + LOGO_DRAW + m[2], text, count=1, flags=re.S)
    if n != 1:
        sys.exit("рисование логотипа не найдено")
    # Бесконечная анимация основы перерисовывала экран на каждом кадре, даже когда ничего не происходит.
    text, n = re.subn(r"(\.method public final start\(\)V\n).*?(\.end method)", r"\1    .locals 0\n    return-void\n\2", text, count=1, flags=re.S)
    if n != 1:
        sys.exit("анимация логотипа не найдена")
    path.unlink()
    (WORK / "apk/smali_classes2/y01.smali").write_text(text, encoding="utf-8", newline="\n")


LOGO_DRAW = """    .locals 9
    move-object v0, p1
    move-object v1, p0
    iget-object v2, p0, Ly01;->x:Landroid/graphics/drawable/Drawable;
    iget v3, p0, Ly01;->q:F
    iget v4, p0, Ly01;->r:F
    iget v5, p0, Ly01;->s:F
    iget v6, p0, Ly01;->t:F
    iget v7, p0, Ly01;->u:F
    iget v8, p0, Ly01;->C:F
    invoke-static/range {v0 .. v8}, Lorg/zebra/Zebra;->draw(Landroid/graphics/Canvas;Landroid/graphics/drawable/Drawable;Landroid/graphics/drawable/Drawable;FFFFFF)V
    return-void
"""


def move(name):
    """В classes.dex занят весь лимит в 65536 методов, а в classes2.dex место есть."""
    (WORK / f"apk/smali_classes2/{name}.smali").parent.mkdir(parents=True, exist_ok=True)
    shutil.move(WORK / f"apk/smali/{name}.smali", WORK / f"apk/smali_classes2/{name}.smali")
    return WORK / f"apk/smali_classes2/{name}.smali"


def tight(path):
    """Убирает номера строк и пустые строки, чтобы правки не зависели от них."""
    text = path.read_text(encoding="utf-8")
    path.write_text(re.sub(r"(?m)^\s*(\.line \d+)?\n", "", text), encoding="utf-8", newline="\n")
    return path


def slots():
    """Кнопки у адресной строки: к 19 вариантам основы добавляется «Убрать кнопку» (номер 0x13)."""
    row = tight(move("bh"))
    patch_once(row, "    const/16 v0, 0x13\n    new-array v0, v0, [I\n", "    const/16 v0, 0x14\n    new-array v0, v0, [I\n")
    patch_once(row, "        0x0\n        0x1\n        0x2\n", "        0x13\n        0x0\n        0x1\n        0x2\n")
    patch_once(row, "    const/16 v10, 0x12\n    if-gt v9, v10, :cond_1\n", "    const/16 v10, 0x13\n    if-gt v9, v10, :cond_1\n")
    for method, field, first in ((".method public static e(I)I\n    .locals 1\n", "sNoneIcon", "v0"),
                                 (".method public final g(I)I\n    .locals 2\n", "sNoneName", "v0")):
        patch_once(row, method, method + f"""    const/16 {first}, 0x13
    if-ne p{0 if "static" in method else 1}, {first}, :zebra_own
    sget {first}, Lorg/zebra/Slots;->{field}:I
    return {first}
    :zebra_own
""")
    # На пустом месте остаётся невидимая кнопка: её удерживают, чтобы вернуть что-нибудь на место.
    alpha = "    :goto_3\n    invoke-virtual {p1, v1}, Landroid/view/View;->setAlpha(F)V\n"
    patch_once(row, alpha, """    :goto_3
    const/16 v3, 0x13
    if-ne p2, v3, :zebra_seen
    const/4 v1, 0x0
    :zebra_seen
    invoke-virtual {p1, v1}, Landroid/view/View;->setAlpha(F)V
""")
    patch_once(tight(WORK / "apk/smali/wg.smali"), "    const/16 v13, 0x13\n", "    const/16 v13, 0x14\n")
    pick = tight(move("rg"))
    # Обмен местами с такой же кнопкой не нужен: пустых мест может быть несколько.
    patch_once(pick, "    if-eq v3, v0, :cond_0\n", "    if-eq v3, v0, :cond_0\n    const/16 v4, 0x13\n    if-eq p0, v4, :cond_0\n")
    patch_once(pick, "    aput p0, v1, v0\n", """    const/4 v4, 0x5
    aput p0, v1, v0
    iget-object v0, p1, Lbh;->a:Le23;
    invoke-static {v0, p0}, Lorg/zebra/Slots;->chosen(Landroid/content/Context;I)V
""")


def menu():
    """Вместо подсказки, которая сама исчезает, в конце меню всегда есть «Настроить меню»."""
    path = tight(move("b11"))
    text, n = re.subn(r'    const-string v3, "Bare\.AppMenu\.EditTipCount"\n.*?    :cond_2f\n', """    const v2, 0x7f0101ee
    sget v3, Lorg/zebra/Slots;->sMenuName:I
    sget v4, Lorg/zebra/Slots;->sMenuIcon:I
    const/4 v5, 0x0
    invoke-static/range {v0 .. v5}, Lr60;->l(Landroid/content/Context;Lo60;IIIZ)Lorg/chromium/ui/modelutil/PropertyModel;
    move-result-object v1
    const/4 v2, 0x1
    invoke-static {v1, v2}, Lr60;->o(Lorg/chromium/ui/modelutil/PropertyModel;Z)Li99;
    move-result-object v1
    invoke-virtual {v9, v1}, Lqy8;->H(Ljava/lang/Object;)V
    :cond_2f
""", path.read_text(encoding="utf-8"), flags=re.S)
    if n != 1:
        sys.exit("подсказка меню не найдена")
    path.write_text(text, encoding="utf-8", newline="\n")
    # Настройки строки поиска для главного экрана: обычный пункт, его можно скрыть и переставить.
    # Номер и имя берём у пункта ai_mode, которого в этой сборке не бывает.
    start = "    move-object/from16 v9, p2\n"
    patch_once(path, start, start + """    const v2, 0x7f0106ad
    sget v3, Lorg/zebra/Slots;->sWidgetName:I
    sget v4, Lorg/zebra/Slots;->sWidgetIcon:I
    const/4 v5, 0x0
    invoke-static/range {v0 .. v5}, Lr60;->l(Landroid/content/Context;Lo60;IIIZ)Lorg/chromium/ui/modelutil/PropertyModel;
    move-result-object v1
    const/4 v2, 0x1
    invoke-static {v1, v2}, Lr60;->o(Lorg/chromium/ui/modelutil/PropertyModel;Z)Li99;
    move-result-object v1
    invoke-virtual {v9, v1}, Lqy8;->H(Ljava/lang/Object;)V
    move-object/from16 v1, p1
""")
    passwords = "    const v8, 0x7f0101fc\n    if-ne v0, v8, :cond_7\n"
    patch_once(tight(WORK / "apk/smali/e23.smali"), passwords, f"""    const v8, 0x7f0106ad
    if-ne v0, v8, :zebra_widget
    new-instance v0, Landroid/content/Intent;
    const-string v1, "android.appwidget.action.APPWIDGET_CONFIGURE"
    invoke-direct {{v0, v1}}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V
    const-string v1, "{PACKAGE}"
    const-string v8, "org.zebra.BarSettings"
    invoke-virtual {{v0, v1, v8}}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;
    invoke-virtual {{v2, v0}}, Landroid/content/Context;->startActivity(Landroid/content/Intent;)V
    goto/16 :goto_16
    :zebra_widget
""" + passwords)
    # Два вида меню, в каждом свой рисовальщик ручек «≡»: названия не должны под них заезжать.
    for name, code in (("s50", """    invoke-virtual {v0}, Lt50;->b()Z
    move-result v1
    iget-object v2, v0, Lt50;->q:Landroid/widget/ListView;
"""), ("t91", """    invoke-virtual {v0}, Lu91;->b()Z
    move-result v1
    iget-object v2, v0, Lu91;->R:Lv91;
    iget-object v2, v2, Lv91;->b:Landroid/widget/ListView;
""")):
        head = code[:code.index("    iget-object")]
        patch_once(tight(WORK / f"apk/smali_classes2/{name}.smali"), head,
                   code + "    invoke-static {v2, v1}, Lorg/zebra/Slots;->handles(Landroid/widget/ListView;Z)V\n")


HANDLE_DRAW = """    .locals 8
    iget-boolean v0, p0, Lqh1;->R:Z
    if-eqz v0, :zebra_none
    # В полноэкранном видео ручка не нужна: ни на экране, ни под пальцем.
    invoke-static {p0}, Lorg/zebra/Handle;->fullscreen(Landroid/view/View;)Z
    move-result v0
    if-eqz v0, :zebra_draw
    const/4 v0, 0x0
    iput v0, p0, Lqh1;->B:F
    goto :zebra_none
    :zebra_draw
    move-object v0, p1
    iget-object v1, p0, Lqh1;->q:Landroid/graphics/Paint;
    iget-object v2, p0, Lqh1;->r:Landroid/graphics/RectF;
    invoke-virtual {p0}, Landroid/view/View;->getWidth()I
    move-result v3
    iget v4, p0, Lqh1;->s:F
    iget v5, p0, Lqh1;->U:F
    iget v6, p0, Lqh1;->B:F
    iget v7, p0, Lqh1;->C:F
    invoke-static/range {v0 .. v7}, Lorg/zebra/Handle;->draw(Landroid/graphics/Canvas;Landroid/graphics/Paint;Landroid/graphics/RectF;IFFFF)V
    :zebra_none
    return-void
"""


BOOKMARKS_START = """.method public static zebraStart(Landroid/net/Uri;Lorg/chromium/chrome/browser/bookmarks/BookmarkModel;)Ly82;
    .locals 3
    invoke-static {p0, p1}, Ly82;->b(Landroid/net/Uri;Lorg/chromium/chrome/browser/bookmarks/BookmarkModel;)Ly82;
    move-result-object v0
    iget-object v1, v0, Ly82;->c:Lorg/chromium/components/bookmarks/BookmarkId;
    if-eqz v1, :zebra_same
    invoke-virtual {p1}, Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;->t()Lorg/chromium/components/bookmarks/BookmarkId;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/lang/Object;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :zebra_same
    invoke-virtual {p1}, Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;->c()Z
    move-result v1
    if-eqz v1, :zebra_local
    invoke-virtual {p1}, Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;->h()Lorg/chromium/components/bookmarks/BookmarkId;
    move-result-object v1
    goto :zebra_check
    :zebra_local
    invoke-virtual {p1}, Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;->q()Lorg/chromium/components/bookmarks/BookmarkId;
    move-result-object v1
    :zebra_check
    if-eqz v1, :zebra_same
    invoke-virtual {p1, v1}, Lorg/chromium/chrome/browser/bookmarks/BookmarkBridge;->e(Lorg/chromium/components/bookmarks/BookmarkId;)Z
    move-result v2
    if-eqz v2, :zebra_same
    invoke-static {p1, v1}, Ly82;->a(Lorg/chromium/chrome/browser/bookmarks/BookmarkModel;Lorg/chromium/components/bookmarks/BookmarkId;)Ly82;
    move-result-object v0
    :zebra_same
    return-object v0
.end method
"""


def fixes():
    """Мелкие ошибки основы."""
    # Пока адрес редактируют, кнопки панели прозрачны, но лежат поверх «Копировать» и «Поделиться» и ловят нажатия.
    row = tight(move("ah"))
    patch_once(row, "# virtual methods\n", """# virtual methods
.method public final dispatchTouchEvent(Landroid/view/MotionEvent;)Z
    .locals 2
    invoke-static {p0, p1}, Lorg/zebra/Slots;->touch(Landroid/view/View;Landroid/view/MotionEvent;)V
    invoke-virtual {p0}, Landroid/view/View;->getAlpha()F
    move-result v0
    const/high16 v1, 0x3f000000
    cmpg-float v0, v0, v1
    if-gez v0, :zebra_seen
    const/4 v0, 0x0
    return v0
    :zebra_seen
    invoke-super {p0, p1}, Landroid/widget/LinearLayout;->dispatchTouchEvent(Landroid/view/MotionEvent;)Z
    move-result v0
    return v0
.end method
""")
    # Список выбора кнопки открывается после настоящего удержания (Slots.hold), а не затянувшегося нажатия.
    listen = tight(WORK / "apk/smali/zg.smali")
    patch_once(listen, "# instance fields\n", ".implements Ljava/lang/Runnable;\n# instance fields\n")
    patch_once(listen, "    iget-object p1, p0, Lzg;->b:Lah;\n", "    iget-object v1, p0, Lzg;->b:Lah;\n")
    patch_once(listen, "    iput-boolean v0, p1, Lah;->r:Z\n", "    iput-boolean v0, v1, Lah;->r:Z\n")
    patch_once(listen, ".method public final onLongPress(Landroid/view/MotionEvent;)V\n    .locals 1\n",
               """.method public final onLongPress(Landroid/view/MotionEvent;)V
    .locals 1
    iget-object v0, p0, Lzg;->b:Lah;
    invoke-static {v0, p0}, Lorg/zebra/Slots;->hold(Landroid/view/View;Ljava/lang/Runnable;)V
    return-void
.end method
.method public final run()V
    .locals 2
""")
    # То же с кнопкой меню: спрятан её родитель, а проверяли только её саму.
    bar = tight(WORK / "apk/smali/org/chromium/chrome/browser/toolbar/top/ToolbarPhone.smali")
    patch_once(bar, """    const v0, 0x7f01085e
    invoke-virtual {p0, v0}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object p0
    const/4 v0, 0x0
    if-eqz p0, :cond_0
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I
    move-result v1
    if-nez v1, :cond_0
""", """    const v0, 0x7f01085e
    invoke-virtual {p0, v0}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object p0
    const/4 v0, 0x0
    if-eqz p0, :cond_0
    invoke-virtual {p0}, Landroid/view/View;->isShown()Z
    move-result v1
    if-eqz v1, :cond_0
""")
    # Ручка прокрутки: вместо крупной «таблетки» тонкая полоска (src/org/zebra/Handle.java).
    thumb = WORK / "apk/smali/qh1.smali"
    text, n = re.subn(r"(\.method public final onDraw\(Landroid/graphics/Canvas;\)V\n).*?(\.end method)",
                      lambda m: m[1] + HANDLE_DRAW + m[2], thumb.read_text(encoding="utf-8"), count=1, flags=re.S)
    if n != 1:
        sys.exit("рисование ручки прокрутки не найдено")
    thumb.write_text(text, encoding="utf-8", newline="\n")
    # На длинных страницах она не прячется совсем, а касания ловит уже, чем раньше (28 dp вместо 48).
    patch_once(tight(thumb), """    const/high16 v4, 0x42400000    # 48.0f
    mul-float/2addr v0, v4
""", """    const/high16 v4, 0x41e00000    # 28.0f
    mul-float/2addr v0, v4
""")
    patch_once(WORK / "apk/smali/ph1.smali", "    const/high16 v13, 0x42400000    # 48.0f\n",
               "    const/high16 v13, 0x41e00000    # 28.0f\n")
    patch_once(tight(WORK / "apk/smali/oh1.smali"), """    const-wide/16 v0, 0xfa
    const/4 v2, 0x0
""", """    iget v0, p0, Lqh1;->V:I
    iget v1, p0, Lqh1;->W:I
    invoke-static {v0, v1}, Lorg/zebra/Handle;->rest(II)F
    move-result v2
    const-wide/16 v0, 0xfa
""")
    # Закладки открываются сразу внутри «Мобильных закладок»; в корень ведёт стрелка «назад».
    patch_once(WORK / "apk/smali/z62.smali", "Ly82;->b(Landroid/net/Uri;", "Ly82;->zebraStart(Landroid/net/Uri;")
    patch_once(WORK / "apk/smali/y82.smali", "# virtual methods\n", BOOKMARKS_START + "# virtual methods\n")
    # Ярлыки на новой вкладке: вместо буквы логотип с самого сайта (src/org/zebra/SiteIcons.java).
    tile = tight(move("n8h"))
    patch_once(tile, "# instance fields\n", ".implements Lorg/zebra/SiteIcons$Ready;\n# instance fields\n")
    patch_once(tile, "    iput p4, v1, Lb7h;->d:I\n", """    iput p4, v1, Lb7h;->d:I
    new-instance v4, Ln7h;
    invoke-direct {v4}, Ljava/lang/Object;-><init>()V
    iget-object v3, p0, Ln8h;->b:Ln7h;
    iget-object v2, v3, Ln7h;->q:Lo7h;
    iput-object v2, v4, Ln7h;->q:Lo7h;
    iput-object v1, v4, Ln7h;->r:Lb7h;
    iget-object v3, p0, Ln8h;->c:Lo8h;
    new-instance v2, Ln8h;
    invoke-direct {v2, v3, v1, v4}, Ln8h;-><init>(Lo8h;Lb7h;Ln7h;)V
    iget-object v3, v1, Lb7h;->a:Lorg/chromium/chrome/browser/suggestions/SiteSuggestion;
    iget-object v3, v3, Lorg/chromium/chrome/browser/suggestions/SiteSuggestion;->b:Lorg/chromium/url/GURL;
    invoke-virtual {v3}, Lorg/chromium/url/GURL;->k()Ljava/lang/String;
    move-result-object v3
    invoke-static {v2, v3, p1}, Lorg/zebra/SiteIcons;->better(Lorg/zebra/SiteIcons$Ready;Ljava/lang/String;Landroid/graphics/Bitmap;)Landroid/graphics/Bitmap;
    move-result-object p1
""")
    patch_once(tile, "# virtual methods\n", """# virtual methods
.method public final ready(Landroid/graphics/Bitmap;)V
    .locals 1
    const/4 v0, 0x0
    invoke-virtual {p0, p1, v0, v0, v0}, Ln8h;->onLargeIconAvailable(Landroid/graphics/Bitmap;IZI)V
    return-void
.end method
""")


def address():
    """Русские и другие нелатинские слова в адресе читаются при правке (src/org/zebra/Address.java)."""
    data = tight(move("q3i"))
    patch_once(data, "    iput-object p4, v0, Lq3i;->c:Ljava/lang/String;\n", """    if-eqz p0, :zebra_plain
    invoke-static {p1, p4}, Lorg/zebra/Address;->edit(Ljava/lang/CharSequence;Ljava/lang/String;)Ljava/lang/String;
    move-result-object p4
    :zebra_plain
    iput-object p4, v0, Lq3i;->c:Ljava/lang/String;
""")
    # С этим текстом браузер сверяет строку: пока она не тронута, справа «Копировать» и «Поделиться».
    patch_once(tight(move("u39")), "    iput-object v14, v5, Lbm0;->C:Ljava/lang/String;\n", """    invoke-static {v14}, Lorg/zebra/Address;->readable(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v14
    iput-object v14, v5, Lbm0;->C:Ljava/lang/String;
""")


def downloads():
    """В инкогнито файл скачивается сразу: на вопрос «Скачать файл?» отвечаем «да» сами."""
    path = tight(WORK / "apk/smali/org/chromium/chrome/browser/download/DownloadMessageBridge.smali")
    head = (".method public static showIncognitoDownloadMessage(Lorg/chromium/ui/base/WindowAndroid;"
            "Lorg/chromium/base/JniOnceCallback;)V\n    .locals 4\n")
    patch_once(path, head, head + """    sget-object p0, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;
    invoke-interface {p1, p0}, Lorg/chromium/base/Callback;->onResult(Ljava/lang/Object;)V
    return-void
""")
    # Окно с именем и папкой остаётся тем, кто сам включил «Спрашивать, куда сохранять» (1), и для ошибок с папкой.
    it = "Lorg/chromium/chrome/browser/download/DownloadDialogBridge;"
    profile = "Lorg/chromium/chrome/browser/profiles/Profile;"
    path = tight(move("org/chromium/chrome/browser/download/DownloadDialogBridge"))
    head = f"    iput-object p7, p0, {it}->f:{profile}\n"
    patch_once(path, f"Ljava/lang/String;{profile})V\n    .locals 1\n    iput-object p1, p0, {it}->c:",
               f"Ljava/lang/String;{profile})V\n    .locals 2\n    iput-object p1, p0, {it}->c:")
    patch_once(path, head, head + f"""    if-eqz p7, :zebra_ask
    invoke-virtual {{p7}}, {profile}->i()Z
    move-result v0
    if-eqz v0, :zebra_ask
    const/4 v0, 0x1
    if-eq p5, v0, :zebra_plain
    const/4 v0, 0x4
    if-ne p5, v0, :zebra_ask
    :zebra_plain
    invoke-virtual {{p7}}, {profile}->d(){profile}
    move-result-object v0
    invoke-static {{v0}}, Lw5i;->b(Lorg/chromium/content_public/browser/BrowserContextHandle;)Lorg/chromium/components/prefs/PrefService;
    move-result-object v0
    const-string v1, "download.prompt_for_download_android"
    invoke-virtual {{v0, v1}}, Lorg/chromium/components/prefs/PrefService;->c(Ljava/lang/String;)I
    move-result v0
    const/4 v1, 0x1
    if-eq v0, v1, :zebra_ask
    const/4 v0, 0x0
    invoke-virtual {{p0, p6, v0}}, {it}->b(Ljava/lang/String;Z)V
    return-void
    :zebra_ask
""")
    # Карточка «Открыть / Показать в папке» после загрузки не выезжает; ход загрузки в адресной строке остаётся.
    done = "    invoke-virtual {v0}, Ls71;->e()V\n    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J\n"
    patch_once(tight(WORK / "apk/smali/s71.smali"), done, "    invoke-virtual {v0}, Ls71;->e()V\n    return-void\n"
               "    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J\n")


def back():
    """«Назад» не перескакивает страницу поиска (src/org/zebra/Back.java)."""
    path = tight(move("org/chromium/content/browser/framehost/NavigationControllerImpl"))
    it = "Lorg/chromium/content/browser/framehost/NavigationControllerImpl;"
    entry = "Lorg/chromium/content_public/browser/NavigationEntry;"
    # k() — можно ли назад, g() — назад, d() — номер текущей страницы, c(i) — страница, x() — куда идём, A(i) — перейти.
    for name in ("k()Z", "g()V"):
        patch_once(path, f".method public final {name}\n", f".method public final zebra_{name}\n")
    patch_once(path, "# virtual methods\n", f"""# virtual methods
.method public final zebraSearch()I
    .locals 3
    invoke-virtual {{p0}}, {it}->d()I
    move-result v0
    if-lez v0, :none
    invoke-virtual {{p0, v0}}, {it}->zebraIs(I)Z
    move-result v1
    if-nez v1, :none
    :next
    add-int/lit8 v0, v0, -0x1
    if-ltz v0, :none
    invoke-virtual {{p0, v0}}, {it}->zebraIs(I)Z
    move-result v1
    if-eqz v1, :next
    return v0
    :none
    const/4 v0, -0x1
    return v0
.end method
.method public final zebraIs(I)Z
    .locals 1
    invoke-virtual {{p0, p1}}, {it}->c(I){entry}
    move-result-object v0
    if-eqz v0, :no
    iget-object v0, v0, {entry}->b:Lorg/chromium/url/GURL;
    if-eqz v0, :no
    invoke-virtual {{v0}}, Lorg/chromium/url/GURL;->k()Ljava/lang/String;
    move-result-object v0
    invoke-static {{v0}}, Lorg/zebra/Back;->search(Ljava/lang/String;)Z
    move-result v0
    return v0
    :no
    const/4 v0, 0x0
    return v0
.end method
.method public final k()Z
    .locals 1
    invoke-virtual {{p0}}, {it}->zebra_k()Z
    move-result v0
    if-nez v0, :yes
    invoke-virtual {{p0}}, {it}->zebraSearch()I
    move-result v0
    if-gez v0, :yes
    const/4 v0, 0x0
    return v0
    :yes
    const/4 v0, 0x1
    return v0
.end method
.method public final g()V
    .locals 3
    invoke-virtual {{p0}}, {it}->zebraSearch()I
    move-result v0
    if-gez v0, :search
    invoke-virtual {{p0}}, {it}->zebra_g()V
    return-void
    :search
    invoke-virtual {{p0}}, {it}->d()I
    move-result v1
    add-int/lit8 v1, v1, -0x1
    if-eq v0, v1, :go
    invoke-virtual {{p0}}, {it}->zebra_k()Z
    move-result v1
    if-eqz v1, :go
    invoke-virtual {{p0}}, {it}->zebra_g()V
    invoke-virtual {{p0}}, {it}->x(){entry}
    move-result-object v1
    if-eqz v1, :done
    iget v1, v1, {entry}->a:I
    if-ge v1, v0, :done
    :go
    invoke-virtual {{p0, v0}}, {it}->A(I)V
    :done
    return-void
.end method
""")


def places():
    """Список настроек открывается там, где его оставили (src/org/zebra/Place.java)."""
    path = tight(move("bfc"))
    text = path.read_text(encoding="utf-8")
    head, body = text.split(".method public t1(Landroid/view/View;Landroid/os/Bundle;)V\n", 1)
    body, rest = body.split(".end method", 1)
    if body.count("    return-void\n") != 1:
        sys.exit("bfc.smali: не нашёл конец t1")
    body = body.replace("    return-void\n", """    iget-object p1, p0, Lsq6;->v:Landroid/os/Bundle;
    iget-object p2, p0, Lbfc;->u0:Landroidx/recyclerview/widget/RecyclerView;
    invoke-static {p0, p1, p2}, Lorg/zebra/Place;->page(Ljava/lang/Object;Landroid/os/Bundle;Landroid/view/View;)V
    return-void
""")
    path.write_text(head + ".method public t1(Landroid/view/View;Landroid/os/Bundle;)V\n" + body + ".end method" + rest,
                    encoding="utf-8", newline="\n")


def suggestions():
    """Сохранённые закладки не появляются в подсказках адресной строки."""
    result = "Lorg/chromium/components/omnibox/AutocompleteResult;"
    match = "Lorg/chromium/components/omnibox/AutocompleteMatch;"
    it = "Lorg/chromium/chrome/browser/omnibox/suggestions/AutocompleteController;"
    # Движок сверяет список с полным, поэтому полный храним рядом.
    full = tight(WORK / "apk/smali/org/chromium/components/omnibox/AutocompleteResult.smali")
    patch_once(full, "# instance fields\n", "# instance fields\n.field public zebra:Ljava/util/List;\n")
    path = tight(move("org/chromium/chrome/browser/omnibox/suggestions/AutocompleteController"))
    patch_once(path, f"    iget-object p1, p0, {result}->b:Ljava/util/List;\n", f"""    iget-object p1, p0, {result}->zebra:Ljava/util/List;
    if-nez p1, :zebra_full
    iget-object p1, p0, {result}->b:Ljava/util/List;
    :zebra_full
""")
    patch_once(path, f"    iput-object v1, v0, {it}->c:{result}\n", f"""    iput-object v1, v0, {it}->c:{result}
    invoke-static/range {{p1 .. p1}}, {it}->zebraTrim({result})V
""")
    patch_once(path, "# instance fields\n", "# static fields\n.field public static zebra:Ltt1;\n# instance fields\n")
    patch_once(path, "# virtual methods\n", f"""# Кто знает закладки: в отдельном окне поиска (виджет) такого нет, там остаётся прежний.
.method public static zebraMarks(Ltt1;)V
    .locals 1
    instance-of v0, p0, Lefh;
    if-eqz v0, :skip
    sput-object p0, {it}->zebra:Ltt1;
    :skip
    return-void
.end method
.method public static zebraTrim({result})V
    .locals 6
    if-eqz p0, :done
    iget-object v0, p0, {result}->zebra:Ljava/util/List;
    if-nez v0, :done
    iget-object v0, p0, {result}->b:Ljava/util/List;
    invoke-interface {{v0}}, Ljava/util/List;->isEmpty()Z
    move-result v1
    if-nez v1, :done
    new-instance v1, Ljava/util/ArrayList;
    invoke-direct {{v1, v0}}, Ljava/util/ArrayList;-><init>(Ljava/util/Collection;)V
    iput-object v1, p0, {result}->zebra:Ljava/util/List;
    sget-object v4, {it}->zebra:Ltt1;
    invoke-interface {{v0}}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v0
    :next
    invoke-interface {{v0}}, Ljava/util/Iterator;->hasNext()Z
    move-result v1
    if-eqz v1, :done
    invoke-interface {{v0}}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v1
    check-cast v1, {match}
    iget v2, v1, {match}->a:I
    # 0 — адрес, который человек набрал сам; 16 — закладка.
    if-eqz v2, :next
    const/16 v3, 0x10
    if-eq v2, v3, :drop
    if-eqz v4, :next
    iget-object v2, v1, {match}->k:Lorg/chromium/url/GURL;
    if-eqz v2, :next
    invoke-interface {{v4, v2}}, Ltt1;->c(Lorg/chromium/url/GURL;)Z
    move-result v2
    if-eqz v2, :next
    :drop
    invoke-interface {{v0}}, Ljava/util/Iterator;->remove()V
    goto :next
    :done
    return-void
.end method
# virtual methods
""")
    marks = "    iput-object v9, v5, Lym0;->e:Ltt1;\n"
    patch_once(tight(move("n29")), marks, marks + f"    invoke-static {{v9}}, {it}->zebraMarks(Ltt1;)V\n")


def links():
    """Ссылки из других приложений открываются обычной вкладкой, а не мини-окном (src/org/zebra/Links.java)."""
    path = tight(move("org/chromium/chrome/browser/document/ChromeLauncherActivity"))
    clean = "    invoke-static {v2}, Lfb8;->z(Landroid/content/Intent;)Landroid/content/Intent;\n    move-result-object v2\n"
    patch_once(path, clean, clean + """    invoke-static {p0, v2}, Lorg/zebra/Links;->plain(Landroid/content/Context;Landroid/content/Intent;)Landroid/content/Intent;
    move-result-object v2
""")


def panel():
    """Боковая панель вкладок (src/org/zebra/Panel.java)."""
    drawer = tight(move("vtg"))
    # Логотип рядом со словом «zebra»: буква того же роста и на той же строке.
    for old, new in (("v21, 0x43b22549", "v21, 0x43a68ccd"), ("v22, 0x4214b213", "v22, 0xc20c6666"), ("v23, 0x3e20474e", "v23, 0x3e8816f0")):
        patch_once(drawer, f"    const {old}\n", f"    const {new}\n")
    patch_once(drawer, "    iput-object v8, v1, Ljm1;->p:Landroid/widget/LinearLayout;\n", """    iput-object v8, v1, Ljm1;->p:Landroid/widget/LinearLayout;
    iget-object v2, v1, Ljm1;->D:Landroid/widget/ImageButton;
    invoke-static {v0, v8, v2}, Lorg/zebra/Panel;->dress(Landroid/app/Activity;Landroid/widget/LinearLayout;Landroid/widget/ImageButton;)V
""")
    # Панель выезжает быстрее: 220 мс вместо 380.
    patch_once(tight(WORK / "apk/smali/jm1.smali"), "    const/high16 v2, 0x43be0000    # 380.0f\n", "    const/high16 v2, 0x435c0000    # 220.0f\n")
    # Страница под панелью не сдвигается: двигать её поверхность на каждом кадре дорого.
    patch_once(WORK / "apk/smali/jm1.smali", """    const v0, 0x7f0103b2
    invoke-virtual {p1, v0}, La10;->findViewById(I)Landroid/view/View;
    move-result-object p1
    if-eqz p1, :cond_4
""", """    const/4 p1, 0x0
    if-eqz p1, :cond_4
""")
    # «Список / Сетка» уходил за край панели.
    view = tight(move("gl1"))
    patch_once(view, "onClick(Landroid/view/View;)V\n    .locals 5\n", "onClick(Landroid/view/View;)V\n    .locals 6\n    move-object v5, p1\n")
    patch_once(view, "    invoke-virtual {v0}, Landroid/widget/PopupMenu;->show()V\n",
               "    invoke-static {v0, v5}, Lorg/zebra/Panel;->show(Landroid/widget/PopupMenu;Landroid/view/View;)V\n")
    # Кнопка меню переехала в панель, её место у адресной строки занимают остальные кнопки.
    row = WORK / "apk/smali_classes2/bh.smali"
    patch_once(row, """    :cond_9
    return-void
.end method
""", """    :cond_9
    invoke-static {}, Lbh;->c()[I
    move-result-object v3
    iget-object v4, p0, Lbh;->g:Landroid/view/View;
    invoke-static {v3, v4}, Lorg/zebra/Panel;->place([ILandroid/view/View;)V
    invoke-virtual {p0}, Lbh;->h()V
    return-void
.end method
""")
    patch_once(row, "    const v5, 0x800003\n    const v6, 0x800005\n    if-nez v3, :cond_1\n", """    sget-boolean v5, Lorg/zebra/Panel;->sMoved:Z
    if-eqz v5, :zebra_menu
    move v4, v0
    :zebra_menu
    const v5, 0x800003
    const v6, 0x800005
    if-nez v3, :cond_1
""")
    patch_once(WORK / "apk/smali/org/chromium/chrome/browser/toolbar/top/ToolbarPhone.smali",
               "    if-eqz p2, :cond_0\n    const/16 p1, 0x30\n", """    if-eqz p2, :cond_0
    sget-boolean p2, Lorg/zebra/Panel;->sMoved:Z
    if-nez p2, :cond_0
    const/16 p1, 0x30
""")
    # Освободившееся место достаётся строке поиска с микрофоном, а не пятой кнопке.
    patch_once(WORK / "apk/smali/org/chromium/chrome/browser/toolbar/top/ToolbarPhone.smali", "    const/16 v2, 0x46\n", """    const/16 v2, 0x46
    sget-boolean v3, Lorg/zebra/Panel;->sMoved:Z
    if-eqz v3, :zebra_width
    const/16 v2, 0x72
    :zebra_width
    const/4 v3, 0x0
""")


def startup():
    """
    Экран «Открытие вашей страницы» ждёт, пока загрузится сайт, хотя браузер уже готов.
    Выключаем его; в настройках внешнего вида он остаётся.
    """
    read = "Lorg/chromium/base/shared_preferences/SharedPreferencesManager;->readBoolean(Ljava/lang/String;Z)Z\n"
    base = WORK / "apk/smali/org/chromium/chrome/browser"
    main = tight(base / "ChromeTabbedActivity.smali")
    for out, key, yes in (("v1", "v3", "v4"), ("v2", "v4", "v15")):
        name = f'    const-string {key}, "Bare.StartupProgress"\n'
        call = f"    invoke-virtual {{{out}, {key}, {yes}}}, {read}    move-result {out}\n"
        # Дальше код основы ждёт в этом регистре единицу, поэтому возвращаем её.
        patch_once(main, name + f"    const/4 {yes}, 0x1\n" + call,
                   name + f"    const/4 {yes}, 0x0\n" + call + f"    const/4 {yes}, 0x1\n")
    # Основа просит отдать ей заставку и убирает её, лишь когда освободится, через секунду. Пусть убирает Android.
    patch_once(main, "    invoke-static {v1, v2}, Le3;->w(Landroid/window/SplashScreen;Leb3;)V\n", "")
    # Первое чтение темы при запуске основа принимает за её смену и на полторы секунды
    # закрывает готовое окно накладкой с логотипом. Накладка нужна, только если тема уже была известна.
    known = "    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;\n    move-result-object v0\n" \
            "    iput-object v0, p0, Le67;->r:Ljava/lang/Boolean;\n"
    mark = "    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J\n    move-result-wide v2\n" \
           "    sput-wide v2, Lb4h;->a:J\n"
    night = tight(WORK / "apk/smali/e67.smali")
    patch_once(night, known, "    iget-object v6, p0, Le67;->r:Ljava/lang/Boolean;\n" + known)
    patch_once(night, mark, "    if-eqz v6, :zebra_first\n" + mark + "    :zebra_first\n")
    old = f"    const/4 v0, 0x1\n    invoke-virtual {{p1, p2, v0}}, {read}    move-result p1\n"
    patch_once(tight(base / "bare/settings/BareLookAndFeelSettingsFragment.smali"), old,
               f"""    const-string v0, "Bare.StartupProgress"
    invoke-virtual {{v0, p2}}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v0
    xor-int/lit8 v0, v0, 0x1
    invoke-virtual {{p1, p2, v0}}, {read}    move-result p1
    const/4 v0, 0x1
""")


def dex():
    apktool = "tools/apktool_3.0.3.jar"
    stamp = WORK / "dex.stamp"
    want = hashlib.sha256(Path(__file__).read_bytes() + Path("tools/zebra.py").read_bytes() + PACKAGE.encode()).hexdigest()
    built = WORK / "apk/build/apk"
    if not stamp.exists() or stamp.read_text() != want:
        run("java", "-Xmx6g", "-jar", apktool, "d", "-f", "-r", "-o", WORK / "apk", BASE)
        for d in ("lib", "assets"):
            shutil.rmtree(WORK / "apk" / d)
        anchor = "    :cond_4\n    sget-object v1, Lqh1;->d0:Ljava/util/Set;\n"
        patch_once(WORK / "apk/smali/wlc.smali", anchor, anchor.replace(":cond_4\n", ":cond_4\n" + HOOK))
        move("wlc")
        slots()
        menu()
        # Обновления берём из своего репозитория; нажатие сразу скачивает APK.
        old = "https://github.com/BareBrowser/bare-browser/releases"
        latest = f"{REPO}/releases/latest/download/{APK}"
        patch_once(WORK / "apk/smali/kk1.smali", old + ".atom", REPO + "/releases.atom")
        patch_once(WORK / "apk/smali/aa9.smali", old + "/latest", latest)
        patch_once(WORK / "apk/smali/aa9.smali", old + "/tag/", latest + "?v=")
        logo_code(WORK / "apk/smali/y01.smali")
        # Микрофон в браузере открывает своё распознавание (VoiceInput), а не приложение Google.
        made = 'const-string v1, "android.speech.action.RECOGNIZE_SPEECH"\n'
        call = "    invoke-direct {v0, v1}, Landroid/content/Intent;-><init>(Ljava/lang/String;)V\n"
        mic = WORK / "apk/smali/xii.smali"
        if made not in mic.read_text(encoding="utf-8"):
            sys.exit("xii.smali: не нашёл голосовой ввод")
        patch_once(mic, call, call + f"""    const-string v1, "{PACKAGE}"
    const-string v2, "org.zebra.VoiceInput"
    invoke-virtual {{v0, v1, v2}}, Landroid/content/Intent;->setClassName(Ljava/lang/String;Ljava/lang/String;)Landroid/content/Intent;
""")
        # Bare прячет микрофон всегда; показываем его всегда, пока адресная строка пуста.
        hide = "    invoke-virtual {p0, v5}, Lu39;->C0(Z)V\n"
        patch_once(WORK / "apk/smali/u39.smali", hide, """    const/4 v1, 0x0
    iget-object v2, p0, Lu39;->t0:Lp3i;
    if-eqz v2, :zebra_mic
    invoke-virtual {v2}, Lp3i;->b()Ljava/lang/String;
    move-result-object v2
    invoke-static {v2}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z
    move-result v1
    :zebra_mic
    invoke-virtual {p0, v1}, Lu39;->C0(Z)V
""")
        # В свёрнутой строке основа прячет все кнопки разом; микрофон оставляем.
        bar = "Lorg/chromium/chrome/browser/omnibox/LocationBarLayout;"
        shown = f"    iget-boolean p2, p0, {bar}->k0:Z\n    if-eqz p2, :cond_0\n"
        patch_once(tight(WORK / "apk/smali/org/chromium/chrome/browser/omnibox/LocationBarLayout.smali"), shown,
                   f"    iget-object p2, p0, {bar}->G:Landroid/widget/ImageButton;\n    if-eq p1, p2, :zebra_mic\n"
                   + shown + "    :zebra_mic\n")
        mic_view = f"    iget-object v0, p0, {bar}->G:Landroid/widget/ImageButton;\n"
        show = f"    invoke-virtual {{p0, v0, p1}}, {bar}->D(Landroid/view/View;Z)V\n"
        patch_once(tight(WORK / "apk/smali/u39.smali"), mic_view + show, mic_view + show
                   + "    invoke-static {v0}, Lorg/zebra/Slots;->mic(Landroid/view/View;)V\n")
        startup()
        fixes()
        panel()
        address()
        downloads()
        back()
        places()
        suggestions()
        links()
        # Касания свёрнутой строки панель забирает себе (листание вкладок); микрофон ей не отдаём.
        bar_id = """    const p0, 0x7f0107f8
    invoke-virtual {v0, p0}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object p0
    if-eqz p0, :cond_3
    invoke-virtual {v4, p0, v5, v6}, Lhg;->o(Landroid/view/View;FF)Z
"""
        patch_once(tight(WORK / "apk/smali/hg.smali"), bar_id, """    const p0, 0x7f010893
    invoke-virtual {v0, p0}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object p0
    if-eqz p0, :zebra_bar
    invoke-virtual {p0}, Landroid/view/View;->getVisibility()I
    move-result v1
    if-nez v1, :zebra_bar
    invoke-virtual {v4, p0, v5, v6}, Lhg;->o(Landroid/view/View;FF)Z
    move-result p0
    if-nez p0, :cond_4
    :zebra_bar
""" + bar_id)
        have = "    sput-object p0, Lyii;->a:Ljava/lang/Boolean;\n"
        patch_once(WORK / "apk/smali/yii.smali", have, "    sget-object p0, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;\n" + have)
        # Вместо моста Золотые Ворота рисуем Ташкент (src/org/zebra/Skyline.java).
        bridge = WORK / "apk/smali/org/chromium/chrome/browser/bare/BareGoldenGateView.smali"
        text, n = re.subn(r"(\.method public final onDraw\(Landroid/graphics/Canvas;\)V\n).*?(\.end method)",
                          r"\1    .locals 0\n    invoke-static {p0, p1}, Lorg/zebra/Skyline;->draw(Landroid/view/View;Landroid/graphics/Canvas;)V\n"
                          r"    return-void\n\2", bridge.read_text(encoding="utf-8"), count=1, flags=re.S)
        if n != 1:
            sys.exit("мост не найден")
        bridge.unlink()
        moved = WORK / "apk/smali_classes2/org/chromium/chrome/browser/bare/BareGoldenGateView.smali"
        moved.parent.mkdir(parents=True, exist_ok=True)
        moved.write_text(text, encoding="utf-8", newline="\n")
        # Тема по умолчанию: 3 = чёрная (0 была «как в системе»).
        night = WORK / "apk/smali/org/chromium/chrome/browser/night_mode/NightModeUtils.smali"
        text = night.read_text(encoding="utf-8")
        head, tail = text.split(".method public static getThemeSetting()I", 1)
        body, rest = tail.split(".end method", 1)
        if body.count("const/4 v0, 0x0") != 1:
            sys.exit("NightModeUtils: не нашёл тему по умолчанию")
        night.write_text(head + ".method public static getThemeSetting()I" + body.replace("const/4 v0, 0x0", "const/4 v0, 0x3")
                         + ".end method" + rest, encoding="utf-8", newline="\n")
        run("java", "-Xmx6g", "-jar", apktool, "b", WORK / "apk", "-o", WORK / "dex.apk")
        stamp.write_text(want)
    boot = WORK / "boot"
    shutil.rmtree(boot, ignore_errors=True)
    boot.mkdir()
    run("javac", "-encoding", "UTF-8", "--release", "11", "-cp", ANDROID_JAR, "-d", boot, *sorted(Path("src/org/zebra").glob("*.java")),
        WORK / "splash/java/org/zebra/R.java")
    run("java", "-cp", BT / "lib/d8.jar", "com.android.tools.r8.D8", "--release", "--min-api", "29",
        "--lib", ANDROID_JAR, "--output", boot, *sorted((boot / "org/zebra").glob("*.class")))
    return {"classes.dex": (built / "classes.dex").read_bytes(),
            "classes2.dex": (built / "classes2.dex").read_bytes(),
            "classes3.dex": (boot / "classes.dex").read_bytes()}


def native(so):
    # Длина строки та же, поэтому движок не пересобирается.
    for text, count in ((b"\0" + UBLOCK_OLD + b"\0ublock_origin-" + UBLOCK_OLD + b".crx\0", 1),):
        if so.count(text) != count:
            sys.exit("libchrome.so: не нашёл версию uBlock")
        so = so.replace(text, text.replace(UBLOCK_OLD, UBLOCK_NEW))
    # Та же версия, собранная прямо в командах: mov w10,"1." / mov w9,".0" / movk w10,"75".
    half = lambda s: int.from_bytes(s, "little")
    movz = lambda reg, s: struct.pack("<I", 0x52800000 | half(s) << 5 | reg)
    movk = lambda reg, s: struct.pack("<I", 0x72A00000 | half(s) << 5 | reg)
    code = lambda v: (movz(10, v[:2]) + movz(9, v[4:]), movk(10, v[2:4]))
    (head, tail), (new_head, new_tail) = code(UBLOCK_OLD), code(UBLOCK_NEW)
    at = [m.start() for m in re.finditer(re.escape(head) + b"....", so, re.S) if so[m.end():m.end() + 4] == tail]
    if len(at) != 1:
        sys.exit(f"libchrome.so: команд с версией uBlock {len(at)} вместо одной")
    at = at[0]
    so = so[:at] + new_head + so[at + 8:at + 12] + new_tail + so[at + 16:]
    return so


# --- иконки -----------------------------------------------------------------
ICON_BACKGROUND = 0x7F07003A     # цвет под bare_icon_v5
DPI = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}


def icons():
    kinds = {"bare_icon_v5": (icon.legacy(False), 48), "bare_icon_v5_round": (icon.legacy(True), 48),
             "bare_icon_v5_foreground": (icon.foreground(), 108), "bare_icon_v5_monochrome": (icon.monochrome(), 108),
             "app_icon": (icon.legacy(True), 48), "layered_app_icon": (icon.foreground(), 108),
             "layered_app_icon_monochrome": (icon.monochrome(), 108)}
    out, current = {}, None
    for line in run(BT / "aapt2.exe", "dump", "resources", BASE).splitlines():
        if m := re.match(r"\s+resource 0x\w+ (\S+)", line):
            current = m[1].removeprefix("mipmap/") if m[1].startswith("mipmap/") else None
        elif current in kinds and (m := re.match(r"\s+\((\w+)\) \(file\) (\S+)", line)) and m[1] in DPI:
            im, dp = kinds[current]
            out[m[2]] = png(im, round(dp * DPI[m[1]]))
    if len(out) < 20:
        sys.exit("не нашёл иконки в ресурсах")
    return out


# --- ключи ------------------------------------------------------------------
def keys():
    KEYS.mkdir(exist_ok=True)
    if not (KEYS / "password.txt").exists():
        (KEYS / "password.txt").write_text(secrets.token_urlsafe(24))
    if not (KEYS / "zebra.p12").exists():
        run("keytool", "-genkeypair", "-keystore", KEYS / "zebra.p12", "-storetype", "PKCS12", "-alias", "zebra",
            "-keyalg", "RSA", "-keysize", "4096", "-validity", "10950", "-dname", "CN=Zebra Browser",
            "-storepass:file", KEYS / "password.txt")
    if not (KEYS / "lastik.pem").exists():
        run("openssl", "genrsa", "-out", KEYS / "lastik.pem", "2048")


MAIN_THEME = 0x7F150492


def launch_theme(manifest, theme):
    """Главному окну — тема с анимированной заставкой (она наследует прежнюю)."""
    found = []

    def choose(attrs, _):
        if attrs.get("theme") != (restable.REFERENCE, MAIN_THEME):
            return {}
        found.append(1)
        return {"theme": (restable.REFERENCE, theme)}

    manifest = restable.set_attrs(manifest, choose)
    if not found:
        sys.exit("тема главного окна не найдена")
    return manifest


def main():
    for path, sha in ((BASE, BASE_SHA), (UBLOCK, UBLOCK_SHA), (COOKIES, COOKIES_SHA)):
        check(path, sha)
    WORK.mkdir(exist_ok=True)
    OUT.mkdir(exist_ok=True)
    keys()
    shutil.rmtree(WORK / "splash", ignore_errors=True)
    splash_files, splash_table, splash_theme, components = splash.build(WORK / "splash", BT / "aapt2.exe", ANDROID_JAR, MAIN_THEME)
    replace = {**dex(), **icons(), "assets/bare/ublock_origin.crx": UBLOCK.read_bytes()}
    extra = {"classes3.dex": replace.pop("classes3.dex"), **extensions(), **splash_files, **voice.build(WORK, SDK)}
    # С профилем телефон компилирует приложение сразу при установке (tools/artprofile.py).
    code = {**replace, **extra}
    extra["assets/art-profile/baseline.prof"] = artprofile.build([(n, code[n]) for n in ("classes.dex", "classes2.dex", "classes3.dex")])
    stats = {"manifest": 0, "strings": 0, "colors": 0, "pak": 0, "logo": 0}
    raw = WORK / "raw.apk"
    with zipfile.ZipFile(BASE) as src, zipfile.ZipFile(raw, "w") as dst:
        for info in src.infolist():
            name = info.filename
            if re.fullmatch(r"META-INF/.*\.(SF|RSA|EC|DSA|MF)", name):
                continue
            data = replace.pop(name, None)
            if data is None:
                data = src.read(info)
                if name == "AndroidManifest.xml":
                    data, n = restable.edit_xml(restable.set_attrs(data, set_version), rename_package)
                    data = restable.add_components(launch_theme(data, splash_theme), components)
                    stats["manifest"] += n
                elif name == "resources.arsc":
                    data, n, c = restable.edit_table(data, rename, gray, MADE_IN)
                    data = restable.rename_table(data, PACKAGE)
                    data = restable.set_color(data, ICON_BACKGROUND, 0xFF000000)
                    data = restable.merge(data, splash_table)
                    stats["strings"] += n
                    stats["colors"] += c
                elif name.startswith("res/") and data[:4] == b"\x03\0\x08\0":
                    if "org.barebrowser".encode("utf-16-le") in data or b"org.barebrowser" in data:
                        data = restable.edit_xml(data, rename_package)[0]    # ярлыки по долгому нажатию
                    if name == ADDRESS_BAR:     # «Вставить» встаёт слева от микрофона, а не поверх него
                        data = restable.swap_ref(data, 0x7F0101FE, 0x7F010836, 0x7F010893)
                    data, n = relogo(data)
                    stats["logo"] += n
                    data, c = restable.recolor_xml(data, gray)
                    stats["colors"] += c
                elif name.startswith("assets/locales/") and name.endswith(".pak"):
                    data, n = restable.edit_pak(data, rename)
                    stats["pak"] += n
                elif name == "lib/arm64-v8a/libchrome.so":
                    data = native(data)
            dst.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), data, info.compress_type, 6)
        if replace:
            sys.exit(f"лишние замены: {list(replace)[:5]}")
        for name, data in extra.items():
            dst.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), data, zipfile.ZIP_STORED)
    print("Изменено:", stats)
    final = OUT / APK_OUT
    run(BT / "zipalign.exe", "-f", "-P", "16", "4", raw, WORK / "aligned.apk")
    run("java", "-jar", BT / "lib/apksigner.jar", "sign", "--ks", KEYS / "zebra.p12", "--ks-pass",
        f"file:{KEYS / 'password.txt'}", "--v4-signing-enabled", "false", "--out", final, WORK / "aligned.apk")
    run("java", "-jar", BT / "lib/apksigner.jar", "verify", final)
    raw.unlink()
    (WORK / "aligned.apk").unlink()
    print("Готово:", final, final.stat().st_size // 2**20, "МБ")


if __name__ == "__main__":
    main()
